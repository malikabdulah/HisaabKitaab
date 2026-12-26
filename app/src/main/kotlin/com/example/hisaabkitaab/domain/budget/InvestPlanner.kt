package com.example.hisaabkitaab.domain.budget

/** What could be sent to a broker and why. Every line is taken off once. [short] is how much is missing when nothing is free. */
data class InvestPlan(val free: Long, val short: Long, val cash: Long, val setAside: Long, val cards: Long, val people: Long, val bills: Long, val spending: Long, val reserve: Long)

object InvestPlanner {
    /**
     * Starts from the same figures as "Available to spend". Bills are spending too, so of the budget that is left only the part beyond
     * the bills is taken off as well. What is owed to people is always taken off, even when the daily figure leaves it out.
     */
    fun plan(i: PlanInputs, owedToPeople: Long): InvestPlan {
        val spending = maxOf(0, (i.budgetRemaining ?: 0) - i.bills)
        val aside = i.personalFunds + i.heldForOthers
        val people = maxOf(i.owedToPeople, owedToPeople)
        val free = listOf(aside, i.cardOwed, people, i.bills, spending, i.extraReserve).fold(i.liquid) { a, b -> Math.subtractExact(a, b) }
        return InvestPlan(maxOf(0, free), maxOf(0, -free), i.liquid, aside, i.cardOwed, people, i.bills, spending, i.extraReserve)
    }
}
