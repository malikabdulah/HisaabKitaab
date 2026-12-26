package com.example.hisaabkitaab.domain.people

import java.time.LocalDate

/** [change] is above zero for a loan and below for a repayment or a write-off, in the order they happened. */
data class LoanEvent(val id: String, val day: LocalDate, val title: String, val change: Long)
data class LoanTerms(val due: LocalDate? = null, val installment: Long? = null, val everyMonths: Int = 1)
/** [nextAmount] is due on [nextDue]. Both are null when nothing was agreed. */
data class Loan(val id: String, val day: LocalDate, val title: String, val amount: Long, val left: Long, val terms: LoanTerms, val nextDue: LocalDate?, val nextAmount: Long?) {
    fun overdue(today: LocalDate) = left > 0 && nextDue != null && nextDue < today
}

object Loans {
    /**
     * Splits what one person owes into the loans it came from. A repayment the user tied to a loan goes there; anything over, and any
     * repayment that was not tied, settles the oldest first. What is left always adds up to the person's total.
     */
    fun split(events: List<LoanEvent>, tied: Map<String, String>, terms: Map<String, LoanTerms>): List<Loan> {
        val loans = events.filter { it.change > 0 }.sortedBy { it.day }
        val left = loans.associateTo(LinkedHashMap()) { it.id to it.change }
        var loose = 0L
        events.filter { it.change < 0 }.forEach { p ->
            var rest = -p.change
            tied[p.id]?.let { id -> left[id]?.let { have -> val used = minOf(have, rest); left[id] = have - used; rest -= used } }
            loose += rest
        }
        for (l in loans) { val used = minOf(left.getValue(l.id), loose); left[l.id] = left.getValue(l.id) - used; loose -= used }
        return loans.map { l ->
            val remaining = left.getValue(l.id); val t = terms[l.id] ?: LoanTerms()
            val part = t.installment?.takeIf { it > 0 }
            // An installment counts once it is fully paid, so a part payment does not move the date.
            val due = if (remaining == 0L) null else if (part == null) t.due else t.due?.plusMonths((l.change - remaining) / part * t.everyMonths)
            Loan(l.id, l.day, l.title, l.change, remaining, t, due, if (due == null) null else if (part == null) remaining else minOf(part - (l.change - remaining) % part, remaining))
        }
    }
}
