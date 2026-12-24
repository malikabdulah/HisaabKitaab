package com.example.hisaabkitaab

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.local.AppDatabase
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import kotlin.system.measureTimeMillis

/** 10,000 synthetic entries through the real import path. Limits are loose guards; times go to logcat. */
@RunWith(AndroidJUnit4::class)
class PerformanceTest {
    @Test fun tenThousandEntries() = runBlocking {
        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "test-perf.db"; context.deleteDatabase(name)
        val db = AppDatabase.open(context, ByteArray(32) { 9 }, name)
        try {
            val repo = LedgerRepository(db); repo.ensureDefaults()
            val first = LocalDate.of(2023, 1, 1)
            val bank = repo.account((repo.createAccount("Bank", AccountKind.BANK, 900_000_000, first) as CommandResult.Success).entryId)!!
            val cats = listOf("food", "travel", "shopping", "transport.fuel")
            fun time(label: String, limit: Long, f: suspend () -> Unit) { val t = measureTimeMillis { runBlocking { f() } }; Log.i("HKPerf", "$label ${t}ms"); assertTrue("$label $t ms", t < limit) }
            time("import", 60_000) {
                val r = repo.import(List(10_000) { ImportEntry("p$it", EntryCommand.Expense(bank, 100L + it, cats[it % 4]), EntryDetails(first.plusDays(it / 8L), "Item $it")) }, emptyList(), "perf")
                assertEquals(ImportOutcome.Done("perf", 10_000, 0), r)
            }
            time("activity", 3_000) { assertEquals(200, db.ledger().activity("", 200).first().size) }
            time("home recent", 3_000) { assertEquals(6, db.ledger().activity("", 6).first().size) }
            time("search", 3_000) { assertEquals(1, db.ledger().activity("Item 9999", 200).first().size) }
            time("balances", 3_000) { assertEquals(900_000_000L - (0 until 10_000).sumOf { 100L + it }, db.ledger().balances().first().single().balanceMinor) }
            time("month", 3_000) { db.ledger().periodTotals(first.toEpochDay(), first.plusMonths(1).toEpochDay()).first() }
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
