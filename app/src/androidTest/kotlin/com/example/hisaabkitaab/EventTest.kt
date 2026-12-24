package com.example.hisaabkitaab

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.domain.ledger.EntryCommand.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class EventTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-events.db"
    private val day = LocalDate.of(2026, 3, 10)
    private val march = Period.monthly(day)
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var bank: LedgerAccount
    private var n = 0
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 1 }, name); repo = LedgerRepository(db); repo.ensureDefaults()
        bank = repo.account((repo.createAccount("Bank", AccountKind.BANK, 2_000_000, day) as CommandResult.Success).entryId)!!
        listOf("trip", "eid").forEach { db.events().save(EventGroupEntity(it, it, createdAt = 0)) } }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }
    private suspend fun post(c: EntryCommand, group: String? = null, refund: String? = null) = (repo.post(c, EntryDetails(day, refundOfEvent = refund, eventLink = group?.let(::EventLink)), "k${n++}") as CommandResult.Success).entryId
    private suspend fun logical(id: String) = db.ledger().entry(id)!!.logicalEventId
    private suspend fun trip(id: String = "trip") = db.events().totals().first().single { it.id == id }
    private suspend fun close() = db.events().latestClose(march.start.toEpochDay(), march.endExclusive.toEpochDay()).first()
    private suspend fun count() = db.events().entryCount(march.start.toEpochDay(), march.endExclusive.toEpochDay()).first()

    @Test fun totalsSeparateOwnSpendingFromWhatWasPaid() = runBlocking {
        val ali = repo.account(PersonBalance.receivable(repo.ensurePerson("Ali")))!!
        post(SharedExpense(bank, 600_000, 200_000, "food", listOf(ali to 400_000L)), "trip"); val hotel = post(Expense(bank, 100_000, "travel"), "trip"); post(Expense(bank, 999, "food"))
        trip().run { assertEquals(300_000L, personal); assertEquals(700_000L, paid); assertEquals(400_000L, shared); assertEquals(2, entries) }
        post(Refund(bank, 30_000, "travel", 0), refund = logical(hotel)); trip().run { assertEquals(270_000L, personal); assertEquals(670_000L, paid); assertEquals(2, entries) }
        assertEquals(listOf("food" to 200_000L, "travel" to 70_000L), db.events().categories("trip").first().map { it.categoryId to it.totalMinor }); assertEquals(3, db.ledger().activity("", 50, groupId = "trip").first().size)
        post(RepaidToUser(bank, ali, 400_000, 0)); assertEquals(670_000L, trip().paid)
    }
    @Test fun linksFollowCorrectionsAndDisturbNothing() = runBlocking {
        val id = post(Expense(bank, 5_000, "food")); repo.reconcile(bank, day, 1_995_000, null, "r")
        db.events().link(EventLinkEntity(logical(id), "trip")); assertFalse(db.manage().latest().first().single().stale); assertEquals(5_000L, trip().personal)
        val fixed = (repo.correct(id, Expense(bank, 7_000, "food"), EntryDetails(day), "c") as CommandResult.Success).entryId; trip().run { assertEquals(7_000L, personal); assertEquals(1, entries) }
        db.events().link(EventLinkEntity(logical(id), "eid")); assertEquals(0L, trip().personal); assertEquals(7_000L, trip("eid").personal)
        repo.reverse(fixed); trip("eid").run { assertEquals(0L, personal); assertEquals(0L, paid); assertEquals(0, entries) }
    }
    @Test fun changingToATransferLeavesTheEventAndDeletingKeepsMoney() = runBlocking {
        val cash = repo.account((repo.createAccount("Cash", AccountKind.CASH, 0, day) as CommandResult.Success).entryId)!!
        val id = post(Expense(bank, 5_000, "food"), "trip"); repo.correct(id, Transfer(bank, cash, 5_000, 100, "fees"), EntryDetails(day), "c"); assertEquals(0L, trip().personal)
        post(Expense(bank, 300, "food"), "trip"); db.events().delete("trip"); assertTrue(db.events().allLinks().isEmpty()); assertEquals(1_994_600L, db.manage().balanceAsOf(bank.id, Long.MAX_VALUE))
    }
    @Test fun closeKeepsFiguresAndNoticesLaterChanges() = runBlocking {
        post(Income(bank, 50_000, "income.salary")); val e = post(Expense(bank, 20_000, "food")); repo.closePeriod(march)
        close()!!.run { assertEquals(1, version); assertEquals(50_000L, income); assertEquals(20_000L, spending); assertEquals(2_030_000L, liquidAtEnd); assertEquals(count(), entryCount) }
        repo.post(Expense(bank, 1, "food"), EntryDetails(LocalDate.of(2026, 4, 1)), "april"); assertEquals(count(), close()!!.entryCount)
        repo.correct(e, Expense(bank, 25_000, "food"), EntryDetails(day), "c"); assertNotEquals(count(), close()!!.entryCount); assertEquals(20_000L, close()!!.spending)
        repo.closePeriod(march); close()!!.run { assertEquals(2, version); assertEquals(25_000L, spending) }; assertEquals(2, db.events().allCloses().size)
    }
    @Test fun backupKeepsEventsAndCloses() = runBlocking {
        val id = post(Expense(bank, 5_000, "food"), "trip"); repo.closePeriod(march)
        val files = LedgerFiles(db); val pass = "fictional passphrase".toCharArray(); val c = files.read(files.backup(pass), pass); db.events().delete("trip"); files.restore(c)
        assertEquals(5_000L, trip().personal); assertEquals(1, close()!!.version); assertTrue(files.exportCsv().lines().any { it.startsWith(id) && it.endsWith(",trip") })
        try { files.restore(c.copy(links = listOf(EventLinkEntity("gone", "trip")))); fail("accepted") } catch (_: InvalidBackupContents) { }
    }
}
