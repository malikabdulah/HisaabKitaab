package com.example.hisaabkitaab

import com.example.hisaabkitaab.domain.capture.*
import com.example.hisaabkitaab.domain.capture.ReviewReason.*
import org.junit.Assert.*
import org.junit.Test

/** Spec 17.2. All messages are fictional and prove nothing about any real bank's format. */
class AlertParserTest {
    private fun ok(s: String) = (AlertParser.parse(s) as ParseResult.Candidate).observation
    private fun ignored(r: IgnoreReason, s: String) = assertEquals(s, ParseResult.Ignored(r), AlertParser.parse(s))

    @Test fun P01_debitNotBalance() = ok("Your account ****1234 was debited PKR 1,250.00. Ref TEST-001. Balance PKR 10,000.00.").run {
        assertEquals(125000L, amountMinor); assertEquals(Direction.DEBIT, direction); assertEquals("1234", accountHint); assertEquals("TEST-001", reference); assertEquals(setOf(UNVERIFIED_FORMAT), reasons) }
    @Test fun P02_credit() = ok("PKR 5,000 credited to wallet ****4321. Ref TEST-002.").run { assertEquals(500000L, amountMinor); assertEquals(Direction.CREDIT, direction) }
    @Test fun P03_P04_P05_P06_ignored() {
        ignored(IgnoreReason.OTP, "OTP 123456 for payment PKR 1000"); ignored(IgnoreReason.FAILED, "Payment of Rs 700 declined.")
        ignored(IgnoreReason.BALANCE_ONLY, "Available balance PKR 12,345.00"); ignored(IgnoreReason.PENDING, "PKR 500 payment pending authorization.")
        ignored(IgnoreReason.MARKETING, "Win up to Rs. 5,000 this week!"); ignored(IgnoreReason.NO_AMOUNT, "Your statement is ready")
    }
    @Test fun P07_principalFeeBalance() = ok("Paid Rs. 850; fee Rs. 10; balance Rs. 2,100.").run { assertEquals(85000L, amountMinor); assertEquals(1000L, feeMinor) }
    @Test fun P08_merchant() = ok("You purchased PKR 700 at Example Cafe").run { assertEquals("Example Cafe", merchant); assertEquals(70000L, amountMinor) }
    @Test fun merchantStopsAtFollowingWords() = listOf("from ****1234", "using card ****1234", "on 5 Dec", "with your card", "(Lahore)", "Ref AB-12", "****1234", "").forEach {
        assertEquals(it, "Example Cafe", ok("You purchased PKR 700 at Example Cafe $it").merchant) }
    @Test fun P14_hostileInputIsBounded() {
        val t = System.nanoTime()
        listOf("PKR " + "1,".repeat(100_000), "*".repeat(100_000) + "PKR 5", "at " + "A ".repeat(50_000), "\u0000\u202E http://x.test PKR 1,2,3 paid", "Rs".repeat(50_000)).forEach {
            (AlertParser.parse(it) as? ParseResult.Candidate)?.let { c -> assertNull(it.take(20), c.observation.amountMinor) } }
        assertTrue((System.nanoTime() - t) / 1_000_000 < 2_000)
    }
    @Test fun P15_foreignCurrency() = ok("You spent USD 12.50 at Example Store").run { assertNull(amountMinor); assertTrue(OTHER_CURRENCY in reasons) }
    @Test fun P16_truncatedAmount() = ok("Account debited PKR 1,2…").run { assertNull(amountMinor); assertTrue(UNREADABLE_AMOUNT in reasons) }
    @Test fun P17_conflictingHints() = assertNull(ok("Sent PKR 100 from ****1111 to ****2222").accountHint)
    @Test fun P19_refundAmbiguity() = assertTrue(REFUND_OR_REVERSAL in ok("Refund of PKR 900 for failed payment credited").reasons)
    @Test fun severalAmountsAndUnclearDirection() {
        ok("Paid Rs 500 and Rs 700").run { assertNull(amountMinor); assertTrue(SEVERAL_AMOUNTS in reasons) }
        ok("Received Rs 500, paid by A").run { assertNull(direction); assertTrue(UNCLEAR_DIRECTION in reasons) }
        assertEquals(Direction.DEBIT, ok("Credit card charged Rs 500").direction)
    }
}
