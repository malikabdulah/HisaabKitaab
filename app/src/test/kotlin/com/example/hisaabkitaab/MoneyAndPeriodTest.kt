package com.example.hisaabkitaab

import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.core.money.Money.ParseResult.*
import com.example.hisaabkitaab.core.money.Money.Reason
import com.example.hisaabkitaab.core.time.Period
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class MoneyAndPeriodTest {
    @Test fun parsesExactly() {
        assertEquals(Ok(123456), Money.parse("1,234.56"))
        assertEquals(Ok(123456700), Money.parse("12,34,567"))
        assertEquals(Ok(10), Money.parse("0.1"))
        assertEquals(Ok(150), Money.parse("1.5000"))
        assertEquals(Ok(50), Money.parse(".5")); assertEquals(Ok(500), Money.parse("5."))
        assertEquals(Ok(1), Money.parse("0.01"))
        assertEquals(Ok(Money.MAX_MINOR), Money.parse("10000000000"))
    }
    @Test fun L24_rejectsBadAmounts() {
        mapOf("" to Reason.EMPTY, "0" to Reason.NOT_POSITIVE, "-5" to Reason.NEGATIVE, "−1,000" to Reason.NEGATIVE, "- 5" to Reason.NEGATIVE, "-" to Reason.MALFORMED, "--5" to Reason.MALFORMED, "-abc" to Reason.MALFORMED, "0.00" to Reason.NOT_POSITIVE, "+5" to Reason.MALFORMED, "5-" to Reason.MALFORMED, "." to Reason.MALFORMED, "1.2.3" to Reason.MALFORMED, "1 000" to Reason.MALFORMED, "1.005" to Reason.TOO_PRECISE,
            "1e5" to Reason.MALFORMED, "1,2" to Reason.MALFORMED, "10000000000.01" to Reason.TOO_LARGE,
            "99999999999999999999" to Reason.TOO_LARGE, "999999999999999999999999" to Reason.TOO_LARGE).forEach { (s, r) -> assertEquals(s, Invalid(r), Money.parse(s)) }
    }
    @Test fun signedBalances() {
        mapOf("0" to 0L, "0.00" to 0L, "-250" to -25000L, "−1,000.5" to -100050L, "12" to 1200L).forEach { (t, v) -> assertEquals(t, Ok(v), Money.parseSigned(t)) }
        listOf("", "-", "--5", "−-5", "1.005").forEach { assertTrue(it, Money.parseSigned(it) is Invalid) }
        assertEquals("1250.5", Money.toInput(125050)); assertEquals("100", Money.toInput(10000))
    }
    @Test fun L21_splitIsDeterministicAndExact() {
        assertEquals(listOf(3334L, 3333L, 3333L), Money.splitEqually(10000, 3))
        assertEquals(listOf(34L, 33L, 33L), Money.splitByBasisPoints(100, listOf(3334, 3333, 3333)))
        assertEquals(listOf(1L, 0L), Money.splitByBasisPoints(1, listOf(5000, 5000)))
    }
    @Test fun L26_periodBoundaries() {
        fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
        assertEquals(Period(d(2024, 2, 1), d(2024, 3, 1)), Period.monthly(d(2024, 2, 29)))
        assertEquals(Period(d(2025, 12, 25), d(2026, 1, 25)), Period.monthly(d(2026, 1, 24), 25))
        assertEquals(Period(d(2026, 1, 25), d(2026, 2, 25)), Period.monthly(d(2026, 1, 25), 25))
        val p = Period.monthly(d(2026, 1, 10))
        assertTrue(d(2026, 1, 1) in p); assertTrue(d(2026, 1, 31) in p); assertFalse(d(2026, 2, 1) in p)
    }
    @Test fun onlyUsefulMonthsAreOffered() {
        fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)
        val today = d(2026, 12, 25)
        fun starts(vararg days: LocalDate, from: Int = 1) = Period.withRecords(days.toList(), today, from).map { it.start }
        assertEquals(listOf(d(2026, 12, 1)), starts())
        // Gaps are skipped, next month only if used, anything later never.
        assertEquals(listOf(d(2025, 3, 1), d(2026, 12, 1), d(2027, 1, 1)), starts(d(2025, 3, 9), d(2025, 3, 30), d(2027, 1, 20), d(2027, 2, 1), d(2099, 1, 1)))
        assertEquals(listOf(d(2026, 11, 25), d(2026, 12, 25)), starts(d(2026, 12, 24), from = 25))
    }
}
