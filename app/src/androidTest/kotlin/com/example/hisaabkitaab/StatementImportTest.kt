package com.example.hisaabkitaab

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.app.LedgerServices
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.feature.DataViewModel
import com.example.hisaabkitaab.feature.ImportDone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/** Bank statements against the real encrypted database. The statement is invented. */
@RunWith(AndroidJUnit4::class)
class StatementImportTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-statement.db"
    private lateinit var db: AppDatabase
    private lateinit var services: LedgerServices
    private lateinit var vm: DataViewModel
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 3 }, name); services = LedgerServices(db); services.ledger.ensureDefaults(); vm = DataViewModel(services, context.contentResolver) }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }
    private val csv = "Example Bank\nDate,Description,Debit,Credit,Balance\n2026-03-02,EXAMPLE MART,\"2,500.00\",,\"47,500.00\"\n2026-03-05,SALARY,,\"95,000.00\",\"142,500.00\"\n2026-03-09,EXAMPLE CAFE,700,,\"141,800.00\"\n"
    private suspend fun idle() = withTimeout(20_000) { vm.busy.first { !it } }
    private suspend fun open(text: String): StatementFile { val f = File(context.cacheDir, "s.csv"); f.writeText(text); InstrumentationRegistry.getInstrumentation().runOnMainSync { vm.openCsv(Uri.fromFile(f)) }; idle(); f.delete(); return vm.statement.value ?: throw AssertionError("message ${vm.message.value}") }
    private fun plan(f: StatementFile, a: String) = StatementPlanner.plan(f, f.columns, DateStyle.ISO, a)
    private suspend fun import(p: StatementPlan, a: String, only: Boolean = false): ImportDone {
        val c = vm.checkStatement(p, a.ifEmpty { null }); val rows = if (only) emptyList() else p.rows.filter { it.stableKey !in c.matched && it.stableKey !in c.imported }
        val d = p.closing!! - c.recordedAtEnd - rows.sumOf { it.signedMinor }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { vm.importStatement(p, rows, a, "From statement", d.takeIf { it != 0L }) }; idle(); return vm.imported.value!!
    }
    private suspend fun balances() = db.ledger().balances().first()
    private suspend fun totals() = db.ledger().periodTotals(LocalDate.of(2026, 3, 1).toEpochDay(), LocalDate.of(2026, 4, 1).toEpochDay()).first()

    @Test fun aNewAccountEndsWhereTheStatementDoesAndTheSecondTimeAddsNothing() = runBlocking {
        val done = import(plan(open(csv), ""), ""); assertEquals(3, done.added); val a = balances().single(); assertEquals(14_180_000L, a.balanceMinor); assertEquals(PeriodTotals(9_500_000, 320_000, 9_500_000, 320_000), totals())
        assertFalse(db.manage().latest().first().single().stale) // Checked against the closing balance
        val again = plan(open(csv), a.id); val c = vm.checkStatement(again, a.id); assertEquals(3, c.matched.size + c.imported.size)
        assertEquals(0, import(again, a.id).added); assertEquals(14_180_000L, balances().single().balanceMinor)
    }
    @Test fun sameFileIntoTheSameAccountAndUndo() = runBlocking {
        val a = (services.ledger.createAccount("Bank", AccountKind.BANK, 5_000_000, LocalDate.of(2026, 3, 1)) as CommandResult.Success).entryId
        val first = import(plan(open(csv), a), a); assertEquals(3, first.added); assertFalse(first.adjusted); assertEquals(3, vm.checkStatement(plan(open(csv), a), a).imported.size); assertEquals(0, import(plan(open(csv), a), a).added)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { vm.undoImport(first.batchId) }; idle(); assertEquals(5_000_000L, balances().single().balanceMinor)
        assertEquals(3, import(plan(open(csv), a), a).added); assertEquals(14_180_000L, balances().single().balanceMinor) // It can come back after an undo
    }
    @Test fun whatIsAlreadyRecordedIsLeftAloneAndLaterMonthsOverlap() = runBlocking {
        val a = (services.ledger.createAccount("Bank", AccountKind.BANK, 5_000_000, LocalDate.of(2026, 3, 1)) as CommandResult.Success).entryId
        services.ledger.post(EntryCommand.Expense(services.ledger.account(a)!!, 70_000, "food"), EntryDetails(LocalDate.of(2026, 3, 8), "Coffee"), "hand")
        assertEquals(2, import(plan(open(csv), a), a).added); assertEquals(14_180_000L, balances().single().balanceMinor); assertEquals("Coffee", db.ledger().activity("coffee", 5).first().single().title)
        val next = plan(open("$csv 2026-03-12,EXAMPLE FUEL,\"1,000\",,\"140,800.00\"\n"), a); assertEquals(1, import(next, a).added); assertEquals(14_080_000L, balances().single().balanceMinor)
    }
    @Test fun onlyTheBalance() = runBlocking {
        val a = (services.ledger.createAccount("Bank", AccountKind.BANK, 1_000, LocalDate.of(2026, 3, 1)) as CommandResult.Success).entryId
        import(plan(open(csv), a), a, only = true); assertEquals(14_180_000L, balances().single().balanceMinor); assertEquals(PeriodTotals(0, 0, 0, 0), totals())
    }
    @Test fun aPdfIsNamedNotGuessed() = runBlocking { val f = File(context.cacheDir, "s.csv"); f.writeText("%PDF-1.7 date,amount,balance"); InstrumentationRegistry.getInstrumentation().runOnMainSync { vm.openCsv(Uri.fromFile(f)) }; idle(); assertEquals(R.string.err_not_csv, vm.message.value!!.text); assertNull(vm.statement.value) }
}
