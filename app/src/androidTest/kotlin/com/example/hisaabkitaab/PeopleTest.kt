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
class PeopleTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-people.db"
    private val day = LocalDate.of(2026, 3, 10)
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var bank: LedgerAccount
    private var n = 0
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 6 }, name); repo = LedgerRepository(db); repo.ensureDefaults()
        bank = repo.account((repo.createAccount("Bank", AccountKind.BANK, 2_000_000, day) as CommandResult.Success).entryId)!! }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }
    private suspend fun send(c: EntryCommand, refundOf: String? = null, on: LocalDate = day) = repo.post(c, EntryDetails(on, refundOfEvent = refundOf), "k${n++}")
    private suspend fun post(c: EntryCommand, refundOf: String? = null, on: LocalDate = day) = (send(c, refundOf, on) as CommandResult.Success).entryId
    private suspend fun recv(p: String) = repo.account(PersonBalance.receivable(p))!!
    private suspend fun pay(p: String) = repo.account(PersonBalance.payable(p))!!
    private suspend fun person(p: String) = db.people().people().first().single { it.id == p }
    private suspend fun totals(d: LocalDate = day) = db.ledger().periodTotals(d.toEpochDay(), d.toEpochDay() + 1).first()
    private val over = CommandResult.Invalid(LedgerError.EXCEEDS_OUTSTANDING)

    @Test fun L12_L13_L14_sharedBill() = runBlocking {
        val p = listOf("Ali", "Sara", "Zed").map { repo.ensurePerson(it) }
        val bill = post(SharedExpense(bank, 600_000, 150_000, "food", p.map { recv(it) to 150_000L }))
        assertEquals(PeriodTotals(0, 150_000, 0, 600_000), totals())
        val row = db.ledger().activity("sara", 9).first().single(); assertEquals(600_000L, row.amountMinor); assertEquals("Ali, Sara, Zed", row.people)
        // The caller's stale limit is ignored in favour of the ledger's.
        assertEquals(over, send(RepaidToUser(bank, recv(p[0]), 150_001, Long.MAX_VALUE)))
        val back = post(RepaidToUser(bank, recv(p[0]), 100_000, 0)); assertEquals(50_000L, person(p[0]).owesMe); assertEquals(PeriodTotals(0, 150_000, 100_000, 600_000), totals())
        assertEquals(CommandResult.Dependent, repo.reverse(bill)); assertEquals(150_000L, totals().spending)
        repo.reverse(back); assertTrue(repo.reverse(bill) is CommandResult.Success); assertEquals(PeriodTotals(0, 0, 0, 0), totals()); assertEquals(0L, person(p[1]).owesMe)
    }
    @Test fun concurrentRepaymentsCannotOverSettle() = runBlocking {
        val p = repo.ensurePerson("Ali"); post(Lend(bank, recv(p), 100_000)); val r = recv(p)
        val done = (1..6).map { i -> async(Dispatchers.IO) { repo.post(RepaidToUser(bank, r, 60_000, 100_000), EntryDetails(day), "c$i") } }.awaitAll()
        assertEquals(1, done.count { it is CommandResult.Success }); assertEquals(40_000L, person(p).owesMe)
    }
    @Test fun L15_borrowedAndPaidForMeStaySeparateFromLent() = runBlocking {
        val p = repo.ensurePerson("Ali"); assertEquals(p, repo.ensurePerson(" ali "))
        post(Borrow(bank, pay(p), 400_000)); post(PaidForUser(pay(p), 50_000, "food")); post(Lend(bank, recv(p), 10_000))
        person(p).run { assertEquals(450_000L, iOwe); assertEquals(10_000L, owesMe) }
        assertEquals(over, send(RepayBorrowed(bank, pay(p), 450_001, 0))); post(RepayBorrowed(bank, pay(p), 450_000, 0)); assertEquals(0L, person(p).iOwe)
        assertEquals(PeriodTotals(0, 50_000, 400_000, 460_000), totals())
    }
    @Test fun L10_L11_linkedRefunds() = runBlocking {
        val e = post(Expense(bank, 120_000, "food")); val event = db.ledger().entry(e)!!.logicalEventId; val later = day.plusMonths(1)
        val r = post(Refund(bank, 50_000, "food", 0), event, later); assertEquals(PeriodTotals(0, -50_000, 50_000, 0), totals(later)); assertEquals(70_000L, db.people().refundTarget(e)!!.remaining)
        assertEquals(over, send(Refund(bank, 70_001, "food", Long.MAX_VALUE), event))
        assertEquals(CommandResult.Dependent, repo.reverse(e))
        assertEquals(CommandResult.Dependent, repo.correct(e, Expense(bank, 49_999, "food"), EntryDetails(day), "x")); assertEquals(120_000L, totals().spending)
        val fixed = (repo.correct(e, Expense(bank, 60_000, "food"), EntryDetails(day), "y") as CommandResult.Success).entryId
        assertEquals(10_000L, db.people().refundTarget(fixed)!!.remaining); assertNull(db.people().refundTarget(e)); assertNull(db.people().refundTarget(r))
        repo.reverse(r); assertEquals(60_000L, db.people().refundTarget(fixed)!!.remaining)
    }
    @Test fun undoImportKeepsRefundedRows() = runBlocking {
        repo.import(listOf(100L, 200L).map { ImportEntry("$it", Expense(bank, it, "food"), EntryDetails(day)) }, emptyList(), "b")
        val id = db.data().effectiveBySource("import:b")[0]; post(Refund(bank, 50, "food", 0), db.ledger().entry(id)!!.logicalEventId)
        assertEquals(1, repo.undoImport("b"))
    }
    @Test fun backupKeepsPeopleAndRejectsOverpaid() = runBlocking {
        val p = repo.ensurePerson("Ali"); post(Lend(bank, recv(p), 100_000)); val e = post(Expense(bank, 9_000, "food")); post(Refund(bank, 1_000, "food", 0), db.ledger().entry(e)!!.logicalEventId)
        val files = LedgerFiles(db); val pass = "fictional passphrase".toCharArray(); val c = files.read(files.backup(pass), pass)
        files.restore(c); assertEquals(100_000L, person(p).owesMe); assertEquals(8_000L, db.people().refundTarget(e)!!.remaining); assertTrue(files.exportCsv().lines()[2].endsWith(",Ali,,"))
        val lend = c.entries.single { it.type == EntryType.LEND }.id
        val flipped = c.copy(postings = c.postings.map { if (it.entryId == lend) it.copy(signedMinor = -it.signedMinor) else it })
        try { files.restore(flipped); fail("accepted") } catch (_: InvalidBackupContents) { }
    }
}
