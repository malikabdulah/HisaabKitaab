package com.example.hisaabkitaab

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.domain.ledger.EntryCommand.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class FundTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-funds.db"
    private val day = LocalDate.of(2026, 3, 10)
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var funds: FundRepository
    private lateinit var bank: LedgerAccount
    private var n = 0
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 8 }, name); repo = LedgerRepository(db); funds = FundRepository(db); repo.ensureDefaults()
        bank = repo.account((repo.createAccount("Bank", AccountKind.BANK, 0, day) as CommandResult.Success).entryId)!! }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }
    private suspend fun send(c: EntryCommand, fund: String? = null, refund: String? = null) = repo.post(c, EntryDetails(day, fundId = fund, refundOfEvent = refund), "k${n++}")
    private suspend fun post(c: EntryCommand, fund: String? = null, refund: String? = null) = (send(c, fund, refund) as CommandResult.Success).entryId
    private suspend fun bal(f: String) = db.funds().load(f).single().balanceMinor
    private suspend fun free() = db.funds().liquid() - db.funds().load().sumOf { it.balanceMinor }
    private suspend fun totals() = db.ledger().periodTotals(day.toEpochDay(), day.toEpochDay() + 1).first()
    private suspend fun alloc(f: String, v: Long) = funds.allocate(f, v, "a${n++}", day)

    @Test fun L16_L19_allowanceEarmarkedGiftAndMoneyHeld() = runBlocking {
        val fuel = funds.create("Fuel", FundKind.PERSONAL, null); val family = funds.create("Family", FundKind.HELD, null); val held = repo.account(FundBalance.heldAccount(family))!!
        post(Income(bank, 2_000_000, "income.allowance")); post(Income(bank, 800_000, "income.gift"), fuel); post(CustodialReceipt(bank, held, 500_000))
        assertEquals(3_300_000L, db.funds().liquid()); assertEquals(2_800_000L, totals().income); assertEquals(800_000L, bal(fuel)); assertEquals(500_000L, bal(family)); assertEquals(2_000_000L, free())
        post(CustodialSpend(bank, held, 300_000, 0)); assertEquals(200_000L, bal(family)); assertEquals(0L, totals().spending); assertEquals(2_000_000L, free())
        assertEquals(CommandResult.Invalid(LedgerError.EXCEEDS_OUTSTANDING), send(CustodialSpend(bank, held, 200_001, Long.MAX_VALUE)))
        assertEquals(CommandResult.Conflict, send(Expense(bank, 1, "food"), family)); assertEquals(FundResult.INVALID, alloc(family, 5))
    }
    @Test fun L17_L18_allocateThenSpend() = runBlocking {
        val f = funds.create("Fuel", FundKind.PERSONAL, 500_000); post(Income(bank, 1_000_000, "income.salary"))
        assertEquals(FundResult.OK, alloc(f, 200_000)); assertEquals(1_000_000L, db.funds().liquid()); assertEquals(800_000L, free()); assertEquals(0L, totals().spending)
        val e = post(Expense(bank, 100_000, "transport.fuel"), f); assertEquals(100_000L, bal(f)); assertEquals(900_000L, db.funds().liquid()); assertEquals(800_000L, free()); assertEquals(100_000L, totals().spending)
        assertEquals(CommandResult.Invalid(LedgerError.EXCEEDS_FUND), send(Expense(bank, 100_001, "food"), f))
        assertEquals(CommandResult.Invalid(LedgerError.EXCEEDS_FUND), repo.correct(e, Expense(bank, 200_001, "food"), EntryDetails(day, fundId = f), "bad")); assertEquals(100_000L, bal(f))
        assertEquals(f, repo.editable(e)!!.fundId)
        post(Refund(bank, 40_000, "transport.fuel", 0), f, db.ledger().entry(e)!!.logicalEventId); assertEquals(140_000L, bal(f)); assertEquals(800_000L, free())
        assertEquals(1, db.ledger().activity("", 9, listOf(EntryType.EXPENSE), fundId = f).first().size)
    }
    @Test fun sameMoneyCannotBeSetAsideTwice() = runBlocking {
        val a = funds.create("A", FundKind.PERSONAL, null); val b = funds.create("B", FundKind.PERSONAL, null); post(Income(bank, 100_000, "income.gift"))
        val r = listOf(a, b, a, b).mapIndexed { i, f -> async(Dispatchers.IO) { funds.allocate(f, 60_000, "p$i", day) } }.awaitAll()
        assertEquals(1, r.count { it == FundResult.OK }); assertEquals(40_000L, free())
        val from = if (bal(a) > 0) a else b; val to = if (from == a) b else a
        assertEquals(FundResult.NOT_ENOUGH_IN_FUND, funds.move(from, to, 60_001, "m0", day)); repeat(2) { assertEquals(FundResult.OK, funds.move(from, to, 25_000, "m1", day)) }
        assertEquals(35_000L, bal(from)); assertEquals(25_000L, bal(to)); assertEquals(40_000L, free())
        assertEquals(FundResult.NOT_ENOUGH_IN_FUND, alloc(to, -25_001)); assertEquals(FundResult.INVALID, funds.setArchived(to, true)); alloc(to, -25_000); assertEquals(FundResult.OK, funds.setArchived(to, true))
    }
    @Test fun incomeAlreadySpentFromFundCannotBeReversed() = runBlocking {
        val f = funds.create("Gift", FundKind.PERSONAL, null); val i = post(Income(bank, 50_000, "income.gift"), f); val e = post(Expense(bank, 30_000, "gifts"), f)
        assertEquals(CommandResult.Dependent, repo.reverse(i)); assertEquals(CommandResult.Dependent, repo.correct(i, Income(bank, 50_000, "income.gift"), EntryDetails(day), "untag")); assertEquals(20_000L, bal(f))
        repo.reverse(e); assertTrue(repo.reverse(i) is CommandResult.Success); assertEquals(0L, bal(f))
    }
    @Test fun backupKeepsFundsAndRejectsOverspentOnes() = runBlocking {
        val f = funds.create("Fuel", FundKind.PERSONAL, null); val h = funds.create("Family", FundKind.HELD, null); post(Income(bank, 90_000, "income.gift")); alloc(f, 50_000); post(Expense(bank, 20_000, "food"), f)
        post(CustodialReceipt(bank, repo.account(FundBalance.heldAccount(h))!!, 7_000)); db.funds().savePlan(PlanSettingEntity(extraReserveMinor = 5))
        val files = LedgerFiles(db); val pass = "fictional passphrase".toCharArray(); val c = files.read(files.backup(pass), pass)
        alloc(f, 1_000); files.restore(c); assertEquals(30_000L, bal(f)); assertEquals(7_000L, bal(h)); assertEquals(5L, db.funds().plan().first()!!.extraReserveMinor)
        try { files.restore(c.copy(allocations = emptyList())); fail("accepted") } catch (_: InvalidBackupContents) { }
        assertTrue(files.exportCsv().contains(",Fuel,\r\n"))
    }
}
