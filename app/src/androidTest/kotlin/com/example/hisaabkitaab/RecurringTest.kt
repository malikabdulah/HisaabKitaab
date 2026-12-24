package com.example.hisaabkitaab

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.domain.ledger.EntryCommand.*
import com.example.hisaabkitaab.domain.recurring.Cadence
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class RecurringTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-recurring.db"
    private val day = LocalDate.of(2026, 3, 10)
    private val due = day.toEpochDay()
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var bank: LedgerAccount
    private val rent = RecurringEntity("rent", "Rent", false, 30_000, "housing", cadence = Cadence.MONTHLY, anchorDay = due, activeFrom = due, createdAt = 0)
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 4 }, name); repo = LedgerRepository(db); repo.ensureDefaults()
        bank = repo.account((repo.createAccount("Bank", AccountKind.BANK, 1_000_000, day) as CommandResult.Success).entryId)!!; db.recurring().save(rent) }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }
    private suspend fun open() = dueItems(db.recurring().allItems(), db.recurring().resolvedNow(), day.plusMonths(1)).map { it.dueDay }
    private suspend fun balance() = db.manage().balanceAsOf(bank.id, Long.MAX_VALUE)
    private val pay get() = Expense(bank, 30_000, "housing")
    private val next = day.plusMonths(1).toEpochDay()

    @Test fun dueDatesNeverPostThemselvesAndArePaidOnce() = runBlocking {
        assertEquals(listOf(due, next), open()); assertEquals(1_000_000L, balance())
        val r = (1..6).map { i -> async(Dispatchers.IO) { repo.postDue("rent", due, pay, EntryDetails(day), "k$i") } }.awaitAll()
        assertEquals(1, r.count { it is CommandResult.Success }); assertEquals(970_000L, balance()); assertEquals(listOf(next), open())
    }
    @Test fun reversingReopensAndCorrectingDoesNot() = runBlocking {
        val id = (repo.postDue("rent", due, pay, EntryDetails(day), "k") as CommandResult.Success).entryId
        val fixed = (repo.correct(id, Expense(bank, 31_000, "housing"), EntryDetails(day), "k2") as CommandResult.Success).entryId; assertEquals(listOf(next), open())
        repo.reverse(fixed); assertEquals(listOf(due, next), open())
        assertTrue(repo.postDue("rent", due, pay, EntryDetails(day), "k3") is CommandResult.Success); assertEquals(listOf(next), open())
    }
    @Test fun matchingUsesEachPaymentOnce() = runBlocking {
        val e = (repo.post(pay, EntryDetails(day.plusDays(1), "Rent"), "m") as CommandResult.Success).entryId; val income = (repo.post(Income(bank, 30_000, "income.gift"), EntryDetails(day), "i") as CommandResult.Success).entryId
        assertEquals(listOf(e), db.recurring().candidates(false, due - 7, due + 7, due)); assertFalse(repo.matchDue("rent", due, income))
        assertTrue(repo.matchDue("rent", due, e)); assertFalse(repo.matchDue("rent", next, e)); assertEquals(listOf(next), open()); assertTrue(db.recurring().candidates(false, due - 7, due + 7, due).isEmpty())
        assertEquals(1, db.recurring().history(0).first().count { it.title == "Rent" })
    }
    @Test fun rejectedPaymentLeavesItDueAndDraftCanSettleIt() = runBlocking {
        assertTrue(repo.postDue("rent", due, Expense(bank, 0, "housing"), EntryDetails(day), "bad") is CommandResult.Invalid); assertEquals(2, open().size)
        val draft = (CaptureRepository(db).ingest("app", "1", "Paid Rs 300 Ref AA-11", 1_773_100_800_000) as CaptureResult.Drafted).id
        assertTrue(repo.postDue("rent", due, pay, EntryDetails(day), "d", draft) is CommandResult.Success); assertTrue(db.capture().pending().first().isEmpty()); assertEquals(listOf(next), open())
    }
    @Test fun remindersAreAnnouncedOnceAndNotForPaidDates() = runBlocking {
        val r = com.example.hisaabkitaab.platform.background.DueReminders
        assertTrue(r.pending(db, day).isEmpty()); db.recurring().save(rent.copy(remindDaysBefore = 3))
        assertTrue(r.pending(db, day.minusDays(4)).isEmpty()); val p = r.pending(db, day.minusDays(3)); assertEquals(listOf(DueReminderEntity("rent", due)), p)
        db.recurring().markReminded(p); assertTrue(r.pending(db, day).isEmpty())
        repo.postDue("rent", next, pay, EntryDetails(day), "k"); assertTrue(r.pending(db, day.plusMonths(1)).isEmpty())
    }
    @Test fun reminderShowsNoPrivateDetails() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation(); val r = com.example.hisaabkitaab.platform.background.DueReminders
        if (android.os.Build.VERSION.SDK_INT >= 33) inst.uiAutomation.grantRuntimePermission(context.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        val m = context.getSystemService(android.app.NotificationManager::class.java); m.cancelAll()
        db.recurring().save(rent.copy(remindDaysBefore = 0)); r.check(context, db, day)
        var shown = m.activeNotifications; repeat(20) { if (shown.isEmpty()) { delay(100); shown = m.activeNotifications } }
        val x = shown.single().notification.extras; val text = "${x.getCharSequence("android.title")} ${x.getCharSequence("android.text")}"
        assertTrue(text.contains("due soon")); assertFalse(text.contains("Rent")); assertFalse(text.any(Char::isDigit))
        m.cancelAll(); delay(300); r.check(context, db, day.plusDays(1)); delay(300); assertEquals(0, m.activeNotifications.size)
    }
    @Test fun skipDeleteAndBackup() = runBlocking {
        db.recurring().resolve(listOf(OccurrenceEntity("rent", due, true))); assertEquals(listOf(next), open()); repo.postDue("rent", next, pay, EntryDetails(day), "k"); assertTrue(open().isEmpty())
        val files = LedgerFiles(db); val pass = "fictional passphrase".toCharArray(); val c = files.read(files.backup(pass), pass)
        db.recurring().delete("rent"); assertEquals(970_000L, balance()); files.restore(c); assertTrue(open().isEmpty()); assertEquals(1, db.recurring().allItems().size)
        try { files.restore(c.copy(recurring = listOf(rent.copy(categoryId = "gone")))); fail("accepted") } catch (_: InvalidBackupContents) { }
    }
}
