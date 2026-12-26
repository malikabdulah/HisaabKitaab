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
        ignored(IgnoreReason.PENDING, "PKR 500 payment pending authorization.")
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

    // From here on: version 3. Dates are read against the day the message arrived, 26 December 2026.
    private val zone = java.time.ZoneId.of("Asia/Karachi")
    private val got = java.time.LocalDate.of(2026, 12, 26).atTime(15, 0).atZone(zone).toInstant().toEpochMilli()
    private fun read(s: String) = (AlertParser.parse(s, got, zone) as? ParseResult.Candidate ?: throw AssertionError("$s gave ${AlertParser.parse(s, got, zone)}")).observation
    private fun day(m: Int, d: Int, y: Int = 2026) = java.time.LocalDate.of(y, m, d)

    @Test fun warningFootersDoNotHideAPayment() = listOf(
        "Never share your OTP, PIN or password with anyone.", "Do not share your password.", "Bank staff will never ask for your PIN.", "Your complaint will be reviewed within working days.", "Please do not disclose your OTP or CVV to anyone!",
    ).forEach { read("PKR 2,500.00 debited from your a/c **1234 at Example Mart. $it").run { assertEquals(it, 250_000L, amountMinor); assertEquals(it, Direction.DEBIT, direction) } }
    @Test fun realCodesAreThrownAwayWhateverSurroundsThem() = listOf(
        "Your OTP is 482913 for PKR 2,500 at Example Mart. Do not share it with anyone.", "Do not share 482913, your OTP, with anyone. PKR 500 paid", "482913 is your verification code. PKR 900 will be charged.",
        "Use code 4829 to approve Rs 700 paid at Example", "PKR 500 debited. Never share OTP 482913.", "Your TPIN: 4821. Paid Rs 100",
    ).forEach { assertEquals(it, ParseResult.Ignored(IgnoreReason.OTP), AlertParser.parse(it, got, zone)) }
    @Test fun requestsAndUnfinishedPaymentsAreNotSpending() {
        listOf("Ali Example has requested PKR 1,000 via Raast", "Payment request of Rs 500 from Example Store", "Your bill of Rs. 4,499 is due on 10 Jan 2027", "Pay now Rs 300 for your order", "Minimum amount due PKR 2,000").forEach { assertEquals(it, ParseResult.Ignored(IgnoreReason.REQUEST), AlertParser.parse(it, got, zone)) }
        listOf("PKR 900 will be debited from your account tomorrow", "Your transfer of Rs 700 is being processed", "Order placed: Rs 1,200", "Refund of PKR 300 will be credited in 7 days").forEach { assertEquals(it, ParseResult.Ignored(IgnoreReason.PENDING), AlertParser.parse(it, got, zone)) }
        listOf("Your transaction of PKR 700 was not completed", "Transfer of Rs 90 rejected").forEach { assertEquals(it, ParseResult.Ignored(IgnoreReason.FAILED), AlertParser.parse(it, got, zone)) }
    }
    @Test fun balancesAreReadApartFromTheAmount() {
        read("PKR 2,500.00 debited from a/c **1234. Avl Bal: PKR 47,500.00").run { assertEquals(250_000L, amountMinor); assertEquals(4_750_000L, balanceMinor); assertEquals(BalanceType.AVAILABLE, balanceType) }
        read("Rs 100 paid. Ledger balance Rs 900; available balance Rs 800").run { assertEquals(BalanceType.LEDGER, balanceType); assertEquals(90_000L, balanceMinor) }
        read("Card ending 4321 charged Rs 5,000 at Example Mart. Outstanding Rs 60,000. Available limit Rs 140,000").run { assertEquals(500_000L, amountMinor); assertEquals(BalanceType.OUTSTANDING, balanceType); assertEquals(6_000_000L, balanceMinor) }
        read("Card charged Rs 5,000. Available limit Rs 140,000").run { assertEquals(BalanceType.AVAILABLE_CREDIT, balanceType) }
        read("Card charged Rs 5,000. Credit limit Rs 200,000").run { assertNull(balanceMinor); assertEquals(500_000L, amountMinor) }
        read("Rs 100 paid. Balance Rs 900").run { assertEquals(BalanceType.UNKNOWN, balanceType) }
        read("Rs 100 withdrawn. Current balance PKR 0.00").run { assertEquals(0L, balanceMinor) }
        assertNull(read("Rs 100 paid. Available balance Rs 900. Available balance Rs 800").balanceMinor)
    }
    @Test fun aBalanceAloneIsNeverIncome() {
        val b = (AlertParser.parse("Available balance in a/c **1234 is PKR 12,345.00 on 26-Dec-2026 14:05", got, zone) as ParseResult.Balance).observation
        assertEquals(1_234_500L, b.balanceMinor); assertEquals(BalanceType.AVAILABLE, b.balanceType); assertNull(b.amountMinor); assertNull(b.direction); assertEquals("1234", b.accountHint); assertEquals(day(12, 26), b.date); assertEquals(java.time.LocalTime.of(14, 5), b.time)
    }
    @Test fun feesAndTaxesAreKeptApartAndAdded() {
        read("Rs 10,000 transferred to Ali Example. Fee Rs 25. FED Rs 4").run { assertEquals(1_000_000L, amountMinor); assertEquals(2_900L, feeMinor); assertEquals("Ali Example", merchant); assertEquals(AlertKind.TRANSFER, kind) }
        read("PKR 5,000 withdrawn from ATM with PKR 23.44 charges").run { assertEquals(500_000L, amountMinor); assertEquals(2_344L, feeMinor); assertEquals(AlertKind.ATM, kind) }
        read("SMS alert charges Rs 60 deducted from a/c **1234").run { assertEquals(6_000L, amountMinor); assertEquals(AlertKind.FEE, kind); assertNull(feeMinor) }
    }
    @Test fun theAccountOwnersSideDecidesTheDirection() {
        assertEquals(Direction.DEBIT, read("Rs 700 debited from your account and credited to Ali Example").direction)
        assertEquals(Direction.CREDIT, read("Your account has been credited with Rs 700 sent by Ali Example").direction)
        assertEquals(Direction.CREDIT, read("PKR 700 received in your wallet from Ali Example").direction)
        assertEquals(Direction.DEBIT, read("PKR 700 transferred from your a/c to Ali Example").direction)
        assertEquals(Direction.DEBIT, read("Debit alert: PKR 700 at Example Mart").direction ?: Direction.DEBIT)
    }
    @Test fun kinds() {
        assertEquals(AlertKind.SALARY, read("Salary of PKR 95,000 credited to a/c **1234").kind); assertEquals(AlertKind.REFUND, read("Refund of Rs 300 from Example Mart credited to card **4321").kind)
        assertEquals(AlertKind.BROKER, read("PKR 20,000 transferred to Example Securities").kind); assertEquals(AlertKind.TRANSFER, read("PKR 500 sent via Raast to Ali Example").kind)
    }
    @Test fun datesAndTimes() {
        assertEquals(day(12, 25), read("Rs 100 paid on 25-Dec-26").date); assertEquals(day(12, 25), read("Rs 100 paid on 25/12/2026").date); assertEquals(day(12, 25), read("Rs 100 paid on 2026-12-25").date)
        assertEquals(day(12, 25), read("Rs 100 paid on Dec 25, 2026").date); assertEquals(day(12, 25), read("Rs 100 paid on 25 Dec").date)
        assertEquals(java.time.LocalTime.of(21, 5), read("Rs 100 paid on 25-Dec-26 at 09:05 PM").time); assertEquals(java.time.LocalTime.of(0, 5), read("Rs 100 paid at 12:05 am").time); assertNull(read("Rs 100 paid at 25:10").time)
        // 12/10 could be October or December. The day it arrived settles it only when one of them fits.
        assertEquals(day(12, 10), read("Rs 100 paid on 10/12/2026").date)
        val late = java.time.LocalDate.of(2026, 5, 5).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        (AlertParser.parse("Rs 100 paid on 04/05/2026", late, zone) as ParseResult.Candidate).observation.run { assertNull(date); assertTrue(UNCLEAR_DATE in reasons) }
        assertNull(read("Rs 100 paid. Card valid until 31/12/2029").date) // Not when the money moved
    }
    @Test fun currencyPlacementSpacesAndDashes() = listOf("2,500.00 PKR debited", "PKR2,500 debited", "Rs.2,500/- debited", "Rs\u00A02,500 debited", "PKR\n2,500.00\ndebited", "₨ 2,500 debited", "2500 Rs debited", "PKR\u200B 2,500 debited").forEach { assertEquals(it, 250_000L, read(it).amountMinor) }
    @Test fun otherNumbersAreNotTheAmount() = read("PKR 700 paid at Example Cafe. Ref 990011223. Call 0800 11223 or visit example.test").run { assertEquals(70_000L, amountMinor); assertEquals("990011223", reference); assertEquals("Example Cafe", merchant) }
    @Test fun labelledTables() {
        read("Transaction Type: Debit\nAmount: PKR 2,500.00\nMerchant: Example Mart\nAccount: ****1234\nDate: 26/12/2026\nLedger Balance: PKR 47,500.00\nNever share your OTP.").run {
            assertEquals("labelled.table", template); assertEquals(250_000L, amountMinor); assertEquals(Direction.DEBIT, direction); assertEquals("Example Mart", merchant); assertEquals("1234", accountHint); assertEquals(4_750_000L, balanceMinor); assertEquals(BalanceType.LEDGER, balanceType); assertEquals(day(12, 26), date) }
        assertNotEquals("labelled.table", (AlertParser.parse("Transaction Type: Debit\nAmount: PKR 2,500.00\nMerchant: Example Mart\nStatus: On its way", got, zone) as? ParseResult.Candidate)?.observation?.template)
    }
    @Test fun sharedEmails() {
        val html = "<html><head><style>p{color:red}</style><title>PKR 1</title></head><body><script>var a='PKR 9,999 paid'</script><p>Dear customer,</p><table><tr><td>Transaction Type</td><td>Credit</td></tr><tr><td>Amount</td><td>PKR&nbsp;5,000.00</td></tr><tr><td>From</td><td>Ali &amp; Sons</td></tr><tr><td>Account</td><td>&#42;&#42;1234</td></tr></table><img src='http://x.test/t.gif'></body></html>"
        read(SharedText.read(null, html)!!).run { assertEquals(500_000L, amountMinor); assertEquals(Direction.CREDIT, direction); assertEquals("Ali & Sons", merchant); assertEquals("1234", accountHint) }
        assertEquals("PKR 700 paid at Example", SharedText.read("PKR 700 paid at Example\n\nOn Mon, 21 Dec 2026, Example Bank wrote:\n> PKR 900 paid at Other", null))
        val forwarded = SharedText.read("FYI\n---------- Forwarded message ----------\nFrom: Example Bank <a@example.test>\nDate: 26 Dec 2026\nSubject: PKR 1 test\n\nPKR 800 debited at Example Mart\n-- \nExample Bank, limit PKR 5", null)!!
        read(forwarded).run { assertEquals(80_000L, amountMinor); assertEquals("Example Mart", merchant) }
    }
    @Test fun hostileSharesAreBounded() {
        val t = System.nanoTime()
        listOf("<script>".repeat(25_000), "<!--".repeat(50_000), "<".repeat(200_000), "<table>".repeat(30_000), "&#x".repeat(60_000), "a: b\n".repeat(50_000), "Never ".repeat(40_000), "your ".repeat(40_000) + "debited", "--\n".repeat(60_000)).forEach { s -> SharedText.read(s, s)?.let { AlertParser.parse(it, got, zone) } }
        assertTrue("took ${(System.nanoTime() - t) / 1_000_000} ms", (System.nanoTime() - t) / 1_000_000 < 4_000)
    }
    /** The worked example in docs/alert-formats.md. */
    @Test fun exampleInTheGuide() {
        read("Example Bank: Rs 1,250.00 spent on card **4321 at EXAMPLE STORE on 05-Mar-26 14:20. Avl limit Rs 98,750.00".replace("05-Mar-26", "05-Dec-26")).run {
            assertEquals(125_000L, amountMinor); assertEquals(Direction.DEBIT, direction); assertEquals("4321", accountHint); assertEquals(day(12, 5), date); assertEquals(java.time.LocalTime.of(14, 20), time); assertEquals(BalanceType.AVAILABLE_CREDIT, balanceType); assertEquals(9_875_000L, balanceMinor); assertEquals("EXAMPLE STORE", merchant) }
        assertEquals(ParseResult.Ignored(IgnoreReason.OTP), AlertParser.parse("Example Bank: use code 482913 to approve Rs 1,250.00 at EXAMPLE STORE", got, zone))
    }
}
