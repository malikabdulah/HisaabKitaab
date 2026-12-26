package com.example.hisaabkitaab

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.*

/** Matching alerts with records and with each other, and balances the bank reports. All messages are invented. */
@RunWith(AndroidJUnit4::class)
class BalanceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-balance.db"
    private val day = LocalDate.of(2026, 3, 10)
    private fun at(h: Int, m: Int = 0, d: LocalDate = day) = d.atTime(h, m).toInstant(ZoneOffset.UTC).toEpochMilli()
    private lateinit var db: AppDatabase
    private lateinit var ledger: LedgerRepository
    private lateinit var capture: CaptureRepository
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 3 }, name); ledger = LedgerRepository(db); capture = CaptureRepository(db) { ZoneOffset.UTC }; ledger.ensureDefaults() }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }

    private suspend fun pending() = db.capture().pending().first()
    private suspend fun alert(text: String, source: String = "bank", h: Int = 12, m: Int = 0, channel: Channel = Channel.NOTIFICATION, d: LocalDate = day) =
        db.capture().draft((capture.ingest(source, "$source$h$m", text, at(h, m, d), channel) as CaptureResult.Drafted).id)!!
    private suspend fun account(name: String, opening: Long, kind: AccountKind = AccountKind.BANK, d: LocalDate = day.minusDays(5)) = ledger.account((ledger.createAccount(name, kind, opening, d) as CommandResult.Success).entryId)!!
    private suspend fun balance(id: String) = db.ledger().balances().first().single { it.id == id }.balanceMinor
    private suspend fun totals() = db.ledger().periodTotals(day.withDayOfMonth(1).toEpochDay(), day.plusMonths(1).toEpochDay()).first()
    private val debit = "PKR 2,500.00 debited from a/c **1234 at Example Mart. Ledger balance PKR 47,500.00"

    @Test fun newAccountEndsAt47500WhicheverWayItStarts() = runBlocking {
        val d = alert(debit); assertEquals(4_750_000L, d.balanceMinor)
        val a = (ledger.openFromBalance("One", AccountKind.BANK, d.id, covered = true) as CommandResult.Success).entryId
        assertEquals(4_750_000L, balance(a)); assertEquals(0, pending().size); assertEquals(0L, totals().spending); assertEquals("1234", db.ledger().account(a)!!.maskedIdentifier)
        assertEquals(CommandResult.Conflict, ledger.openFromBalance("Again", AccountKind.BANK, d.id, covered = true)) // A second tap makes no second account

        val e = alert(debit, source = "other")
        val b = (ledger.openFromBalance("Two", AccountKind.BANK, e.id, covered = false) as CommandResult.Success).entryId
        assertEquals(5_000_000L, balance(b)); assertEquals(1, pending().size)
        ledger.confirmDraft(e.id, EntryCommand.Expense(ledger.account(b)!!, 250_000, "food"), EntryDetails(day)); assertEquals(4_750_000L, balance(b)); assertEquals(250_000L, totals().spending)
        assertEquals(0L, totals().income) // Opening balances are nobody's income
    }
    @Test fun aSnapshotCoversEarlierAlertsForThatAccountOnly() = runBlocking {
        alert("PKR 900 debited from a/c **1234 at Example Cafe", h = 9); val other = alert("PKR 700 debited from a/c **9999 at Example Cafe", h = 10); val d = alert(debit); alert("PKR 100 debited from a/c **1234 at Example Cafe", h = 13)
        assertEquals(1, db.capture().alsoCovered(d.source, d.accountHint, d.receivedAt, d.id)); ledger.openFromBalance("One", AccountKind.BANK, d.id, true)
        assertEquals(setOf(70_000L, 10_000L), pending().map { it.amountMinor }.toSet()); assertTrue(pending().any { it.id == other.id })
    }
    @Test fun aDifferenceOf500IsRefusedUntilExplainedAndStaysOutOfSpending() = runBlocking {
        val a = account("Bank", 5_000_000); val d = alert("PKR 2,500.00 debited from a/c **1234. Ledger balance PKR 47,000.00")
        ledger.confirmDraft(d.id, EntryCommand.Expense(a, 250_000, "food"), EntryDetails(day)); assertEquals(4_750_000L, balance(a.id))
        assertEquals(CommandResult.Conflict, ledger.checkReported(a, day, d.occurredAt!!, 4_700_000, null, d.id, "k")); assertEquals(1, db.capture().balances().first().size)
        repeat(2) { assertTrue(ledger.checkReported(a, day, d.occurredAt!!, 4_700_000, "bank charge I missed", d.id, "k") is CommandResult.Success) } // Confirmed twice, recorded once
        assertEquals(4_700_000L, balance(a.id)); assertEquals(PeriodTotals(0, 250_000, 0, 250_000), totals()); assertEquals(0, db.capture().balances().first().size)
        val adjustment = db.ledger().activity("", 50).first().single { it.type == EntryType.ADJUSTMENT }; assertEquals("bank charge I missed", adjustment.notes)
        ledger.reverse(adjustment.id); assertEquals(4_750_000L, balance(a.id)) // And it can be undone
    }
    @Test fun laterEntriesOnTheSameDayAreKept() = runBlocking {
        val a = account("Bank", 1_000_000); val d = alert("Available balance in a/c **1234 is PKR 10,000.00 at 11:00", h = 12)
        val later = alert("PKR 500 debited from a/c **1234 at 15:30", h = 16); ledger.confirmDraft(later.id, EntryCommand.Expense(a, 50_000, "food"), EntryDetails(day))
        val then = db.capture().balanceAt(a.id, day.toEpochDay(), d.occurredAt!!); assertEquals(1_000_000L, then.minor); assertEquals(-50_000L, then.later); assertFalse(then.unsure)
        assertTrue(ledger.checkReported(a, day, d.occurredAt!!, 1_000_000, null, d.id, "k") is CommandResult.Success); assertEquals(950_000L, balance(a.id))
        ledger.post(EntryCommand.Expense(a, 100, "food"), EntryDetails(day), "by hand"); assertTrue(db.capture().balanceAt(a.id, day.toEpochDay(), d.occurredAt!!).unsure)
    }
    @Test fun anOlderFigureCannotReplaceANewerCheck() = runBlocking {
        val a = account("Bank", 1_000_000); ledger.reconcile(a, day.plusDays(1), 1_000_000, null, "new"); val d = alert("Ledger balance in a/c **1234 is PKR 9,000.00")
        assertEquals(CommandResult.Dependent, ledger.checkReported(a, day, d.occurredAt!!, 900_000, "old", d.id, "k")); assertEquals(1_000_000L, balance(a.id))
    }
    @Test fun aBalanceAloneIsNotIncomeAndOnlyTheNewestWaits() = runBlocking {
        alert("Ledger balance in a/c **1234 is PKR 9,000.00", h = 9); alert("Ledger balance in a/c **1234 is PKR 8,000.00", h = 10)
        assertEquals(listOf(800_000L), pending().map { it.balanceMinor }); assertNull(pending().single().amountMinor); assertEquals(PeriodTotals(0, 0, 0, 0), totals()); assertTrue(capture.matches(pending()).isEmpty())
    }
    @Test fun cardDebtIsNotCash() = runBlocking {
        val card = account("Card", -500_000, AccountKind.CREDIT_CARD); val d = alert("Card ending 4321 charged PKR 1,000 at Example Mart. Outstanding PKR 6,000. Available limit PKR 94,000")
        ledger.confirmDraft(d.id, EntryCommand.Expense(card, 100_000, "food"), EntryDetails(day)); assertEquals(600_000L, d.balanceMinor)
        assertTrue(ledger.checkReported(card, day, d.occurredAt!!, -600_000, null, d.id, "k") is CommandResult.Success); assertEquals(-600_000L, balance(card.id))
    }

    /** One payment, told four ways. */
    @Test fun smsNotificationEmailAndStatementAreOnePayment() = runBlocking {
        val a = account("Bank", 1_000_000)
        val first = alert("PKR 700 debited from a/c **1234 at Example Mart", "bank.app"); val sms = alert("Rs 700 paid at Example Mart. Ledger balance Rs 9,300", "sms", 12, 2, Channel.SMS); val email = alert("Transaction Type: Debit\nAmount: PKR 700\nMerchant: Example Mart\nDate: 10 Mar 2026", "paste", 20, 0, Channel.SHARED)
        val m = capture.matches(pending()); assertEquals(first.id, m[sms.id]!!.twin!!.id); assertNull(m[first.id]!!.twin); assertNotNull(m[email.id]!!.twin)
        assertTrue(capture.merge(sms.id, first.id)); assertTrue(capture.merge(email.id, first.id)); assertFalse(capture.merge(email.id, first.id))
        val kept = pending().single(); assertEquals(930_000L, kept.balanceMinor); assertEquals("1234", kept.accountHint)
        ledger.confirmDraft(kept.id, EntryCommand.Expense(a, 70_000, "food"), EntryDetails(day, "Example Mart")); assertEquals(70_000L, totals().spending)
    }
    @Test fun twoEqualPurchasesInOneShopBothStand() = runBlocking {
        val a = account("Bank", 1_000_000); val x = alert("PKR 700 debited at Example Mart", h = 10); val y = alert("PKR 700 debited at Example Mart", h = 15)
        val m = capture.matches(pending()); assertNull(m[x.id]!!.twin); assertNull(m[y.id]!!.twin)
        listOf(x, y).forEach { ledger.confirmDraft(it.id, EntryCommand.Expense(a, 70_000, "food"), EntryDetails(day)) }; assertEquals(140_000L, totals().spending)
    }
    @Test fun somethingTypedByHandIsLinkedNotAddedAgain() = runBlocking {
        val a = account("Bank", 1_000_000); val e = (ledger.post(EntryCommand.Expense(a, 70_000, "food"), EntryDetails(day.minusDays(1), "Lunch"), "hand") as CommandResult.Success).entryId; val d = alert("PKR 700 debited at Example Mart")
        assertEquals("Lunch", capture.matches(pending())[d.id]!!.entries.single().title); assertTrue(capture.link(d.id, e)); assertEquals(0, pending().size); assertEquals(70_000L, totals().spending)
        assertEquals(CommandResult.Conflict, ledger.confirmDraft(d.id, EntryCommand.Expense(a, 70_000, "food"), EntryDetails(day)))
        assertTrue(alert("PKR 700 debited at Example Mart", h = 18).let { n -> capture.matches(pending())[n.id]!!.entries.isEmpty() }) // Already spoken for
        assertTrue(capture.unlink(d.id)); assertEquals(2, pending().size)
    }
    @Test fun twoHalvesOfATransferAreOneMovementWithItsFeeOnce() = runBlocking {
        val bank = account("Bank", 1_000_000); val wallet = account("Wallet", 0, AccountKind.DIGITAL_WALLET)
        val out = alert("PKR 5,025 debited from a/c **1234. Fee PKR 25", "bank.app").let { alert("PKR 5,000 transferred from your a/c **1234. Fee PKR 25", "bank.app", 12, 30) }; val into = alert("PKR 5,000 received in your wallet", "wallet.app", 12, 31)
        assertEquals(into.id, capture.matches(pending())[out.id]!!.pair!!.id); val r = ledger.confirmTransfer(out.id, into.id, bank, wallet, "fees") as CommandResult.Success
        assertTrue((ledger.confirmTransfer(out.id, into.id, bank, wallet, "fees") as CommandResult.Success).alreadyApplied)
        assertEquals(497_500L, balance(bank.id)); assertEquals(500_000L, balance(wallet.id)); assertEquals(PeriodTotals(0, 2_500, 0, 2_500), totals())
        // Only the fee reaches the scale; the transfer itself weighs nothing.
        assertEquals(listOf(2_500L to 0L), db.ledger().weights(day.toEpochDay(), day.toEpochDay() + 1).first().map { it.spending to it.income }); ledger.reverse(r.entryId); assertEquals(1_000_000L, balance(bank.id))
    }
    @Test fun refundsAreNotPairedOrTurnedIntoTransfers() = runBlocking {
        alert("PKR 700 debited from a/c **1234 at Example Mart", h = 9); val back = alert("Refund of PKR 700 credited to card **4321", h = 11); assertNull(capture.matches(pending())[back.id]!!.pair)
    }
    @Test fun nothingOfTheMessageIsStored() = runBlocking {
        alert("PKR 700 debited from a/c **1234 at Example Mart. Secretword. Ref ABCD12345"); ledger.openFromBalance("x", AccountKind.BANK, alert(debit, "z").id, true)
        db.openHelper.readableDatabase.query("SELECT * FROM capture_draft").use { c -> while (c.moveToNext()) for (i in 0 until c.columnCount) { val v = c.getString(i).orEmpty(); assertFalse(c.getColumnName(i), v.contains("Secretword") || v.contains("ABCD12345") || v.contains("debited")) } }
    }
}
