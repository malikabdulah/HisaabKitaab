package com.example.hisaabkitaab

import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.recurring.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class RecurrenceTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
    @Test fun monthEndDoesNotDrift() = assertEquals(listOf(d(2027, 1, 31), d(2027, 2, 28), d(2027, 3, 31), d(2027, 4, 30)), Recurrence.dueDates(d(2026, 12, 31), Cadence.MONTHLY, 1, d(2027, 1, 1), d(2027, 4, 30)))
    @Test fun otherCadences() {
        assertEquals(listOf(d(2026, 1, 15), d(2026, 1, 29)), Recurrence.dueDates(d(2026, 1, 1), Cadence.WEEKLY, 2, d(2026, 1, 2), d(2026, 2, 1)))
        assertEquals(listOf(d(2025, 2, 28), d(2028, 2, 29)), Recurrence.dueDates(d(2024, 2, 29), Cadence.YEARLY, 1, d(2025, 1, 1), d(2028, 12, 31)).let { listOf(it.first(), it.last()) })
        assertEquals(listOf(d(2026, 7, 1)), Recurrence.dueDates(d(2026, 1, 1), Cadence.MONTHLY, 3, d(2026, 4, 2), d(2026, 9, 30)))
        assertTrue(Recurrence.dueDates(d(2026, 5, 1), Cadence.MONTHLY, 1, d(2026, 1, 1), d(2026, 4, 30)).isEmpty())
        assertEquals(listOf(d(2046, 1, 1)), Recurrence.dueDates(d(2020, 1, 1), Cadence.MONTHLY, 1, d(2046, 1, 1), d(2046, 1, 31)))
    }
    private fun past(vararg days: LocalDate, title: String = "Net", amount: (Int) -> Long = { 1000 }) = days.mapIndexed { i, x -> PastEntry(title, false, "bills", "bank", amount(i), x) }
    @Test fun detectsOnlySteadyPatterns() {
        val today = d(2026, 4, 10); val m = arrayOf(d(2026, 1, 5), d(2026, 2, 5), d(2026, 3, 6))
        RecurrenceDetector.detect(past(*m), today).single().run { assertEquals(Cadence.MONTHLY, cadence); assertEquals(d(2026, 4, 6), next); assertEquals(3, times) }
        assertTrue(RecurrenceDetector.detect(past(m[0], m[1]), today).isEmpty()); assertTrue(RecurrenceDetector.detect(past(*m) { if (it == 1) 1200 else 1000 }, today).isEmpty())
        assertTrue(RecurrenceDetector.detect(past(m[0], d(2026, 1, 20), m[2]), today).isEmpty()); assertTrue(RecurrenceDetector.detect(past(*m), d(2026, 6, 1)).isEmpty()); assertTrue(RecurrenceDetector.detect(past(*m, title = " "), today).isEmpty())
    }
    @Test fun billsAlreadyHeldInAFundAreNotKeptBackTwice() {
        fun item(id: String, v: Long, fund: String? = null, income: Boolean = false, status: RecurringStatus = RecurringStatus.ACTIVE) = RecurringEntity(id, id, income, v, "bills", null, fund, Cadence.MONTHLY, 1, d(2026, 3, 10).toEpochDay(), d(2026, 3, 10).toEpochDay(), null, status, 0)
        val items = listOf(item("rent", 500), item("fuel", 300, "f"), item("pay", 9000, income = true), item("old", 700, status = RecurringStatus.PAUSED))
        val due = dueItems(items, listOf(Resolved("rent", d(2026, 3, 10).toEpochDay())), d(2026, 4, 30))
        assertEquals(listOf("fuel", "pay", "fuel", "pay", "rent"), due.map { it.item.id })
        val fund = FundBalance("f", "Fuel", FundKind.PERSONAL, null, false, 450)
        assertEquals(500L + 150L, uncoveredBills(due, listOf(fund))); assertEquals(500L, uncoveredBills(due, listOf(fund.copy(balanceMinor = 600)))); assertEquals(1100L, uncoveredBills(due, emptyList()))
    }
}
