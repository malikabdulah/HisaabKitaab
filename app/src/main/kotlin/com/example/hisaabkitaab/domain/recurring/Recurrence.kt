package com.example.hisaabkitaab.domain.recurring

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class Cadence { WEEKLY, MONTHLY, YEARLY }

object Recurrence {
    /**
     * Due dates in [from]..[to]. Each is counted from [anchor], not from the previous date, so an item due on the
     * 31st falls on the last day of short months and returns to the 31st afterwards.
     */
    fun dueDates(anchor: LocalDate, cadence: Cadence, every: Int, from: LocalDate, to: LocalDate, limit: Int = 500): List<LocalDate> {
        require(every in 1..99)
        fun at(n: Long) = when (cadence) {
            Cadence.WEEKLY -> anchor.plusWeeks(n * every); Cadence.MONTHLY -> anchor.plusMonths(n * every); Cadence.YEARLY -> anchor.plusYears(n * every)
        }
        val unit = when (cadence) { Cadence.WEEKLY -> ChronoUnit.WEEKS; Cadence.MONTHLY -> ChronoUnit.MONTHS; Cadence.YEARLY -> ChronoUnit.YEARS }
        val first = maxOf(0L, unit.between(anchor, from) / every - 1)
        return generateSequence(first) { it + 1 }.map(::at).takeWhile { it <= to }.filter { it >= from }.take(limit).toList()
    }
}

data class PastEntry(val title: String, val income: Boolean, val categoryId: String, val accountId: String, val amountMinor: Long, val day: LocalDate)
data class Suggestion(val latest: PastEntry, val cadence: Cadence, val times: Int, val next: LocalDate)

/** Finds same-named entries at steady intervals and similar amounts. Only ever a suggestion. */
object RecurrenceDetector {
    fun detect(history: List<PastEntry>, today: LocalDate): List<Suggestion> = history.filter { it.title.isNotBlank() }
        .groupBy { it.title.trim().lowercase() to it.income }.values.mapNotNull { g ->
            val s = g.sortedBy { it.day }
            val gaps = s.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.day, b.day) }
            val cadence = when {
                s.size >= 3 && gaps.all { it in 26..35 } -> Cadence.MONTHLY
                s.size >= 4 && gaps.all { it in 6..8 } -> Cadence.WEEKLY
                else -> return@mapNotNull null
            }
            // Within about 10% of each other, compared without floating point.
            if (s.maxOf { it.amountMinor } * 10 > s.minOf { it.amountMinor } * 11) return@mapNotNull null
            val next = if (cadence == Cadence.MONTHLY) s.last().day.plusMonths(1) else s.last().day.plusWeeks(1)
            if (next < today.minusDays(10)) null else Suggestion(s.last(), cadence, s.size, next) // A lapsed pattern has probably ended.
        }.sortedBy { it.next }
}
