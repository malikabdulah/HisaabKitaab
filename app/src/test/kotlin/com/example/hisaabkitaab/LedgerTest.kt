package com.example.hisaabkitaab

import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.domain.ledger.EntryCommand.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** Spec section 17.1. Expected values are hand-computed; amounts are in PKR via [rs]. */
class LedgerTest {
    private val day = LocalDate.of(2026, 3, 10)
    private val march = Period.monthly(day)
    private val bank = LedgerAccount("bank", AccountKind.BANK)
    private val wallet = LedgerAccount("wallet", AccountKind.DIGITAL_WALLET)
    private val cash = LedgerAccount("cash", AccountKind.CASH)
    private val card = LedgerAccount("card", AccountKind.CREDIT_CARD)
    private val friends = (1..3).map { LedgerAccount("friend$it", AccountKind.RECEIVABLE) }
    private val lender = LedgerAccount("lender", AccountKind.PAYABLE)
    private val family = LedgerAccount("family", AccountKind.CUSTODIAL)
    private val book = mutableListOf<Entry>()
    private fun rs(v: Long) = v * 100

    private fun post(c: EntryCommand, on: LocalDate = day): Entry =
        (PostingFactory.create("e${book.size}", on, c) as PostingResult.Ok).entry.also {
            assertEquals(0L, it.postings.sumOf { p -> p.signedMinor }); book += it
        }
    private fun rejected(e: LedgerError, c: EntryCommand) =
        assertEquals(PostingResult.Rejected(e), PostingFactory.create("x", day, c))
    private fun bal(a: LedgerAccount, v: Long) = assertEquals(rs(v), Reports.balance(book, a.id))
    private fun liquid(v: Long) = assertEquals(rs(v), Reports.liquidBalance(book))
    private fun metrics(income: Long, spend: Long, inflow: Long, outflow: Long, p: Period = march) =
        assertEquals(PeriodMetrics(rs(income), rs(spend), rs(inflow), rs(outflow)), Reports.period(book, p))
    private fun open(v: Long = 20000) = post(Opening(bank, rs(v)))

    @Test fun L01_opening() { open(); liquid(20000); metrics(0, 0, 0, 0) }
    @Test fun L02_expense() { open(); post(Expense(bank, rs(1200), "food")); bal(bank, 18800); metrics(0, 1200, 0, 1200) }
    @Test fun L03_income() { open(); post(Income(bank, rs(25000), "salary")); liquid(45000); metrics(25000, 0, 25000, 0) }
    @Test fun L04_transfer() {
        open(); post(Transfer(bank, wallet, rs(5000))); bal(bank, 15000); bal(wallet, 5000); liquid(20000); metrics(0, 0, 0, 0)
    }
    @Test fun L05_transferFee() {
        open(); post(Transfer(bank, wallet, rs(5000), rs(25), "fees")); bal(bank, 14975); bal(wallet, 5000); metrics(0, 25, 0, 25)
    }
    @Test fun L06_atmThenCash() {
        open(); post(Transfer(bank, cash, rs(5000))); liquid(20000); metrics(0, 0, 0, 0)
        post(Expense(cash, rs(800), "food")); bal(cash, 4200); metrics(0, 800, 0, 800)
    }
    @Test fun L07_L08_cardPurchaseAndRepayment() {
        open(); post(Expense(card, rs(3000), "shopping")); bal(card, -3000); liquid(20000); metrics(0, 3000, 0, 0)
        assertEquals(EntryType.CARD_PAYMENT, post(Transfer(bank, card, rs(3000))).type)
        bal(card, 0); bal(bank, 17000); metrics(0, 3000, 0, 3000)
    }
    @Test fun L09_cardOverpaymentAndRefund() {
        open(); post(Expense(card, rs(3000), "shopping")); post(Refund(card, rs(1500), "shopping", rs(3000)))
        bal(card, -1500); metrics(0, 1500, 0, 0)
        post(Transfer(bank, card, rs(2000))); bal(card, 500); metrics(0, 1500, 0, 2000)
    }
    @Test fun L10_refundInItsOwnPeriod() {
        open(); post(Expense(bank, rs(1200), "food"))
        post(Refund(bank, rs(500), "food", rs(1200)), LocalDate.of(2026, 4, 2))
        metrics(0, 1200, 0, 1200)
        val april = Period.monthly(LocalDate.of(2026, 4, 1))
        metrics(0, -500, 500, 0, april)
        assertEquals(mapOf("food" to rs(-500)), Reports.spendingByCategory(book, april))
    }
    @Test fun L11_overRefundRejected() = rejected(LedgerError.EXCEEDS_OUTSTANDING, Refund(bank, rs(701), "food", rs(700)))
    @Test fun L12_L13_sharedBillAndPartialRepayment() {
        open(); post(SharedExpense(bank, rs(6000), rs(1500), "food", friends.map { it to rs(1500) }))
        bal(bank, 14000); assertEquals(rs(4500), friends.sumOf { Reports.balance(book, it.id) }); metrics(0, 1500, 0, 6000)
        post(RepaidToUser(bank, friends[0], rs(1000), rs(1500))); bal(friends[0], 500); bal(bank, 15000); metrics(0, 1500, 1000, 6000)
    }
    @Test fun L14_overSettlementRejected() =
        rejected(LedgerError.EXCEEDS_OUTSTANDING, RepaidToUser(bank, friends[0], rs(501), rs(500)))
    @Test fun sharedSplitMustSum() =
        rejected(LedgerError.SPLIT_MISMATCH, SharedExpense(bank, rs(100), rs(40), "food", listOf(friends[0] to rs(59))))
    @Test fun L15_borrowAndRepay() {
        post(Borrow(bank, lender, rs(4000))); bal(lender, -4000)
        post(RepayBorrowed(bank, lender, rs(4000), rs(4000))); bal(lender, 0); metrics(0, 0, 4000, 4000)
    }
    @Test fun paidForUserIsSpendingWithoutCash() {
        open(); post(PaidForUser(lender, rs(700), "food")); bal(lender, -700); liquid(20000); metrics(0, 700, 0, 0)
        post(RepayBorrowed(bank, lender, rs(700), rs(700))); bal(lender, 0); metrics(0, 700, 0, 700)
    }
    @Test fun splits() {
        val s = SplitCalculator
        assertEquals(Split(150000, List(3) { 150000L }), s.split(600000, 3, SplitMode.EQUAL))
        assertEquals(Split(3334, listOf(3333, 3333)), s.split(10000, 2, SplitMode.EQUAL)); assertEquals(Split(0, listOf(5000, 5000)), s.split(10000, 2, SplitMode.EQUAL, includeMe = false))
        assertEquals(Split(5000, listOf(2500, 2500)), s.split(10000, 2, SplitMode.AMOUNTS, values = listOf("25", "25")))
        assertEquals(Split(34, listOf(33, 33)), s.split(100, 2, SplitMode.PERCENT, values = listOf("33.33", "33.33")))
        assertNull(s.split(10000, 2, SplitMode.AMOUNTS, values = listOf("60", "50"))); assertNull(s.split(10000, 1, SplitMode.PERCENT, values = listOf("100.01")))
        assertNull(s.split(10000, 1, SplitMode.AMOUNTS, values = listOf(""))); assertNull(s.split(1, 2, SplitMode.EQUAL)); assertNull(s.split(0, 1, SplitMode.EQUAL))
    }
    @Test fun L16_L19_custodialMoneyIsNotIncome() {
        post(Income(bank, rs(20000), "allowance")); post(Income(bank, rs(8000), "gift")); post(CustodialReceipt(bank, family, rs(5000)))
        liquid(33000); bal(family, -5000); metrics(28000, 0, 33000, 0)
        post(CustodialSpend(bank, family, rs(3000), rs(5000))); bal(family, -2000); liquid(30000); metrics(28000, 0, 33000, 3000)
    }
    @Test fun L23_reversalCancelsEverything() {
        open(); val e = post(Expense(bank, rs(1200), "food")); book += e.reversal("r1")
        liquid(20000); metrics(0, 0, 0, 0)
        val i = post(Income(bank, rs(900), "salary")); book += i.reversal("r2"); liquid(20000); metrics(0, 0, 0, 0)
        assertThrows(IllegalStateException::class.java) { e.reversal("r3").reversal("r4") }
    }
    @Test fun L24_invalidAmounts() {
        listOf(0L, -1L, Long.MAX_VALUE, Long.MIN_VALUE).forEach {
            rejected(LedgerError.INVALID_AMOUNT, Expense(bank, it, "food"))
            rejected(LedgerError.INVALID_AMOUNT, Transfer(bank, cash, it))
        }
        rejected(LedgerError.INVALID_AMOUNT, Opening(bank, Long.MIN_VALUE))
    }
    @Test fun L25_archivedAccountBlocked() =
        rejected(LedgerError.ARCHIVED_ACCOUNT, Expense(bank.copy(archived = true), 100, "food"))
    @Test fun invalidShapes() {
        rejected(LedgerError.SAME_ACCOUNT, Transfer(bank, bank, 100))
        rejected(LedgerError.CURRENCY_MISMATCH, Transfer(bank, cash.copy(currency = "USD"), 100))
        rejected(LedgerError.MISSING_CATEGORY, Expense(bank, 100, " "))
        rejected(LedgerError.WRONG_ACCOUNT_KIND, Income(card, 100, "salary"))
        rejected(LedgerError.MISSING_REASON, Adjustment(bank, 100, ""))
    }
    @Test fun openingDebtAndAdjustment() {
        post(Opening(card, rs(-2500))); bal(card, -2500); post(Adjustment(cash, rs(150), "Counted")); liquid(150); metrics(0, 0, 0, 0)
    }
}
