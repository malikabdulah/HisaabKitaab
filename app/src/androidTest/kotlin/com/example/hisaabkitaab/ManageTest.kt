package com.example.hisaabkitaab

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.importexport.LedgerFiles
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ManageTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-manage.db"
    private val day = LocalDate.of(2026, 3, 10)
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var bank: LedgerAccount
    private lateinit var cash: LedgerAccount
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 5 }, name); repo = LedgerRepository(db); repo.ensureDefaults()
        bank = account("Bank", AccountKind.BANK, 1_000_000); cash = account("Cash", AccountKind.CASH, 0) }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }
    private suspend fun account(n: String, k: AccountKind, v: Long) = repo.account((repo.createAccount(n, k, v, day) as CommandResult.Success).entryId)!!
    private suspend fun post(c: EntryCommand, key: String, d: LocalDate = day, title: String = "", notes: String = "") = (repo.post(c, EntryDetails(d, title, notes), key) as CommandResult.Success).entryId
    private suspend fun balance(a: LedgerAccount) = db.manage().balanceAsOf(a.id, Long.MAX_VALUE)
    private suspend fun stale(a: LedgerAccount) = db.manage().latest().first().single { it.accountId == a.id }.stale

    @Test fun editingTransferWithFeeRoundTrips() = runBlocking {
        val id = post(EntryCommand.Transfer(bank, cash, 500_000, 2_500, "fees"), "1", notes = "Note")
        val e = repo.editable(id)!!
        assertEquals(EditableEntry(id, AddType.TRANSFER, 500_000, bank.id, cash.id, null, 2_500, "fees", "", "Note", day.toEpochDay(), 1, null, id), e)
        val row = db.ledger().activity("", 50, listOf(EntryType.TRANSFER)).first().single()
        assertEquals(500_000L, row.amountMinor); assertNull(row.categoryName); assertEquals("Bank → Cash", row.accountNames)
        val new = (repo.correct(id, EntryCommand.Transfer(bank, cash, 400_000), EntryDetails(day), "2") as CommandResult.Success).entryId
        assertEquals(600_000L, balance(bank)); assertEquals(400_000L, balance(cash)); assertEquals(2, repo.editable(new)!!.version); assertNull(repo.editable(id))
    }
    @Test fun cardPaymentAndIncomeAreEditableButOpeningIsNot() = runBlocking {
        val card = account("Card", AccountKind.CREDIT_CARD, -5_000)
        assertEquals(card.id, repo.editable(post(EntryCommand.Transfer(bank, card, 5_000), "1"))!!.toAccountId)
        assertEquals(700L, repo.editable(post(EntryCommand.Income(bank, 700, "income.gift"), "2"))!!.amountMinor)
        assertNull(repo.editable(db.ledger().activity("", 50, listOf(EntryType.OPENING)).first()[0].id))
    }
    @Test fun L30_reconciliationNeedsMatchAndGoesStale() = runBlocking {
        val e = post(EntryCommand.Expense(bank, 10_000, "food"), "1")
        assertEquals(CommandResult.Conflict, repo.reconcile(bank, day, 980_000, null, "r0")); assertTrue(db.manage().latest().first().isEmpty())
        repo.reconcile(bank, day, 990_000, null, "r1"); assertFalse(stale(bank)); assertTrue(db.manage().touchesReconciled(e))
        val later = post(EntryCommand.Expense(bank, 100, "food"), "2", day.plusDays(1)); assertFalse(stale(bank)); assertFalse(db.manage().touchesReconciled(later))
        // Same balance afterwards, but the history changed, so it must still be flagged.
        repo.correct(e, EntryCommand.Expense(bank, 10_000, "travel"), EntryDetails(day), "3"); assertTrue(stale(bank))
        repo.reconcile(bank, day, 990_000, null, "r2"); assertFalse(stale(bank))
    }
    @Test fun adjustmentIsExplicitAndNotIncome() = runBlocking {
        assertTrue(repo.reconcile(bank, day, 1_015_000, "Counted", "r1") is CommandResult.Success)
        assertEquals(1_015_000L, balance(bank)); assertFalse(stale(bank))
        assertEquals(PeriodTotals(0, 0, 0, 0), db.ledger().periodTotals(day.toEpochDay(), day.toEpochDay() + 1).first())
        assertEquals("Counted", db.ledger().activity("", 50, listOf(EntryType.ADJUSTMENT)).first().single().notes)
        assertTrue(repo.reconcile(bank, day, 5, " ", "r2") is CommandResult.Invalid); assertEquals(1_015_000L, balance(bank))
    }
    @Test fun filters() = runBlocking {
        post(EntryCommand.Expense(bank, 10_000, "food.coffee"), "1", title = "100% Chai"); post(EntryCommand.Expense(cash, 20_000, "travel"), "2", day.plusDays(5), notes = "Lahore")
        suspend fun n(q: String = "", acc: String? = null, cat: String? = null, from: LocalDate? = null, to: LocalDate? = null, min: Long? = null, max: Long? = null) =
            db.ledger().activity(q, 50, listOf(EntryType.EXPENSE), acc, cat, from?.toEpochDay(), to?.toEpochDay(), min, max).first().size
        assertEquals(2, n()); assertEquals(1, n("0% c")); assertEquals(0, n("_")); assertEquals(1, n("lahore")); assertEquals(1, n("coffee")); assertEquals(1, n("cash"))
        assertEquals(1, n(acc = cash.id)); assertEquals(1, n(cat = "food")); assertEquals(1, n(from = day.plusDays(1))); assertEquals(1, n(to = day)); assertEquals(1, n(min = 10_001)); assertEquals(1, n(max = 10_000))
    }
    @Test fun categoriesAndAccountsKeepHistory() = runBlocking {
        post(EntryCommand.Expense(bank, 10_000, "food.coffee"), "1")
        db.manage().renameCategory("food.coffee", "Chai"); db.manage().archiveCategory("food", true); repo.ensureDefaults()
        assertTrue(db.ledger().categories().first().none { it.id.startsWith("food") })
        assertEquals("Chai", db.ledger().activity("", 50, listOf(EntryType.EXPENSE)).first().single().categoryName)
        db.manage().renameAccount(bank.id, "Main"); repo.setArchived(bank.id, true); assertEquals(990_000L, db.ledger().balances().first().single { it.name == "Main" }.balanceMinor)
    }
    @Test fun backupKeepsReconciliationsAndReadsOlderFormat() = runBlocking {
        repo.reconcile(bank, day, 1_000_000, null, "r1"); val files = LedgerFiles(db); val pass = "fictional passphrase".toCharArray()
        val c = files.read(files.backup(pass), pass); assertEquals(1, c.reconciliations.size)
        files.restore(c); assertFalse(stale(bank))
        files.restore(c.copy(schema = 2, reconciliations = emptyList())); assertTrue(db.manage().latest().first().isEmpty()); assertEquals(1_000_000L, balance(bank))
    }
}
