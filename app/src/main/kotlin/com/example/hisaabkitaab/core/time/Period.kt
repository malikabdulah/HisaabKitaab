package com.example.hisaabkitaab.core.time

import java.time.LocalDate

/** Start-inclusive, end-exclusive range of accounting dates. */
data class Period(val start: LocalDate, val endExclusive: LocalDate) {
    init { require(start < endExclusive) }
    operator fun contains(date: LocalDate) = date >= start && date < endExclusive

    companion object {
        /** The monthly finance cycle containing [date]. Start days are limited to 1–28, so no clamping. */
        fun monthly(date: LocalDate, startDay: Int = 1): Period {
            require(startDay in 1..28)
            val thisMonth = date.withDayOfMonth(startDay)
            val start = if (date < thisMonth) thisMonth.minusMonths(1) else thisMonth
            return Period(start, start.plusMonths(1))
        }
    }
}
