package com.example.hisaabkitaab

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.capture.ReviewReason
import com.example.hisaabkitaab.domain.ledger.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class CaptureTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-capture.db"
    private val at = 1_773_100_800_000L
    private lateinit var db: AppDatabase
    private lateinit var ledger: LedgerRepository
    private lateinit var capture: CaptureRepository
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 3 }, name); ledger = LedgerRepository(db); capture = CaptureRepository(db) { ZoneOffset.UTC }; ledger.ensureDefaults() }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }
    private suspend fun pending() = db.capture().pending().first()
    private val alert = "You purchased PKR 700 at Example Cafe"

    @Test fun P08_P20_redeliveryIsOneDraftButChangedContentIsKept() = runBlocking {
        val r = (1..6).map { async(Dispatchers.IO) { capture.ingest("app.a", "k", alert, at) } }.awaitAll()
        assertEquals(1, r.count { it is CaptureResult.Drafted }); assertEquals(1, pending().size)
        capture.ingest("app.a", "k", "You purchased PKR 900 at Example Cafe", at); assertEquals(2, pending().size)
    }
    @Test fun P09_P10_references() = runBlocking {
        capture.ingest("app.a", "1", "$alert. Ref AAAA-1", at); capture.ingest("app.a", "2", "$alert. Ref AAAA-2", at)
        assertEquals(2, pending().size); assertTrue(pending().none { "POSSIBLE_DUPLICATE" in it.reasons })
        assertEquals(CaptureResult.AlreadySeen, capture.ingest("app.b", "9", "PKR 700 debited. Ref AAAA-1", at + 1000))
    }
    @Test fun P11_sameAmountIsFlaggedNotMerged() = runBlocking {
        capture.ingest("app.a", "1", alert, at); capture.ingest("app.a", "2", alert, at + 1000)
        assertEquals(1, pending().count { ReviewReason.POSSIBLE_DUPLICATE.name in it.reasons }); assertEquals(2, pending().size)
    }
    @Test fun P03_ignoredTextLeavesNothing() = runBlocking {
        assertTrue(capture.ingest("app.a", "1", "OTP 123456 for payment PKR 1000", at) is CaptureResult.Ignored); assertEquals(0, pending().size)
    }
    @Test fun confirmOnceIgnoreOnceAndManualDuplicateFlag() = runBlocking {
        val day = LocalDate.of(2026, 3, 10)
        val cash = ledger.account((ledger.createAccount("Cash", AccountKind.CASH, 100_000, day) as CommandResult.Success).entryId)!!
        val id = (capture.ingest("app.a", "1", alert, at) as CaptureResult.Drafted).id
        val c = EntryCommand.Expense(cash, 70_000, "food")
        val r = (1..5).map { async(Dispatchers.IO) { ledger.confirmDraft(id, c, EntryDetails(day)) } }.awaitAll()
        assertEquals(1, r.count { !(it as CommandResult.Success).alreadyApplied })
        assertEquals(30_000L, db.ledger().balances().first().single().balanceMinor); assertEquals(0, pending().size)
        assertFalse(capture.ignore(id)); assertEquals(CaptureResult.AlreadySeen, capture.ingest("app.a", "1", alert, at))
        val other = (capture.ingest("app.a", "5", "Paid Rs 55", at) as CaptureResult.Drafted).id
        assertTrue(capture.ignore(other)); assertEquals(CommandResult.Conflict, ledger.confirmDraft(other, c, EntryDetails(day)))
        ledger.post(EntryCommand.Expense(cash, 12_300, "food"), EntryDetails(day), "manual")
        capture.ingest("app.a", "6", "Paid Rs 123", at); assertTrue("POSSIBLE_DUPLICATE" in pending().single().reasons)
    }
}
