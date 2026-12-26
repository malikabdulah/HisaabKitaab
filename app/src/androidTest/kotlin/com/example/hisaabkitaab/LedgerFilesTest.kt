package com.example.hisaabkitaab

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.StringReader
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class LedgerFilesTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context: Context = inst.targetContext
    @get:Rule val migrations = MigrationTestHelper(inst, AppDatabase::class.java, emptyList(), FrameworkSQLiteOpenHelperFactory())
    private val name = "test-files.db"
    private val day = LocalDate.of(2026, 3, 10)
    private val start = LocalDate.of(2026, 3, 1).toEpochDay()
    private val end = LocalDate.of(2026, 4, 1).toEpochDay()
    private val pass = "fictional passphrase".toCharArray()
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var files: LedgerFiles
    private lateinit var bank: LedgerAccount

    @Before fun setUp() = runBlocking {
        context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 7 }, name); repo = LedgerRepository(db); files = LedgerFiles(db)
        repo.ensureDefaults(); bank = repo.account((repo.createAccount("Bank, \"Main\"", AccountKind.BANK, 1_000_000, day) as CommandResult.Success).entryId)!!
    }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }
    private suspend fun spend(v: Long, category: String, key: String, title: String = "") =
        (repo.post(EntryCommand.Expense(bank, v, category), EntryDetails(day, title), key) as CommandResult.Success).entryId
    private suspend fun totals() = db.ledger().periodTotals(start, end).first()

    @Test fun migrationsKeepRecords() {
        migrations.createDatabase("mig.db", 1).use { it.execSQL("INSERT INTO account VALUES('a','Old','CASH','PKR',NULL,0,1)") }
        migrations.runMigrationsAndValidate("mig.db", 12, true).use { d ->
            d.query("SELECT name FROM account").use { c -> assertTrue(c.moveToFirst()); assertEquals("Old", c.getString(0)) }
        }
    }
    @Test fun budgetsIncludeSubcategoriesAndRefunds() = runBlocking {
        db.data().setBudget(BudgetEntity("food", 100_000, 0)); db.data().setBudget(BudgetEntity(BudgetEntity.OVERALL, 500_000, 0))
        spend(60_000, "food", "1"); spend(70_000, "food.coffee", "2"); spend(10_000, "travel", "3")
        repo.post(EntryCommand.Refund(bank, 5_000, "food", 60_000), EntryDetails(day), "4")
        val b = db.data().budgets(start, end).first()
        assertEquals(listOf(BudgetEntity.OVERALL to 135_000L, "food" to 125_000L), b.map { it.scope to it.spentMinor })
        assertEquals(0L, db.data().budgets(end, end + 30).first()[0].spentMinor)
    }
    /** Whatever the app lets someone record, its own backup must accept back. */
    @Test fun everythingTheAppAcceptsCanBeRestored() = runBlocking {
        val today = LocalDate.now().toEpochDay()
        // A rule learned from the longest title, including characters that grow when normalised.
        listOf("a".repeat(120), "\uFDFA".repeat(120)).forEachIndexed { i, t -> db.rules().save(RuleEntity("r$i", RuleEngine.normalize(t), categoryId = "food", createdAt = 1)) }
        // One file imported and undone again and again.
        val row = ImportEntry("k".repeat(64), EntryCommand.Expense(bank, 100, "food"), EntryDetails(day, "x".repeat(120), "n".repeat(2000)))
        repeat(60) { val b = "batch$it"; assertEquals(1, (repo.import(listOf(row), emptyList(), b) as ImportOutcome.Done).added); assertEquals(1, repo.undoImport(b)) }
        // The largest and smallest amounts, and the first and last dates the date picker offers.
        repo.post(EntryCommand.Income(bank, com.example.hisaabkitaab.core.money.Money.MAX_MINOR, "income.salary"), EntryDetails(LocalDate.of(1900, 1, 1)), "max")
        repo.post(EntryCommand.Expense(bank, 1, "food"), EntryDetails(LocalDate.of(2100, 12, 31)), "min")
        db.recurring().save(RecurringEntity("w", "t".repeat(60), false, 1, "food", cadence = com.example.hisaabkitaab.domain.recurring.Cadence.WEEKLY, every = 12, anchorDay = today, activeFrom = today, createdAt = 1))
        val before = files.exportCsv()
        files.restore(files.read(files.backup(pass), pass))
        assertEquals(before, files.exportCsv())
    }
    @Test fun backupRestoresExactlyAndBadBackupChangesNothing() = runBlocking {
        val e = spend(1000, "food", "1", "First"); repo.correct(e, EntryCommand.Expense(bank, 2500, "travel"), EntryDetails(day, "Fixed"), "2")
        db.data().setBudget(BudgetEntity("food", 100_000, 0))
        val csv = files.exportCsv(); val saved = files.backup(pass)
        spend(99_900, "shopping", "3")
        val good = files.read(saved, pass)
        val p = good.postings
        listOf(good.copy(postings = p.drop(1)), good.copy(postings = listOf(p[0].copy(signedMinor = p[0].signedMinor + 1)) + p.drop(1)),
            good.copy(entries = good.entries.drop(1)), good.copy(accounts = good.accounts.drop(1))).forEach { bad ->
            try { files.restore(bad); fail("accepted a corrupt backup") } catch (_: InvalidBackupContents) { }
        }
        assertEquals(102_400L, totals().spending)
        files.restore(good)
        assertEquals(csv, files.exportCsv()); assertEquals(PeriodTotals(0, 2500, 0, 2500), totals()); assertEquals(1, db.data().allBudgets().size)
        assertTrue((repo.post(EntryCommand.Expense(bank, 2500, "travel"), EntryDetails(day), "2") as CommandResult.Success).alreadyApplied)
    }
    @Test fun exportIsParsableAndSafe() = runBlocking {
        spend(123_456, "food", "1", "=HYPERLINK(\"x\")"); val gone = spend(500, "food", "2"); repo.reverse(gone)
        val rows = Csv.read(StringReader(files.exportCsv())); val h = rows[0]
        assertEquals(3, rows.size)
        val r = rows.last()
        assertEquals("'=HYPERLINK(\"x\")", r[h.indexOf("title")]); assertEquals("1234.56", r[h.indexOf("personal_spending")])
        assertEquals("-1234.56", r[h.indexOf("liquid_change")]); assertEquals("Bank, \"Main\"", r[h.indexOf("from_account")])
    }
    @Test fun importIsAtomicRepeatableAndUndoable() = runBlocking {
        fun row(k: String, v: Long) = ImportEntry(k, EntryCommand.Expense(bank, v, "food"), EntryDetails(day))
        val rows = listOf(row("a", 100), row("b", 200))
        assertTrue(repo.import(rows + row("c", 0), emptyList(), "x") is ImportOutcome.Failed); assertEquals(0L, totals().spending)
        assertEquals(ImportOutcome.Done("one", 2, 0), repo.import(rows, emptyList(), "one"))
        assertEquals(ImportOutcome.Done("two", 0, 2), repo.import(rows, emptyList(), "two")); assertEquals(300L, totals().spending)
        assertEquals(2, repo.undoImport("one")); assertEquals(0L, totals().spending)
        assertEquals(ImportOutcome.Done("three", 2, 0), repo.import(rows, emptyList(), "three"))
        val id = db.data().effectiveBySource("import:three")[0]
        repo.correct(id, EntryCommand.Expense(bank, 150, "food"), EntryDetails(day), "fix")
        assertEquals(ImportOutcome.Done("four", 0, 2), repo.import(rows, emptyList(), "four"))
    }
}
