package com.example.hisaabkitaab.domain.capture

import com.example.hisaabkitaab.core.money.Money
import java.text.Normalizer

enum class Direction { DEBIT, CREDIT }
enum class IgnoreReason { OTP, FAILED, PENDING, BALANCE_ONLY, MARKETING, NO_AMOUNT }
enum class ReviewReason { UNVERIFIED_FORMAT, SEVERAL_AMOUNTS, UNREADABLE_AMOUNT, OTHER_CURRENCY, UNCLEAR_DIRECTION, REFUND_OR_REVERSAL, POSSIBLE_DUPLICATE }

/** Everything kept from an alert. The message text itself is never part of a result. */
data class Observation(
    val amountMinor: Long?, val direction: Direction?, val accountHint: String?, val reference: String?,
    val merchant: String?, val feeMinor: Long?, val reasons: Set<ReviewReason>,
)
sealed interface ParseResult {
    data class Candidate(val observation: Observation) : ParseResult
    data class Ignored(val reason: IgnoreReason) : ParseResult
}

/**
 * Conservative generic parser. No bank format has been verified, so every candidate carries
 * UNVERIFIED_FORMAT and needs review. Patterns are linear and input is bounded.
 */
object AlertParser {
    const val VERSION = 2
    private const val MAX = 1000
    private val I = RegexOption.IGNORE_CASE
    private val OTP = Regex("""\b(otp|one[- ]?time|verification code|security code|passcode|password|login code|log ?in)\b""", I)
    private val FAILED = Regex("""\b(declined|failed|unsuccessful|cancell?ed|expired|insufficient|could not be|not processed)\b""", I)
    private val PENDING = Regex("""\b(pending|authori[sz]ation|on hold|will be|due on|scheduled)\b""", I)
    private val REFUND = Regex("""\b(refund(ed)?|revers(ed|al))\b""", I)
    private val MARKETING = Regex("""\b(offers?|discount|win|voucher|promo|apply now|up ?to|% off|cashback)\b""", I)
    private val DEBIT = Regex("""\b(debited|paid|sent|purchased?|withdrawn|withdrawal|spent|charged|payment of|transferred to)\b""", I)
    private val CREDIT = Regex("""\b(credited|received|deposited)\b""", I)
    private val AMOUNT = Regex("""(?<![\p{L}\d])(PKR|Rs\.?|₨|USD|EUR|GBP|AED|SAR|[$€£]) ?([\d][\d,.]{0,20})|(?<![\d.,])([\d][\d,.]{0,20}) ?(PKR|USD|EUR|GBP|AED|SAR)\b""", I)
    private val BALANCE = Regex("""\b(bal|balance|limit|available)\b""", I)
    private val FEE = Regex("""\b(fee|fees|charges|tax|fed)\b""", I)
    private val HINT = Regex("""(?:[*xX•]{2,} ?|\bending (?:in |with )?)(\d{3,4})\b""")
    private val REFERENCE = Regex("""\b(?:ref|reference|txn|trx|tid|transaction)\b[ .:#-]{0,3}(?:(?:no|id)\b[ .:#-]{0,3})?([A-Z0-9-]{4,30})""", I)
    private val MERCHANT = Regex("""\bat (\p{Lu}[\p{L}\p{N}&' -]{1,40}?)(?= on | via | from | using | with | dated | [Rr]ef|[.,;*(]| [*(]|$)""")
    private val LOCAL = setOf("PKR", "RS", "RS.", "₨")

    fun normalize(raw: String): String = Normalizer.normalize(raw.take(MAX), Normalizer.Form.NFKC)
        .map { if (it.isISOControl() || it.isWhitespace()) ' ' else it }.joinToString("").replace(Regex(" {2,}"), " ").trim()

    fun parse(raw: String): ParseResult {
        val text = normalize(raw)
        if (OTP.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.OTP)
        val refund = REFUND.containsMatchIn(text)
        if (FAILED.containsMatchIn(text) && !refund) return ParseResult.Ignored(IgnoreReason.FAILED)
        if (PENDING.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.PENDING)

        val main = LinkedHashSet<Long>()
        var fee: Long? = null
        var balance = false; var foreign = false; var unreadable = false
        var previousEnd = 0
        for (m in AMOUNT.findAll(text)) {
            val context = text.substring(maxOf(previousEnd, m.range.first - 30), m.range.first).substringAfterLast(';')
            previousEnd = m.range.last + 1
            val currency = (m.groupValues[1] + m.groupValues[4]).uppercase()
            val number = (m.groupValues[2] + m.groupValues[3]).trimEnd('.', ',')
            val cutOff = text.startsWith("…", previousEnd) || text.startsWith("*", previousEnd) || m.value.endsWith("..")
            val value = (Money.parse(number) as? Money.ParseResult.Ok)?.minor
            when {
                BALANCE.containsMatchIn(context) -> balance = true
                FEE.containsMatchIn(context) -> fee = value
                currency !in LOCAL -> foreign = true
                value == null || cutOff -> unreadable = true
                else -> main += value
            }
        }
        if (main.isEmpty() && !foreign && !unreadable) return ParseResult.Ignored(if (balance) IgnoreReason.BALANCE_ONLY else IgnoreReason.NO_AMOUNT)

        val words = text.replace(Regex("credit card|debit card", I), "card")
        val debit = DEBIT.containsMatchIn(words)
        val credit = CREDIT.containsMatchIn(words)
        val direction = when { debit && !credit -> Direction.DEBIT; credit && !debit -> Direction.CREDIT; else -> null }
        if (direction == null && !refund && MARKETING.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.MARKETING)

        val reasons = linkedSetOf(ReviewReason.UNVERIFIED_FORMAT)
        if (main.size > 1) reasons += ReviewReason.SEVERAL_AMOUNTS
        if (unreadable) reasons += ReviewReason.UNREADABLE_AMOUNT
        if (foreign) reasons += ReviewReason.OTHER_CURRENCY
        if (direction == null) reasons += ReviewReason.UNCLEAR_DIRECTION
        if (refund) reasons += ReviewReason.REFUND_OR_REVERSAL
        return ParseResult.Candidate(Observation(
            // Any doubt about the amount leaves it blank for the user rather than guessing.
            amountMinor = main.singleOrNull()?.takeIf { !foreign && !unreadable }, direction = direction,
            accountHint = HINT.findAll(text).map { it.groupValues[1] }.distinct().singleOrNull(),
            reference = REFERENCE.find(text)?.groupValues?.get(1)?.trim('-')?.uppercase()?.takeIf { r -> r.length >= 4 && r.any(Char::isDigit) },
            merchant = MERCHANT.find(text)?.groupValues?.get(1)?.trim(), feeMinor = fee, reasons = reasons,
        ))
    }
}
