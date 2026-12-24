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
}
