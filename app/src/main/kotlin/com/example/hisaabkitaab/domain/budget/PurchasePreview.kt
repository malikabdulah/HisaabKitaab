package com.example.hisaabkitaab.domain.budget

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** What an amount would do before it is recorded. [budgetLeft] is below zero once the budget is passed, and null without one. */
data class PurchasePreview(val surplus: Long, val budgetLeft: Long?, val daily: Long?)

object PurchaseSimulator {
    /**
     * Uses the same planner as the rest of the app, so recording the amount gives exactly what was shown. [onCard] raises what is
     * owed instead of lowering the cash. Nothing is written here.
     */
    fun preview(income: Long, spending: Long, amount: Long, comingIn: Boolean, onCard: Boolean, budgetLeft: Long?, plan: PlanInputs?, today: LocalDate, lastDay: LocalDate?): PurchasePreview {
        val surplus = income - spending + if (comingIn) amount else -amount
        val left = budgetLeft?.let { if (comingIn) it else it - amount }
        val after = plan?.let { p -> val b = p.budgetRemaining?.let { if (comingIn) it else it - amount }
            if (comingIn) p.copy(liquid = p.liquid + amount) else if (onCard) p.copy(cardOwed = p.cardOwed + amount, budgetRemaining = b) else p.copy(liquid = p.liquid - amount, budgetRemaining = b) }
        return PurchasePreview(surplus, left, if (after != null && lastDay != null) SpendingPlanner.plan(after, today, lastDay).daily else null)
    }
}

/** A pocket calculator for the number pad: + − × ÷ with the usual order, exact until the end and then rounded to a paisa. */
object PadCalculator {
    const val OPERATORS = "+−×÷"
    /** Null while the sum is unfinished, divides by zero or comes to nothing. A sign at the end is waiting for its number and is left out. */
    fun evaluate(text: String): BigDecimal? {
        val t = text.trimEnd { it in OPERATORS }; if (t.isEmpty()) return null
        val numbers = t.split(*OPERATORS.toCharArray()).map { it.ifEmpty { return null }.let { n -> if (n == ".") return null else BigDecimal(if (n.startsWith(".")) "0$n" else n.trimEnd('.')) } }
        val signs = t.filter { it in OPERATORS }
        var total = BigDecimal.ZERO; var part = numbers[0]; var sign = '+'
        fun fold() { total = if (sign == '+') total + part else total - part }
        signs.forEachIndexed { i, s -> val n = numbers[i + 1]
            when (s) { '×' -> part = part.multiply(n); '÷' -> { if (n.signum() == 0) return null; part = part.divide(n, 12, RoundingMode.HALF_UP) }; else -> { fold(); sign = s; part = n } } }
        fold()
        return total.setScale(2, RoundingMode.HALF_UP).takeIf { it.signum() > 0 }
    }
}
