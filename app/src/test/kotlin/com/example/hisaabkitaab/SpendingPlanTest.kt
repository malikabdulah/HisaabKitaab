package com.example.hisaabkitaab

import com.example.hisaabkitaab.domain.budget.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SpendingPlanTest {
    private val today = LocalDate.of(2026, 3, 22)
    private val base = PlanInputs(33_000_00, 8_000_00, 5_000_00, 0, 0, 0, null)
    private fun plan(i: PlanInputs, last: LocalDate = LocalDate.of(2026, 3, 31)) = SpendingPlanner.plan(i, today, last)

    @Test fun L16_unallocated() = plan(base).run { assertEquals(20_000_00L, available); assertEquals(10, days); assertEquals(2_000_00L, daily); assertEquals(0L, shortfall) }
    @Test fun L29_cardSpendFromFundThenRepaymentNeverDoubleCounts() {
        val before = plan(base).available
        val spent = base.copy(personalFunds = 5_000_00, cardOwed = 3_000_00)
        assertEquals(before, plan(spent).available)
        assertEquals(before, plan(spent.copy(liquid = 30_000_00, cardOwed = 0)).available)
    }
    @Test fun L20_shortfallIsShownNotHidden() = plan(base.copy(liquid = 10_000_00)).run { assertEquals(0L, available); assertEquals(3_000_00L, shortfall); assertEquals(0L, daily) }
    @Test fun budgetLimitsAndRounding() {
        plan(base.copy(budgetRemaining = 1_001)).run { assertEquals(100L, daily); assertTrue(limitedByBudget); assertEquals(20_000_00L, available) }
        assertEquals(0L, plan(base.copy(budgetRemaining = -5)).daily); assertFalse(plan(base.copy(budgetRemaining = 99_999_99)).limitedByBudget)
        assertEquals(1, plan(base, today).days); assertThrows(IllegalArgumentException::class.java) { plan(base, today.minusDays(1)) }
        assertEquals(18_500_00L, plan(base.copy(owedToPeople = 1_000_00, extraReserve = 500_00)).available)
    }
}
