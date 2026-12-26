package com.example.hisaabkitaab.domain.ledger

import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.core.money.sumExact
import java.time.LocalDate

sealed interface EntryCommand {
    data class Opening(val account: LedgerAccount, val balanceMinor: Long) : EntryCommand
    data class Expense(val from: LedgerAccount, val amount: Long, val categoryId: String) : EntryCommand
    data class Income(val to: LedgerAccount, val amount: Long, val categoryId: String) : EntryCommand
    data class Transfer(
        val from: LedgerAccount, val to: LedgerAccount, val amount: Long,
        val fee: Long = 0, val feeCategoryId: String? = null,
    ) : EntryCommand
    /** [refundableMinor] is the original expense less refunds already linked to it. */
    data class Refund(
        val to: LedgerAccount, val amount: Long, val categoryId: String, val refundableMinor: Long,
    ) : EntryCommand
    data class Lend(val from: LedgerAccount, val receivable: LedgerAccount, val amount: Long) : EntryCommand
    data class RepaidToUser(
        val to: LedgerAccount, val receivable: LedgerAccount, val amount: Long, val outstandingMinor: Long,
    ) : EntryCommand
    data class Borrow(val to: LedgerAccount, val payable: LedgerAccount, val amount: Long) : EntryCommand
    data class RepayBorrowed(
        val from: LedgerAccount, val payable: LedgerAccount, val amount: Long, val outstandingMinor: Long,
    ) : EntryCommand
    data class SharedExpense(
        val from: LedgerAccount, val total: Long, val ownShare: Long, val categoryId: String,
        val claims: List<Pair<LedgerAccount, Long>>,
    ) : EntryCommand
    /** Someone else paid the user's expense: spending now, money owed, no cash movement. */
    data class PaidForUser(val payable: LedgerAccount, val amount: Long, val categoryId: String) : EntryCommand
    data class CustodialReceipt(val to: LedgerAccount, val custodial: LedgerAccount, val amount: Long) : EntryCommand
    data class CustodialSpend(
        val from: LedgerAccount, val custodial: LedgerAccount, val amount: Long, val heldMinor: Long,
    ) : EntryCommand
    /** A debt given up. Nothing was paid, so it is neither spending nor income and no cash moves. */
    data class WriteOff(val account: LedgerAccount, val amount: Long, val outstandingMinor: Long) : EntryCommand
    data class Adjustment(val account: LedgerAccount, val deltaMinor: Long, val reason: String) : EntryCommand
}

enum class LedgerError {
    INVALID_AMOUNT, ARCHIVED_ACCOUNT, WRONG_ACCOUNT_KIND, SAME_ACCOUNT, CURRENCY_MISMATCH,
    MISSING_CATEGORY, SPLIT_MISMATCH, EXCEEDS_OUTSTANDING, MISSING_REASON, EXCEEDS_FUND,
}

sealed interface PostingResult {
    data class Ok(val entry: Entry) : PostingResult
    data class Rejected(val error: LedgerError) : PostingResult
}

/** The only way to turn a user-level event into postings. Pure and deterministic. */
object PostingFactory {
    fun incomeAccount(currency: String) = LedgerAccount("sys:income", AccountKind.INCOME, currency)
    fun expenseAccount(currency: String) = LedgerAccount("sys:expense", AccountKind.EXPENSE, currency)
    fun equityAccount(currency: String) = LedgerAccount("sys:equity", AccountKind.EQUITY, currency)

    private class Reject(val error: LedgerError) : Exception(null, null, false, false)
    private fun check(ok: Boolean, error: LedgerError) { if (!ok) throw Reject(error) }

    fun create(id: String, date: LocalDate, command: EntryCommand): PostingResult = try {
        val (type, postings) = build(command)
        check(postings.map { it.account.currency }.distinct().size == 1, LedgerError.CURRENCY_MISMATCH)
        check(postings.none { it.account.archived }, LedgerError.ARCHIVED_ACCOUNT)
        PostingResult.Ok(Entry(id, type, date, postings))
    } catch (r: Reject) {
        PostingResult.Rejected(r.error)
    }

    private fun amount(vararg values: Long) =
        values.forEach { check(it in 1..Money.MAX_MINOR, LedgerError.INVALID_AMOUNT) }
    private fun own(vararg accounts: LedgerAccount) =
        accounts.forEach { check(it.kind.isUserAccount, LedgerError.WRONG_ACCOUNT_KIND) }
    private fun liquid(a: LedgerAccount) = check(a.kind.isLiquid, LedgerError.WRONG_ACCOUNT_KIND)
    private fun kind(a: LedgerAccount, k: AccountKind) = check(a.kind == k, LedgerError.WRONG_ACCOUNT_KIND)
    private fun category(id: String?) = check(!id.isNullOrBlank(), LedgerError.MISSING_CATEGORY)

    private fun move(debit: LedgerAccount, credit: LedgerAccount, amount: Long) =
        listOf(Posting(debit, amount), Posting(credit, -amount))

    private fun build(c: EntryCommand): Pair<EntryType, List<Posting>> = when (c) {
        is EntryCommand.Opening -> {
            own(c.account); signedAmount(c.balanceMinor)
            EntryType.OPENING to move(c.account, equityAccount(c.account.currency), c.balanceMinor)
        }
        is EntryCommand.Expense -> {
            amount(c.amount); own(c.from); category(c.categoryId)
            EntryType.EXPENSE to listOf(
                Posting(expenseAccount(c.from.currency), c.amount, c.categoryId), Posting(c.from, -c.amount))
        }
        is EntryCommand.Income -> {
            amount(c.amount); check(c.to.kind.isLiquid || c.to.kind == AccountKind.BROKER, LedgerError.WRONG_ACCOUNT_KIND); category(c.categoryId)
            EntryType.INCOME to listOf(
                Posting(c.to, c.amount), Posting(incomeAccount(c.to.currency), -c.amount, c.categoryId))
        }
        is EntryCommand.Transfer -> {
            amount(c.amount); own(c.from, c.to)
            check(c.from.id != c.to.id, LedgerError.SAME_ACCOUNT)
            check(c.fee in 0..Money.MAX_MINOR, LedgerError.INVALID_AMOUNT)
            val fee = if (c.fee == 0L) emptyList() else {
                category(c.feeCategoryId)
                listOf(Posting(expenseAccount(c.from.currency), c.fee, c.feeCategoryId), Posting(c.from, -c.fee))
            }
            val type = if (c.to.kind == AccountKind.CREDIT_CARD) EntryType.CARD_PAYMENT else EntryType.TRANSFER
            type to move(c.to, c.from, c.amount) + fee
        }
        is EntryCommand.Refund -> {
            amount(c.amount); own(c.to); category(c.categoryId)
            check(c.amount <= c.refundableMinor, LedgerError.EXCEEDS_OUTSTANDING)
            EntryType.REFUND to listOf(
                Posting(c.to, c.amount), Posting(expenseAccount(c.to.currency), -c.amount, c.categoryId))
        }
        is EntryCommand.Lend -> {
            amount(c.amount); own(c.from); kind(c.receivable, AccountKind.RECEIVABLE)
            EntryType.LEND to move(c.receivable, c.from, c.amount)
        }
        is EntryCommand.RepaidToUser -> {
            amount(c.amount); own(c.to); kind(c.receivable, AccountKind.RECEIVABLE)
            check(c.amount <= c.outstandingMinor, LedgerError.EXCEEDS_OUTSTANDING)
            EntryType.LOAN_REPAID_TO_USER to move(c.to, c.receivable, c.amount)
        }
        is EntryCommand.Borrow -> {
            amount(c.amount); liquid(c.to); kind(c.payable, AccountKind.PAYABLE)
            EntryType.BORROW to move(c.to, c.payable, c.amount)
        }
        is EntryCommand.RepayBorrowed -> {
            amount(c.amount); own(c.from); kind(c.payable, AccountKind.PAYABLE)
            check(c.amount <= c.outstandingMinor, LedgerError.EXCEEDS_OUTSTANDING)
            EntryType.REPAY_BORROWED to move(c.payable, c.from, c.amount)
        }
        is EntryCommand.SharedExpense -> {
            amount(c.total); own(c.from); category(c.categoryId)
            check(c.ownShare in 0..c.total && c.claims.isNotEmpty(), LedgerError.SPLIT_MISMATCH)
            c.claims.forEach { (a, v) -> kind(a, AccountKind.RECEIVABLE); amount(v) }
            check(c.claims.map { it.second }.sumExact() + c.ownShare == c.total, LedgerError.SPLIT_MISMATCH)
            val own = if (c.ownShare == 0L) emptyList()
                else listOf(Posting(expenseAccount(c.from.currency), c.ownShare, c.categoryId))
            EntryType.SHARED_EXPENSE to own + c.claims.map { (a, v) -> Posting(a, v) } + Posting(c.from, -c.total)
        }
        is EntryCommand.PaidForUser -> {
            amount(c.amount); kind(c.payable, AccountKind.PAYABLE); category(c.categoryId)
            EntryType.PAID_FOR_USER to listOf(
                Posting(expenseAccount(c.payable.currency), c.amount, c.categoryId), Posting(c.payable, -c.amount))
        }
        is EntryCommand.CustodialReceipt -> {
            amount(c.amount); liquid(c.to); kind(c.custodial, AccountKind.CUSTODIAL)
            EntryType.CUSTODIAL_RECEIPT to move(c.to, c.custodial, c.amount)
        }
        is EntryCommand.CustodialSpend -> {
            amount(c.amount); own(c.from); kind(c.custodial, AccountKind.CUSTODIAL)
            check(c.amount <= c.heldMinor, LedgerError.EXCEEDS_OUTSTANDING)
            EntryType.CUSTODIAL_SPEND to move(c.custodial, c.from, c.amount)
        }
        is EntryCommand.WriteOff -> {
            amount(c.amount); check(c.account.kind == AccountKind.RECEIVABLE || c.account.kind == AccountKind.PAYABLE, LedgerError.WRONG_ACCOUNT_KIND)
            check(c.amount <= c.outstandingMinor, LedgerError.EXCEEDS_OUTSTANDING)
            val equity = equityAccount(c.account.currency)
            EntryType.WRITE_OFF to if (c.account.kind == AccountKind.RECEIVABLE) move(equity, c.account, c.amount) else move(c.account, equity, c.amount)
        }
        is EntryCommand.Adjustment -> {
            own(c.account); signedAmount(c.deltaMinor)
            check(c.reason.isNotBlank(), LedgerError.MISSING_REASON)
            EntryType.ADJUSTMENT to move(c.account, equityAccount(c.account.currency), c.deltaMinor)
        }
    }

    private fun signedAmount(v: Long) =
        check(v != 0L && v in -Money.MAX_MINOR..Money.MAX_MINOR, LedgerError.INVALID_AMOUNT)
}
