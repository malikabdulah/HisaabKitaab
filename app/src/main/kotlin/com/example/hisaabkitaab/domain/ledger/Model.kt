package com.example.hisaabkitaab.domain.ledger

import java.time.LocalDate

enum class AccountKind(val isLiquid: Boolean, val isUserAccount: Boolean) {
    CASH(true, true), BANK(true, true), DIGITAL_WALLET(true, true),
    CREDIT_CARD(false, true),
    /** Money at a broker, and money on its way to one. The user's own, but never everyday cash, so it is kept out of every list of accounts to pay from. */
    BROKER(false, true), TRANSIT(false, true),
    RECEIVABLE(false, false), PAYABLE(false, false), CUSTODIAL(false, false),
    INCOME(false, false), EXPENSE(false, false), EQUITY(false, false),
}

data class LedgerAccount(
    val id: String,
    val kind: AccountKind,
    val currency: String = "PKR",
    val archived: Boolean = false,
)

/** Debit positive, credit negative. */
data class Posting(val account: LedgerAccount, val signedMinor: Long, val categoryId: String? = null)

enum class EntryType {
    OPENING, EXPENSE, INCOME, TRANSFER, CARD_PAYMENT, REFUND, LEND, LOAN_REPAID_TO_USER,
    BORROW, REPAY_BORROWED, SHARED_EXPENSE, PAID_FOR_USER, CUSTODIAL_RECEIPT, CUSTODIAL_SPEND, ADJUSTMENT, WRITE_OFF,
}

/** A balanced financial event. Can only be built through [PostingFactory] or [reversal]. */
class Entry internal constructor(
    val id: String,
    val type: EntryType,
    val date: LocalDate,
    val postings: List<Posting>,
    val reversesId: String? = null,
) {
    init {
        require(postings.size >= 2) { "An entry needs at least two postings" }
        require(postings.none { it.signedMinor == 0L }) { "Zero posting" }
        require(postings.map { it.account.currency }.distinct().size == 1) { "Mixed currencies" }
        require(postings.fold(0L) { a, p -> Math.addExact(a, p.signedMinor) } == 0L) { "Unbalanced entry" }
    }

    /** Append-only correction: equal and opposite postings, dated like the original by default. */
    fun reversal(newId: String, on: LocalDate = date): Entry {
        check(reversesId == null) { "A reversal cannot be reversed" }
        return Entry(newId, type, on, postings.map { it.copy(signedMinor = Math.negateExact(it.signedMinor)) }, id)
    }
}
