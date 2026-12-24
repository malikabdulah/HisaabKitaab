package com.example.hisaabkitaab.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.hisaabkitaab.domain.ledger.AccountKind
import com.example.hisaabkitaab.domain.ledger.EntryType
import kotlinx.serialization.Serializable

@Entity(tableName = "account", indices = [Index("kind")])
@Serializable
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: AccountKind,
    val currency: String,
    val maskedIdentifier: String? = null,
    val archived: Boolean = false,
    val createdAt: Long,
)

enum class CategoryDirection { EXPENSE, INCOME }

@Entity(
    tableName = "category",
    foreignKeys = [ForeignKey(CategoryEntity::class, ["id"], ["parentId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("parentId")],
)
@Serializable
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val direction: CategoryDirection,
    val parentId: String? = null,
    val displayOrder: Int = 0,
    val archived: Boolean = false,
)

/**
 * Append-only event header. A correction is a reversal plus a new version sharing [logicalEventId].
 * Unique indices make retries, double taps, double reversals and double draft confirmation impossible.
 */
@Entity(
    tableName = "entry",
    foreignKeys = [ForeignKey(EntryEntity::class, ["id"], ["reversesId"], onDelete = ForeignKey.RESTRICT)],
    indices = [
        Index("idempotencyKey", unique = true), Index("reversesId", unique = true),
        Index("sourceDraftId", unique = true), Index("logicalEventId", "version"), Index("epochDay"),
        Index("refundOfEvent"), Index("fundId"),
    ],
)
@Serializable
data class EntryEntity(
    @PrimaryKey val id: String,
    val logicalEventId: String,
    val version: Int,
    val type: EntryType,
    /** Accounting date as LocalDate.toEpochDay(), so time zone changes never move an entry. */
    val epochDay: Long,
    /** Null when only the date is known. */
    val occurredAt: Long?,
    val createdAt: Long,
    val title: String,
    val notes: String,
    val source: String,
    val idempotencyKey: String,
    val sourceDraftId: String? = null,
    val reversesId: String? = null,
    /** Logical event this refund belongs to, so it follows later corrections of that expense. */
    val refundOfEvent: String? = null,
    /** Personal fund whose balance this income, spending or refund changes. */
    val fundId: String? = null,
)

@Entity(
    tableName = "posting",
    primaryKeys = ["entryId", "position"],
    foreignKeys = [
        ForeignKey(EntryEntity::class, ["id"], ["entryId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(AccountEntity::class, ["id"], ["accountId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(CategoryEntity::class, ["id"], ["categoryId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("accountId"), Index("categoryId")],
)
@Serializable
data class PostingEntity(
    val entryId: String,
    val position: Int,
    val accountId: String,
    @ColumnInfo(name = "signedMinor") val signedMinor: Long,
    val categoryId: String?,
)

/** Monthly limit. A category budget includes its subcategories; [OVERALL] covers all personal spending. */
@Entity(tableName = "budget")
@Serializable
data class BudgetEntity(
    /** Category ID, or [OVERALL]. One budget per scope, so budgets are never summed together. */
    @PrimaryKey val scope: String,
    val limitMinor: Long,
    val updatedAt: Long,
) {
    companion object { const val OVERALL = "overall" }
}

/**
 * The user confirmed that an account matched an external balance. [postingCount] is the number of postings
 * dated up to [epochDay]; history is append-only, so any later change to that range makes the counts differ.
 */
@Entity(
    tableName = "reconciliation",
    foreignKeys = [ForeignKey(AccountEntity::class, ["id"], ["accountId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("accountId")],
)
@Serializable
data class ReconciliationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: String,
    val epochDay: Long,
    val balanceMinor: Long,
    val postingCount: Int,
    val createdAt: Long,
)
