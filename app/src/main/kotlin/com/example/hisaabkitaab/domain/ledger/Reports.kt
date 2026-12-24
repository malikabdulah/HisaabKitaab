package com.example.hisaabkitaab.domain.ledger

import com.example.hisaabkitaab.core.money.sumExact
import com.example.hisaabkitaab.core.time.Period
import java.time.LocalDate

data class PeriodMetrics(val income: Long, val personalSpending: Long, val inflow: Long, val outflow: Long) {
    val netCashFlow get() = inflow - outflow
}

/** Reference definitions of every metric. SQL aggregates must agree with these. */
object Reports {
    /** Signed ledger balance: positive for assets held, negative for amounts owed. */
    fun balance(entries: List<Entry>, accountId: String, asOf: LocalDate = LocalDate.MAX): Long =
        entries.filter { it.date <= asOf }.flatMap { it.postings }
            .filter { it.account.id == accountId }.map { it.signedMinor }.sumExact()

    fun liquidBalance(entries: List<Entry>, asOf: LocalDate = LocalDate.MAX): Long =
        entries.filter { it.date <= asOf }.flatMap { it.postings }
            .filter { it.account.kind.isLiquid }.map { it.signedMinor }.sumExact()

    fun period(entries: List<Entry>, period: Period): PeriodMetrics {
        val inPeriod = entries.filter { it.date in period }
        val postings = inPeriod.flatMap { it.postings }
        var inflow = 0L
        var outflow = 0L
        for (e in inPeriod) {
            // Opening balances and adjustments are not cash flow; transfers net to zero here.
            if (e.type == EntryType.OPENING || e.type == EntryType.ADJUSTMENT) continue
            val net = e.postings.filter { it.account.kind.isLiquid }.map { it.signedMinor }.sumExact()
            // A reversal cancels the original's flow instead of appearing as the opposite flow.
            val isInflow = if (e.reversesId == null) net > 0 else net < 0
            val signed = if (e.reversesId == null) Math.abs(net) else -Math.abs(net)
            if (isInflow) inflow = Math.addExact(inflow, signed) else outflow = Math.addExact(outflow, signed)
        }
        return PeriodMetrics(
            income = -postings.filter { it.account.kind == AccountKind.INCOME }.map { it.signedMinor }.sumExact(),
            personalSpending = postings.filter { it.account.kind == AccountKind.EXPENSE }.map { it.signedMinor }.sumExact(),
            inflow = inflow, outflow = outflow,
        )
    }

    fun spendingByCategory(entries: List<Entry>, period: Period): Map<String, Long> =
        entries.filter { it.date in period }.flatMap { it.postings }
            .filter { it.account.kind == AccountKind.EXPENSE }
            .groupBy { it.categoryId ?: "uncategorized" }
            .mapValues { (_, p) -> p.map { it.signedMinor }.sumExact() }
}
