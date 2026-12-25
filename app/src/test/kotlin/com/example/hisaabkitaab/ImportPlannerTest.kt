package com.example.hisaabkitaab

import com.example.hisaabkitaab.data.importexport.*
import org.junit.Assert.*
import org.junit.Test
import java.io.StringReader
import java.time.LocalDate

class ImportPlannerTest {
    private val file = Csv.read(StringReader("""Name,Amount,Date,Category,Payment,Month
Chai,"Rs. 1,250.50","December 5, 2026",Food (https://www.notion.so/Food-0),Cash,Dec
Bus,PKR 50,"December 5, 2026 3:00 PM",Transportation,Cash,Dec
Bus,PKR 50,"December 5, 2026 3:00 PM",Transportation,Cash,Dec
Bad,abc,"December 6, 2026",Food,Cash,Dec
NoDate,10,,Food,Cash,Dec"""))
    private val rows = file.drop(1)
    private val map = ImportPlanner.suggest(file[0])!!

    @Test fun plansNotionExport() {
        val p = ImportPlanner.plan(rows, map, DateStyle.LONG, "EXPENSE")
        assertEquals(listOf(125050L, 5000L, 5000L), p.valid.map { it.amountMinor })
        assertEquals("Food", p.valid[0].category); assertEquals("Cash", p.valid[0].account)
        assertTrue(p.valid.all { it.date == LocalDate.of(2026, 12, 5) })
        assertEquals(listOf(5 to RowProblem.AMOUNT, 6 to RowProblem.DATE), p.invalid)
    }
    @Test fun identicalRowsAreDistinctButStable() {
        val a = ImportPlanner.plan(rows, map, DateStyle.LONG, "EXPENSE").valid.map { it.stableKey }
        assertEquals(3, a.toSet().size); assertEquals(a, ImportPlanner.plan(rows, map, DateStyle.LONG, "EXPENSE").valid.map { it.stableKey })
        assertNotEquals(a, ImportPlanner.plan(rows, map, DateStyle.LONG, "INCOME").valid.map { it.stableKey })
    }
    @Test fun ambiguousDatesNeedAChoice() {
        assertEquals(listOf(DateStyle.DAY_FIRST, DateStyle.MONTH_FIRST), ImportPlanner.dateStyles(listOf(listOf("03/04/2026")), 0))
        assertEquals(listOf(DateStyle.DAY_FIRST), ImportPlanner.dateStyles(listOf(listOf("03/04/2026"), listOf("25/12/2026")), 0))
        assertEquals(listOf(DateStyle.LONG), ImportPlanner.dateStyles(rows, map.date))
        assertNull(DateStyle.DAY_FIRST.parse("31/02/2026"))
    }
    @Test fun missingColumnsAreNotGuessed() = assertNull(ImportPlanner.suggest(listOf("Name", "Month")))

    @Test fun impossibleYearsAreRefused() {
        listOf("3024-05-01", "0024-05-01", "1899-12-31", "2101-01-01").forEach { assertEquals(it, null, DateStyle.ISO.parse(it)) }
        listOf("1900-01-01", "2100-12-31", "2024-02-29").forEach { assertEquals(it, it, DateStyle.ISO.parse(it).toString()) }
        assertEquals(null, DateStyle.ISO.parse("2023-02-29"))
    }
    @Test fun oneBadDateDoesNotSpoilTheFile() {
        fun styles(vararg d: String) = ImportPlanner.dateStyles(d.map { listOf(it) }, 0)
        assertEquals(listOf(DateStyle.ISO), styles("2026-12-01", "2026-12-02", "2026-02-30", "3024-01-01", "2026-12-05"))
        assertEquals(listOf(DateStyle.DAY_FIRST), styles("13/12/2026", "05/12/2026"))
        // Never guessed: a bad date may be the only clue that the order is the other way round.
        assertEquals(listOf(DateStyle.DAY_FIRST, DateStyle.MONTH_FIRST), styles("13/12/2026", "05/12/2026", "06/12/2026", "31/31/2026"))
        assertEquals(emptyList<DateStyle>(), styles("tea", "milk", "2026-12-01")); assertEquals(emptyList<DateStyle>(), styles())
        val plan = ImportPlanner.plan(listOf(listOf("5", "2026-12-01"), listOf("5", "2026-02-30"), listOf("-5", "2026-12-01"), listOf("0", "2026-12-01")), ColumnMapping(0, 1, null, null, null, null), DateStyle.ISO, "EXPENSE")
        assertEquals(1, plan.valid.size); assertEquals(listOf(3 to RowProblem.DATE, 4 to RowProblem.AMOUNT, 5 to RowProblem.AMOUNT), plan.invalid)
    }
    @Test fun rowsFarInTheFutureAreReported() {
        val plan = ImportPlanner.plan(listOf(listOf("5", "2026-12-01"), listOf("5", "2027-01-25"), listOf("5", "2027-01-26")), ColumnMapping(0, 1, null, null, null, null), DateStyle.ISO, "EXPENSE", java.time.LocalDate.of(2027, 1, 25))
        assertEquals(2, plan.valid.size); assertEquals(listOf(4 to RowProblem.DATE), plan.invalid)
    }
}
