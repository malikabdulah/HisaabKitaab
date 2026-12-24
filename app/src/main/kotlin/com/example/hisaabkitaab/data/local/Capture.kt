package com.example.hisaabkitaab.data.local

import androidx.room.*
import com.example.hisaabkitaab.domain.capture.Direction
import kotlinx.coroutines.flow.Flow

enum class DraftStatus { PENDING, CONFIRMED, IGNORED }

/** A reviewable observation. The alert text is never stored, only parsed fields and hashes. */
@Entity(tableName = "capture_draft", indices = [Index("fingerprint", unique = true), Index("status"), Index("referenceHash")])
data class CaptureDraftEntity(
    @PrimaryKey val id: String,
    /** Hash of source, notification key, post time and text: identical redelivery maps to one draft. */
    val fingerprint: String,
    val referenceHash: String?,
    val source: String,
    val direction: Direction?,
    val amountMinor: Long?,
    val feeMinor: Long?,
    val accountHint: String?,
    val merchant: String?,
    /** Comma-separated ReviewReason names. */
    val reasons: String,
    val receivedAt: Long,
    val epochDay: Long,
    val status: DraftStatus,
    val parserVersion: Int,
)

@Dao
interface CaptureDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(d: CaptureDraftEntity): Long
    @Query("SELECT * FROM capture_draft WHERE status = 'PENDING' ORDER BY receivedAt DESC") fun pending(): Flow<List<CaptureDraftEntity>>
    @Query("SELECT * FROM capture_draft WHERE id = :id") suspend fun draft(id: String): CaptureDraftEntity?
    @Query("UPDATE capture_draft SET status = :to WHERE id = :id AND status = 'PENDING'") suspend fun resolve(id: String, to: DraftStatus): Int
    @Query("SELECT EXISTS(SELECT 1 FROM capture_draft WHERE fingerprint = :f)") suspend fun seen(f: String): Boolean
    @Query("SELECT EXISTS(SELECT 1 FROM capture_draft WHERE referenceHash = :r AND amountMinor = :amount AND direction = :d)")
    suspend fun sameReference(r: String, amount: Long, d: Direction): Boolean
    @Query("""SELECT EXISTS(SELECT 1 FROM capture_draft WHERE amountMinor = :amount AND status != 'IGNORED' AND ABS(receivedAt - :at) < 600000
          AND (referenceHash IS NULL OR :r IS NULL))
        OR EXISTS(SELECT 1 FROM entry e JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId
          WHERE ABS(p.signedMinor) = :amount AND a.kind IN ('CASH','BANK','DIGITAL_WALLET','CREDIT_CARD') AND e.epochDay = :day
            AND e.sourceDraftId IS NULL AND e.type != 'OPENING' AND e.reversesId IS NULL
            AND NOT EXISTS (SELECT 1 FROM entry x WHERE x.reversesId = e.id))""")
    suspend fun looksDuplicate(amount: Long, r: String?, at: Long, day: Long): Boolean
}
