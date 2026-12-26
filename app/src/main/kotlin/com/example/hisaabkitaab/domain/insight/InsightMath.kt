package com.example.hisaabkitaab.domain.insight

import com.example.hisaabkitaab.domain.recurring.Cadence
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class DaySpend(val day: LocalDate, val minor: Long)
/** [perDay] so far, and [projected] by the end if that goes on. An estimate, never a recorded total. */
data class Pace(val spent: Long, val perDay: Long, val projected: Long, val elapsed: Int, val days: Int)
data class Unusual(val id: String, val title: String, val minor: Long, val usual: Long)
data class SpendEntry(val id: String, val title: String, val categoryId: String, val day: LocalDate, val minor: Long)
data class PriceChange(val title: String, val before: Long, val now: Long)

object InsightMath {
    const val MIN_DAYS = 5

    /**
     * Null in the first [MIN_DAYS] days, when one shop trip would decide everything. A payment of more than half of everything spent, such
     * as rent, happens once, so it is counted once and only the rest is carried forward.
     */
    fun pace(spending: List<DaySpend>, start: LocalDate, endExclusive: LocalDate, today: LocalDate): Pace? {
        val days = ChronoUnit.DAYS.between(start, endExclusive).toInt(); val elapsed = ChronoUnit.DAYS.between(start, today).toInt() + 1
        val list = spending.filter { it.day in start..today }; val spent = list.sumOf { it.minor }
        if (elapsed < MIN_DAYS || elapsed > days || spent <= 0) return null
        val once = list.filter { it.minor * 2 > spent }.sumOf { it.minor }
        val perDay = (spent - once) / elapsed
        return Pace(spent, perDay, spent + perDay * (days - elapsed), elapsed, days)
    }

    /** Percent of income kept, below zero when more was spent. Null without income: a share of nothing says nothing. */
    fun savingsRate(income: Long, spending: Long): Int? = if (income <= 0) null else Math.floorDiv((income - spending) * 100, income).toInt().coerceIn(-999, 100)

    /** At least three times the middle of the category's earlier entries, and only when there are enough of them to say what is usual. */
    fun unusual(now: List<SpendEntry>, history: List<SpendEntry>, enough: Int = 5): List<Unusual> {
        val past = history.groupBy { it.categoryId }.mapValues { (_, l) -> l.map { it.minor }.sorted() }
        return now.mapNotNull { e -> past[e.categoryId]?.takeIf { it.size >= enough }?.let { l -> val usual = l[l.size / 2]; if (usual > 0 && e.minor >= usual * 3) Unusual(e.id, e.title, e.minor, usual) else null } }.sortedByDescending { it.minor - it.usual }
    }

    fun yearly(minor: Long, cadence: Cadence, every: Int): Long = when (cadence) { Cadence.WEEKLY -> minor * 52 / every; Cadence.MONTHLY -> minor * 12 / every; Cadence.YEARLY -> minor / every }
    /** The last two payments of one regular item, when they differ. */
    fun priceChange(title: String, paid: List<Long>): PriceChange? = if (paid.size < 2 || paid[paid.size - 1] == paid[paid.size - 2]) null else PriceChange(title, paid[paid.size - 2], paid.last())
}
