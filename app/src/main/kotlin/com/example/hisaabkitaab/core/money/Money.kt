package com.example.hisaabkitaab.core.money

import java.math.BigDecimal

/** Exact money helpers. Amounts are signed 64-bit minor units; floating point is never used. */
object Money {
    /** Largest amount accepted for one entry: 10 billion major units at scale 2. */
    const val MAX_MINOR = 1_000_000_000_000L
    private val PLAIN = Regex("""\d{1,40}(\.\d{0,40})?|\.\d{1,40}""") // ".5" and "5." are natural on a keypad. Bounded; longer input is reported as too large, not as malformed.
    private val GROUPED = Regex("""\d{1,3}(,\d{2,3})*,\d{3}(\.\d{1,6})?""") // 1,234,567 and 12,34,567

    sealed interface ParseResult {
        data class Ok(val minor: Long) : ParseResult
        data class Invalid(val reason: Reason) : ParseResult
    }
    enum class Reason { EMPTY, MALFORMED, NEGATIVE, TOO_PRECISE, NOT_POSITIVE, TOO_LARGE }

    private fun isNumber(text: String) = PLAIN.matches(text) || GROUPED.matches(text)

    /** Parses a positive user amount. Excess precision is rejected, never rounded. */
    fun parse(input: String, scale: Int = 2): ParseResult {
        val text = input.trim()
        if (text.isEmpty()) return ParseResult.Invalid(Reason.EMPTY)
        if (text[0] == '-' || text[0] == '−') return ParseResult.Invalid(if (isNumber(text.drop(1).trim())) Reason.NEGATIVE else Reason.MALFORMED)
        if (!isNumber(text)) return ParseResult.Invalid(Reason.MALFORMED)
        val shifted = BigDecimal(text.replace(",", "")).movePointRight(scale).stripTrailingZeros()
        if (shifted.scale() > 0) return ParseResult.Invalid(Reason.TOO_PRECISE)
        if (shifted.signum() <= 0) return ParseResult.Invalid(Reason.NOT_POSITIVE)
        if (shifted > BigDecimal.valueOf(MAX_MINOR)) return ParseResult.Invalid(Reason.TOO_LARGE)
        return ParseResult.Ok(shifted.longValueExact())
    }

    /** Parses a balance, which may be zero or negative ("-250"). */
    fun parseSigned(input: String, scale: Int = 2): ParseResult {
        val text = input.trim()
        val negative = text.startsWith("-") || text.startsWith("−")
        val digits = if (negative) text.drop(1).trim() else text
        if (PLAIN.matches(digits) && digits.all { it == '0' || it == '.' }) return ParseResult.Ok(0)
        if (digits.startsWith("-") || digits.startsWith("−")) return ParseResult.Invalid(Reason.MALFORMED)
        return when (val r = parse(digits, scale)) { is ParseResult.Ok -> ParseResult.Ok(if (negative) -r.minor else r.minor); else -> r }
    }

    /** Editable text for an amount: no grouping, no trailing zeros. */
    fun toInput(minor: Long): String = BigDecimal.valueOf(minor, 2).stripTrailingZeros().toPlainString()

    /** Equal split; the remainder goes one minor unit at a time to the earliest participants. */
    fun splitEqually(totalMinor: Long, parts: Int): List<Long> {
        require(totalMinor > 0 && parts > 0)
        val base = totalMinor / parts
        val extra = (totalMinor % parts).toInt()
        return List(parts) { if (it < extra) base + 1 else base }
    }

    /** Percentage split in basis points (sum 10,000), largest remainder first, then stable order. */
    fun splitByBasisPoints(totalMinor: Long, basisPoints: List<Int>): List<Long> {
        require(totalMinor in 1..MAX_MINOR && basisPoints.all { it >= 0 } && basisPoints.sumOf { it.toLong() } == 10_000L)
        val products = basisPoints.map { Math.multiplyExact(totalMinor, it.toLong()) }
        val shares = products.map { it / 10_000 }.toMutableList()
        val left = (totalMinor - shares.sum()).toInt()
        products.indices.sortedWith(compareByDescending<Int> { products[it] % 10_000 }.thenBy { it })
            .take(left).forEach { shares[it] = shares[it] + 1 }
        return shares
    }
}

fun Iterable<Long>.sumExact(): Long = fold(0L) { a, b -> Math.addExact(a, b) }
