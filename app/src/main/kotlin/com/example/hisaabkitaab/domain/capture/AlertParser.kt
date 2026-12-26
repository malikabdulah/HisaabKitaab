package com.example.hisaabkitaab.domain.capture

import com.example.hisaabkitaab.core.money.Money
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class Direction { DEBIT, CREDIT }
enum class IgnoreReason { OTP, FAILED, PENDING, REQUEST, MARKETING, NO_AMOUNT }
enum class ReviewReason { UNVERIFIED_FORMAT, SEVERAL_AMOUNTS, UNREADABLE_AMOUNT, OTHER_CURRENCY, UNCLEAR_DIRECTION, REFUND_OR_REVERSAL, POSSIBLE_DUPLICATE, UNCLEAR_DATE }
/** What the alert seems to be about. Only a hint for the form that opens; the user still decides. */
enum class AlertKind { PAYMENT, ATM, TRANSFER, SALARY, REFUND, FEE, CARD_BILL, BROKER, BALANCE }
/** A figure the bank reported about an account. Only the first three say what is in it. */
enum class BalanceType { LEDGER, CURRENT, AVAILABLE, OUTSTANDING, AVAILABLE_CREDIT, UNKNOWN;
    /** The bank's own statement of what it holds. Available money may be less because of holds. */
    val isBooked get() = this == LEDGER || this == CURRENT || this == OUTSTANDING }

/** Everything kept from an alert. The message text itself is never part of a result. */
data class Observation(
    val amountMinor: Long?, val direction: Direction?, val accountHint: String?, val reference: String?,
    val merchant: String?, val feeMinor: Long?, val reasons: Set<ReviewReason>,
    val kind: AlertKind = AlertKind.PAYMENT, val balanceMinor: Long? = null, val balanceType: BalanceType? = null,
    /** When it happened according to the message. The time is only known when the message gives one. */
    val date: LocalDate? = null, val time: LocalTime? = null, val template: String = "generic",
)
sealed interface ParseResult {
    data class Candidate(val observation: Observation) : ParseResult
    /** Says what an account holds and nothing else. Never income. */
    data class Balance(val observation: Observation) : ParseResult
    data class Ignored(val reason: IgnoreReason) : ParseResult
}

/**
 * Reads one alert with tested templates first and careful general rules after them. No bank has been verified, so
 * every result carries UNVERIFIED_FORMAT and needs review. Patterns are linear and input is bounded.
 */
object AlertParser {
    const val VERSION = 3
    const val MAX = 4000
    private val I = RegexOption.IGNORE_CASE

    // A warning tells the reader to keep something secret. It is set aside only when it holds no digits, because
    // "123456 is your OTP, do not share it" is a code and must be thrown away whole.
    private val WARNING = Regex("""\b(?:never|do not|don'?t|please do not|kindly do not|avoid)\b[^.!?\d]{0,60}\b(?:share|disclose|reveal|tell|give|provide)\b[^.!?\d]{0,160}(?:[.!?]|$)|\b(?:bank|we|staff|officials?|representatives?)\b[^.!?\d]{0,40}\b(?:never|not)\b[^.!?\d]{0,20}\bask\b[^.!?\d]{0,120}(?:[.!?]|$)""", I)
    private val COMPLAINT = Regex("""\b(?:your )?(?:complaint|dispute|query|feedback)\b[^.!?\d]{0,40}\bwill be\b[^.!?\d]{0,80}(?:[.!?]|$)""", I)
    private val OTP = Regex("""\b(otp|one[- ]?time|verification code|security code|authenti[a-z]* code|passcode|password|login code|log ?in|activation code)\b|\b(?:t?pin|code)\b[ :]{0,3}(?:is )?\d{4,8}\b""", I)
    private val FAILED = Regex("""\b(declined|failed|unsuccessful|cancell?ed|expired|insufficient|could not be|not (?:been )?(?:processed|completed)|rejected)\b""", I)
    private val PENDING = Regex("""\b(pending|authori[sz]ation (?:request|required|hold)|awaiting|on hold|being processed|in process|(?:will|shall|to) be (?:debited|credited|charged|deducted|processed|transferred|paid|refunded|reversed|settled)|scheduled|order (?:placed|received))\b""", I)
    private val REQUEST = Regex("""\b(?:has|have) requested\b|\b(?:payment|money|fund) request\b|\brequest(?:ed|ing)? (?:a )?(?:payment|money)\b|\brequest to pay\b|\bpay (?:now|by|before)\b|\b(?:bill|invoice)\b.{0,60}\b(?:due|generated|payable)\b|\bdue (?:on|date|by)\b|\bminimum (?:amount |payment )?due\b""", I)
    private val REFUND = Regex("""\b(refund(ed)?|revers(ed|al))\b""", I)
    private val MARKETING = Regex("""\b(offers?|discount|win|voucher|promo|apply now|up ?to|% off|cashback)\b""", I)
    private val DEBIT = Regex("""\b(debited|debit|paid|sent|purchased?|withdrawn|withdrawal|spent|charged|deducted|payment of|transferred to|transferred from your|transaction of)\b""", I)
    private val CREDIT = Regex("""\b(credited|credit|received|deposited)\b""", I)
    /** The account's own side of a sentence that names both, such as "debited from your account and credited to Ali". */
    private val OWN = Regex("""\b(?:your|ur)\b[^.;\d]{0,40}?(?:a/?c|account|card|wallet)?[^.;]{0,30}?\b(debited|credited|charged)\b|\b(debited|credited|transferred|sent|received)\b[^.;]{0,12}?\b(from|to|in|into)\b (?:your|ur)\b""", I)
    private val AMOUNT = Regex("""(?<![\p{L}\d])(PKR|Rs\.?|₨|USD|EUR|GBP|AED|SAR|[$€£]) ?([\d][\d,.]{0,20})|(?<![\d.,])([\d][\d,.]{0,20}) ?(PKR|Rs\.?|USD|EUR|GBP|AED|SAR)(?![\p{L}\d])""", I)
    private val LIMIT = Regex("""\b(?:avl|avail(?:able)?)\.? ?(?:credit )?(?:limit|lmt)\b|\bavailable credit\b""", I)
    private val PLAIN_LIMIT = Regex("""\b(?:credit |total |daily |card )?(?:limit|lmt)\b""", I)
    private val OWED = Regex("""\b(?:outstanding|total due|amount due|statement balance|payable)\b""", I)
    private val AVAILABLE = Regex("""\b(?:avl|avail(?:able)?)\.?(?: (?:bal(?:ance)?|amount|funds?))?\b""", I)
    private val BOOKED = Regex("""\b(?:ledger|closing|book) (?:bal|balance)\b""", I)
    private val CURRENT = Regex("""\b(?:(?:current|new|remaining|updated|a/?c|account|wallet) )?(?:bal|balance)\b""", I)
    private val FEE = Regex("""\b(fee|fees|charges?|tax|fed|wht|gst|excise|commission)\b[^\d]{0,12}$""", I)
    private val FEE_AFTER = Regex("""^ ?(?:as |of |in )?(?:service |bank |transaction |atm )?(fee|fees|charges|tax|fed|wht)\b""", I)
    private val HINT = Regex("""(?:[*xX•]{2,} ?|\bending (?:in |with )?|\ba/?c(?: no\.?)?[ :#-]{1,3}(?:[*xX•]+ ?)?)(\d{3,4})(?!\d)""", I)
    private val REFERENCE = Regex("""\b(?:ref|reference|txn|trx|tid|stan|rrn|transaction)\b[ .:#-]{0,3}(?:(?:no|id|number)\b[ .:#-]{0,3})?([A-Z0-9-]{4,30})""", I)
    private val MERCHANT = Regex("""\b(?:at|@) (\p{Lu}[\p{L}\p{N}&'. -]{1,40}?)(?= on | via | from | using | with | dated | [Rr]ef| [Aa]t |[.](?: |$)|[,;*(]| [*(]|$)""")
    private val PARTY = Regex("""\b(?:sent|paid|transferred|transfer|received|credited)\b[^.;]{0,50}?\b(?:to|from|by) (?!your|ur|a/?c|account|wallet|card|bank)(\p{Lu}[\p{L}.' -]{1,40}?)(?= on | via | in | into | from | to | through | using | with | dated | [Rr]ef|[.](?: |$)|[,;*(]| [*(\d]|$)""")
    private val DATE = Regex("""(?<![\d/.-])(\d{4})-(\d{1,2})-(\d{1,2})(?!\d)|(?<![\d/.-])(\d{1,2})([/.-])(\d{1,2})\5(\d{4}|\d{2})(?!\d)|(?<![\d/.-])(\d{1,2})[ -]?(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[ ,'-]{0,2}(\d{4}|\d{2})?(?!\d)|\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]* (\d{1,2}),? (\d{4})\b""", I)
    private val TIME = Regex("""(?<![\d:.,])([01]?\d|2[0-3]):([0-5]\d)(?::[0-5]\d)?(?: ?([ap])\.?m\b\.?)?(?![\d:])""", I)
    private val LOCAL = setOf("PKR", "RS", "RS.", "₨")
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun normalize(raw: String): String = Normalizer.normalize(raw.take(MAX), Normalizer.Form.NFKC)
        .map { if (it.isISOControl() || it.isWhitespace()) ' ' else if (Character.getType(it) == Character.FORMAT.toInt()) ' ' else it }.joinToString("").replace(Regex(" {2,}"), " ").trim()

    fun parse(raw: String, receivedAt: Long? = null, zone: ZoneId = ZoneId.systemDefault()): ParseResult {
        val received = receivedAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
        val whole = normalize(raw)
        val text = whole.replace(WARNING, " ").replace(COMPLAINT, " ").replace(Regex(" {2,}"), " ").trim()
        if (OTP.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.OTP)
        val refund = REFUND.containsMatchIn(text)
        if (FAILED.containsMatchIn(text) && !refund) return ParseResult.Ignored(IgnoreReason.FAILED)
        if (PENDING.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.PENDING)
        if (REQUEST.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.REQUEST)
        val (date, unclearDate) = date(text, received?.toLocalDate())
        val time = time(text)

        AlertTemplates.match(raw)?.let { t ->
            val value = (Money.parse(t.amount.replace("/-", "")) as? Money.ParseResult.Ok)?.minor
            if (value != null) return ParseResult.Candidate(Observation(value, t.direction, t.hint, reference(text), t.party, t.fee?.let { (Money.parse(it) as? Money.ParseResult.Ok)?.minor },
                buildSet { add(ReviewReason.UNVERIFIED_FORMAT); if (unclearDate) add(ReviewReason.UNCLEAR_DATE); if (refund) add(ReviewReason.REFUND_OR_REVERSAL) },
                kind(text, t.direction, refund), t.balance?.let { (Money.parse(it) as? Money.ParseResult.Ok)?.minor }, t.balance?.let { t.balanceType }, date, time, t.id))
        }

        val main = LinkedHashSet<Long>()
        var fee: Long? = null
        val balances = ArrayList<Pair<BalanceType, Long?>>()
        var limit = false; var foreign = false; var unreadable = false
        var previousEnd = 0
        for (m in AMOUNT.findAll(text)) {
            val context = text.substring(maxOf(previousEnd, m.range.first - 52), m.range.first).substringAfterLast(';').let { c -> c.substring(Regex("""\. """).findAll(c).lastOrNull()?.range?.last ?: 0) }
            val after = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 30))
            previousEnd = m.range.last + 1
            val currency = (m.groupValues[1] + m.groupValues[4]).uppercase()
            val number = (m.groupValues[2] + m.groupValues[3]).trimEnd('.', ',')
            val cutOff = text.startsWith("…", previousEnd) || text.startsWith("*", previousEnd) || m.value.endsWith("..")
            val value = (Money.parse(number) as? Money.ParseResult.Ok)?.minor ?: 0L.takeIf { number.all { c -> c == '0' || c == '.' } }
            when {
                LIMIT.containsMatchIn(context) -> balances += BalanceType.AVAILABLE_CREDIT to value
                PLAIN_LIMIT.containsMatchIn(context) -> limit = true
                OWED.containsMatchIn(context) -> balances += BalanceType.OUTSTANDING to value
                BOOKED.containsMatchIn(context) -> balances += BalanceType.LEDGER to value
                AVAILABLE.containsMatchIn(context) -> balances += BalanceType.AVAILABLE to value
                CURRENT.containsMatchIn(context) -> balances += (if (Regex("""\b(current|new|remaining|updated)\b""", I).containsMatchIn(context)) BalanceType.CURRENT else BalanceType.UNKNOWN) to value
                FEE.containsMatchIn(context) || FEE_AFTER.containsMatchIn(after) -> if (value != null && value > 0) fee = (fee ?: 0) + value
                currency !in LOCAL -> foreign = true
                value == null || value == 0L || cutOff -> unreadable = true
                else -> main += value
            }
        }
        // Two different figures of the same kind mean the wrong one could be picked, so neither is offered.
        val balance = balances.filter { it.second != null }.minByOrNull { it.first.ordinal }?.takeIf { b -> balances.filter { it.first == b.first }.map { it.second }.distinct().size == 1 }
        val hint = HINT.findAll(text).map { it.groupValues[1] }.distinct().singleOrNull()
        val base = buildSet { add(ReviewReason.UNVERIFIED_FORMAT); if (unclearDate) add(ReviewReason.UNCLEAR_DATE) }
        if (main.isEmpty() && !foreign && !unreadable) {
            // A fee on its own is a payment to the bank.
            val only = fee
            if (only != null && DEBIT.containsMatchIn(text)) return ParseResult.Candidate(Observation(only, Direction.DEBIT, hint, reference(text), null, null, base, AlertKind.FEE, balance?.second, balance?.first, date, time))
            if (balance != null) return ParseResult.Balance(Observation(null, null, hint, null, null, null, base, AlertKind.BALANCE, balance.second, balance.first, date, time))
            return ParseResult.Ignored(IgnoreReason.NO_AMOUNT)
        }

        val words = text.replace(Regex("(credit|debit) (card|alert|advice)", I), "$2")
        val own = OWN.findAll(words).map { m ->
            val verb = (m.groupValues[1] + m.groupValues[2]).lowercase(); val way = m.groupValues[3].lowercase()
            when { verb == "debited" || verb == "charged" -> Direction.DEBIT; verb == "credited" || verb == "received" -> Direction.CREDIT; way == "from" -> Direction.DEBIT; else -> Direction.CREDIT }
        }.toSet()
        val debit = DEBIT.containsMatchIn(words); val credit = CREDIT.containsMatchIn(words)
        val direction = own.singleOrNull() ?: when { own.size > 1 -> null; debit && !credit -> Direction.DEBIT; credit && !debit -> Direction.CREDIT; else -> null }
        if (direction == null && !refund && MARKETING.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.MARKETING)

        val reasons = LinkedHashSet(base)
        if (main.size > 1) reasons += ReviewReason.SEVERAL_AMOUNTS
        if (unreadable) reasons += ReviewReason.UNREADABLE_AMOUNT
        if (foreign) reasons += ReviewReason.OTHER_CURRENCY
        if (direction == null) reasons += ReviewReason.UNCLEAR_DIRECTION
        if (refund) reasons += ReviewReason.REFUND_OR_REVERSAL
        return ParseResult.Candidate(Observation(
            // Any doubt about the amount leaves it blank for the user rather than guessing.
            amountMinor = main.singleOrNull()?.takeIf { !foreign && !unreadable }, direction = direction, accountHint = hint, reference = reference(text),
            merchant = (MERCHANT.find(text) ?: PARTY.find(text))?.groupValues?.get(1)?.trim(' ', '.', '-'), feeMinor = fee, reasons = reasons, kind = kind(text, direction, refund),
            balanceMinor = balance?.second, balanceType = balance?.first, date = date, time = time,
        ))
    }

    private fun reference(text: String) = REFERENCE.findAll(text).map { it.groupValues[1].trim('-').uppercase() }.firstOrNull { r -> r.length >= 4 && r.any(Char::isDigit) }

    private fun kind(text: String, direction: Direction?, refund: Boolean) = when {
        refund -> AlertKind.REFUND
        Regex("""\b(atm|cash withdrawal|cash withdrawn)\b""", I).containsMatchIn(text) && direction != Direction.CREDIT -> AlertKind.ATM
        Regex("""\b(salary|payroll)\b""", I).containsMatchIn(text) && direction == Direction.CREDIT -> AlertKind.SALARY
        Regex("""\b(brokerage|broker|securities|cdc|trading account|ncc?pl)\b""", I).containsMatchIn(text) -> AlertKind.BROKER
        Regex("""\bcredit card (?:bill |payment)|\bpayment (?:received )?(?:for|towards|on) (?:your )?credit card\b""", I).containsMatchIn(text) -> AlertKind.CARD_BILL
        Regex("""\b(raast|ibft|transfer(?:red)?|sent)\b""", I).containsMatchIn(text) -> AlertKind.TRANSFER
        else -> AlertKind.PAYMENT
    }

    /** The date in the message, and whether it could be read in two ways. A two-way date is settled only by the day it arrived. */
    private fun date(text: String, received: LocalDate?): Pair<LocalDate?, Boolean> {
        val m = DATE.find(text) ?: return null to false
        val g = m.groupValues
        fun year(s: String) = s.toInt().let { if (it < 100) 2000 + it else it }
        fun of(y: Int, mo: Int, d: Int) = runCatching { LocalDate.of(y, mo, d) }.getOrNull()
        // Something far from when it arrived is an expiry or a due date, not when the money moved.
        fun near(d: LocalDate) = received == null || !d.isAfter(received.plusDays(1)) && d.isAfter(received.minusDays(60))
        if (g[1].isNotEmpty()) return of(g[1].toInt(), g[2].toInt(), g[3].toInt())?.takeIf(::near) to false
        if (g[4].isNotEmpty()) {
            val a = g[4].toInt(); val b = g[6].toInt(); val y = year(g[7])
            val both = listOfNotNull(of(y, b, a), of(y, a, b)).distinct().filter(::near)
            return if (both.size == 1) both[0] to false else if (both.isEmpty()) null to false else null to true
        }
        val month = MONTHS.indexOf((g[9] + g[11]).lowercase()) + 1
        val day = (g[8] + g[12]).toInt()
        val y = (g[10] + g[13]).takeIf { it.isNotEmpty() }?.let(::year) ?: received?.year?.let { ry -> if (of(ry, month, day)?.isAfter(received.plusDays(1)) == true) ry - 1 else ry } ?: return null to false
        return of(y, month, day)?.takeIf(::near) to false
    }

    private fun time(text: String): LocalTime? {
        val m = TIME.findAll(text).toList().singleOrNull() ?: return null
        val h = m.groupValues[1].toInt(); val half = m.groupValues[3].lowercase()
        if (half.isNotEmpty() && h !in 1..12) return null
        return LocalTime.of(when (half) { "p" -> h % 12 + 12; "a" -> h % 12; else -> h }, m.groupValues[2].toInt())
    }
}
