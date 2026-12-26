package com.example.hisaabkitaab

import com.example.hisaabkitaab.domain.budget.*
import com.example.hisaabkitaab.domain.insight.*
import com.example.hisaabkitaab.domain.people.*
import com.example.hisaabkitaab.domain.recurring.Cadence
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PlanningTest {
    private fun d(m: Int, x: Int) = LocalDate.of(2026, m, x)
    private fun e(id: String, m: Int, x: Int, change: Long) = LoanEvent(id, d(m, x), id, change)

    @Test fun repaymentsSettleTheOldestLoanUnlessTied() {
        val l = listOf(e("a", 1, 1, 1_000), e("b", 2, 1, 500), e("p", 3, 1, -700))
        assertEquals(listOf(300L, 500L), Loans.split(l, emptyMap(), emptyMap()).map { it.left }); assertEquals(listOf(800L, 0L), Loans.split(l, mapOf("p" to "b"), emptyMap()).map { it.left }) // 200 more than b needed goes to a
        assertEquals(800L, Loans.split(l, mapOf("p" to "gone"), emptyMap()).sumOf { it.left })
    }
    @Test fun whatIsLeftAlwaysAddsUpToTheTotal() {
        val r = java.util.Random(7)
        repeat(300) {
        val list = ArrayList<LoanEvent>(); var total = 0L
        repeat(12) { i -> val v = if (total == 0L || r.nextBoolean()) 1L + r.nextInt(900) else -(1L + r.nextInt(total.toInt())); total += v; list += e("$i", 1 + i, 1, v) }
        val loans = list.filter { it.change > 0 }.map { it.id }; val tied = list.filter { it.change < 0 && r.nextBoolean() }.associate { it.id to loans[r.nextInt(loans.size)] }
        val s = Loans.split(list, tied, emptyMap()); assertEquals(total, s.sumOf { it.left }); assertTrue(s.all { it.left in 0..it.amount }) }
    }
    @Test fun installmentsMoveOnOnlyWhenPaid() {
        val t = mapOf("a" to LoanTerms(d(2, 10), 300))
        fun at(vararg paid: Long) = Loans.split(listOf(e("a", 1, 1, 1_000)) + paid.mapIndexed { i, v -> e("p$i", 2, 2 + i, -v) }, emptyMap(), t).single()
        at().run { assertEquals(d(2, 10), nextDue); assertEquals(300L, nextAmount) }; at(100).run { assertEquals(d(2, 10), nextDue); assertEquals(200L, nextAmount); assertTrue(overdue(d(2, 11))) }
        at(300).run { assertEquals(d(3, 10), nextDue); assertFalse(overdue(d(2, 11))) }; at(900).run { assertEquals(d(5, 10), nextDue); assertEquals(100L, nextAmount) }; at(1_000).run { assertNull(nextDue); assertEquals(0L, left) }
    }
    @Test fun investingTakesEachThingOffOnce() {
        val i = PlanInputs(100_000, 10_000, 5_000, 20_000, 0, 3_000, 30_000, bills = 12_000)
        InvestPlanner.plan(i, 2_000).run { assertEquals(18_000L, spending); assertEquals(30_000L, free); assertEquals(0L, short); assertEquals(cash, free + setAside + cards + people + bills + spending + reserve) } // Bills are inside the budget, not on top of it
        InvestPlanner.plan(i.copy(owedToPeople = 2_000), 2_000).run { assertEquals(30_000L, free) }
        InvestPlanner.plan(i.copy(liquid = 60_000), 2_000).run { assertEquals(0L, free); assertEquals(10_000L, short) }; InvestPlanner.plan(i.copy(budgetRemaining = null), 0).run { assertEquals(0L, spending) }; InvestPlanner.plan(i.copy(budgetRemaining = -5), 0).run { assertEquals(0L, spending) }
    }
    @Test fun paceCarriesOnEverydaySpendingButNotRent() {
        val start = d(12, 1); val end = LocalDate.of(2027, 1, 1); val list = listOf(DaySpend(d(12, 2), 35_000)) + (1..10).map { DaySpend(d(12, it), 1_000) }
        InsightMath.pace(list, start, end, d(12, 10))!!.run { assertEquals(45_000L, spent); assertEquals(1_000L, perDay); assertEquals(66_000L, projected) }
        assertNull(InsightMath.pace(list, start, end, d(12, 4))); assertNull(InsightMath.pace(emptyList(), start, end, d(12, 20))); assertNull(InsightMath.pace(list, start, end, end)); InsightMath.pace(list, start, end, d(12, 31))!!.run { assertEquals(spent, projected) }
    }
    @Test fun savingsRateWithoutIncomeIsNotAFigure() { assertNull(InsightMath.savingsRate(0, 500)); assertEquals(43, InsightMath.savingsRate(11_300_000, 6_419_525)); assertEquals(-50, InsightMath.savingsRate(100, 150)); assertEquals(100, InsightMath.savingsRate(5, 0)) }
    @Test fun unusualNeedsHistory() {
        fun s(id: String, v: Long, c: String = "food") = SpendEntry(id, id, c, d(12, 1), v)
        val past = (1..6).map { s("h$it", 1_000) }
        assertEquals(listOf("big"), InsightMath.unusual(listOf(s("big", 3_000), s("ok", 2_900), s("new", 90_000, "travel")), past).map { it.id }); assertTrue(InsightMath.unusual(listOf(s("big", 9_000)), past.take(4)).isEmpty())
    }
    @Test fun subscriptions() { assertEquals(13_200L, InsightMath.yearly(1_100, Cadence.MONTHLY, 1)); assertEquals(5_200L, InsightMath.yearly(200, Cadence.WEEKLY, 2)); assertEquals(PriceChange("x", 1_100, 1_400), InsightMath.priceChange("x", listOf(900, 1_100, 1_400))); assertNull(InsightMath.priceChange("x", listOf(5, 5))); assertNull(InsightMath.priceChange("x", listOf(5))) }
}
