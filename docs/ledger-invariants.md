# Ledger invariants

Debits are positive, credits negative.

1. Every entry has at least two non-zero postings in one currency that sum to zero. Enforced by `Entry.init`.
2. Entries are never edited or deleted. A reversal has equal and opposite postings and points to its original.
3. An entry is reversed at most once: unique index on `entry.reversesId`.
4. A command is applied at most once: unique index on `entry.idempotencyKey`.
5. A capture draft can create at most one entry: unique index on `entry.sourceDraftId`.
6. Balances are always derived from postings; no stored counter exists.
7. Foreign keys use RESTRICT. Accounts and categories are archived, not deleted.
8. Opening balances and adjustments post against equity: never income, spending or cash flow.
9. Transfers between own liquid accounts net to zero in consolidated cash flow. Fees are spending.
10. A card purchase is spending without cash outflow. A card payment is cash outflow without spending.

`Reports.kt` is the reference definition of each metric. `LedgerDao.periodTotals` is the SQL form.

A reconciliation is current only while the number of postings dated up to its day is unchanged.

A person's "owes me" balance is never negative and "I owe" is never positive in the ledger's debit-positive terms.
Refunds linked to an event never exceed that event's current spending. Both are checked after every reversal and correction.

The balance of a personal fund is its allocations minus the income and expense postings of entries tagged with it, and is never negative.
Allocations never create postings. Available money is liquid balance less personal funds, money held for others, card debt and chosen reserves.
