package com.example.hisaabkitaab.domain.budget

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** All amounts are positive. [budgetRemaining] is null when no overall budget applies. */
data class PlanInputs(
    val liquid: Long, val personalFunds: Long, val heldForOthers: Long, val cardOwed: Long,
    val owedToPeople: Long, val extraReserve: Long, val budgetRemaining: Long?,
    /** Bills due by the last day that no fund already covers. */
    val bills: Long = 0,
)
data class SpendingPlan(val available: Long, val shortfall: Long, val days: Int, val daily: Long, val limitedByBudget: Boolean)

/**
 * A planning estimate, not a bank balance. Card debt is always set aside: paying the bill then lowers both the
 * balance and the debt, so a card purchase made from a fund is never subtracted twice. Money others owe the
 * user, expected income and unused card limits are never counted.
 */
object SpendingPlanner {
    fun plan(i: PlanInputs, today: LocalDate, lastDay: LocalDate): SpendingPlan {
        require(lastDay >= today)
        val raw = listOf(i.personalFunds, i.heldForOthers, i.cardOwed, i.owedToPeople, i.extraReserve, i.bills).fold(i.liquid) { a, b -> Math.subtractExact(a, b) }
        val available = maxOf(0, raw)
        val days = ChronoUnit.DAYS.between(today, lastDay).toInt() + 1
        val spendable = i.budgetRemaining?.let { minOf(available, maxOf(0, it)) } ?: available
        // Rounds down, so following the daily figure can never overspend the total.
        return SpendingPlan(available, maxOf(0, -raw), days, spendable / days, spendable < available)
    }
}
