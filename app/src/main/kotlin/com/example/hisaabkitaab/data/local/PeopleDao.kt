package com.example.hisaabkitaab.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** [owesMe] and [iOwe] are both shown as positive amounts and are never netted against each other. */
data class PersonBalance(val id: String, val name: String, val archived: Boolean, val owesMe: Long, val iOwe: Long) {
    val receivableId get() = receivable(id)
    val payableId get() = payable(id)
    companion object { fun receivable(id: String) = "recv:$id"; fun payable(id: String) = "pay:$id" }
}
data class RefundTarget(val eventId: String, val title: String, val categoryId: String, val spentMinor: Long, val refundedMinor: Long, val fundId: String?, val epochDay: Long) {
    val remaining get() = spentMinor - refundedMinor
}

/** A person is a pair of ledger accounts, so what is owed is always derived from postings. */
@Dao
interface PeopleDao {
    @Query("""SELECT substr(r.id, 6) AS id, r.name, r.archived,
          COALESCE((SELECT SUM(p.signedMinor) FROM posting p WHERE p.accountId = r.id), 0) AS owesMe,
          COALESCE((SELECT -SUM(p.signedMinor) FROM posting p WHERE p.accountId = 'pay:' || substr(r.id, 6)), 0) AS iOwe
        FROM account r WHERE r.kind = 'RECEIVABLE' ORDER BY r.archived, r.name COLLATE NOCASE""")
    fun people(): Flow<List<PersonBalance>>

    @Query("SELECT substr(id, 6) FROM account WHERE kind = 'RECEIVABLE' AND name = :name COLLATE NOCASE LIMIT 1") suspend fun findByName(name: String): String?
    @Query("UPDATE account SET name = :name WHERE id IN ('recv:' || :id, 'pay:' || :id)") suspend fun rename(id: String, name: String)
    @Query("UPDATE account SET archived = :archived WHERE id IN ('recv:' || :id, 'pay:' || :id)") suspend fun setArchived(id: String, archived: Boolean)
    @Query("SELECT COALESCE(SUM(signedMinor), 0) FROM posting WHERE accountId = :accountId") suspend fun balance(accountId: String): Long

    /** Spending of an event's current version; reversed versions cancel out in the sum. */
    @Query("""SELECT COALESCE(SUM(p.signedMinor), 0) FROM posting p JOIN entry e ON e.id = p.entryId JOIN account a ON a.id = p.accountId
        WHERE e.logicalEventId = :event AND a.kind = 'EXPENSE' AND e.refundOfEvent IS NULL""")
    suspend fun spent(event: String): Long
    @Query("""SELECT COALESCE(-SUM(p.signedMinor), 0) FROM posting p JOIN entry e ON e.id = p.entryId JOIN account a ON a.id = p.accountId
        WHERE e.refundOfEvent = :event AND a.kind = 'EXPENSE'""")
    suspend fun refunded(event: String): Long

    /** Null unless the entry is a current expense or shared expense. */
    @Transaction
    @Query("""SELECT e.logicalEventId AS eventId, e.fundId, e.epochDay, CASE WHEN e.title = '' THEN c.name ELSE e.title END AS title, p.categoryId AS categoryId, p.signedMinor AS spentMinor,
          (SELECT COALESCE(-SUM(q.signedMinor), 0) FROM posting q JOIN entry x ON x.id = q.entryId JOIN account b ON b.id = q.accountId
             WHERE x.refundOfEvent = e.logicalEventId AND b.kind = 'EXPENSE') AS refundedMinor
        FROM entry e JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId JOIN category c ON c.id = p.categoryId
        WHERE e.id = :entryId AND a.kind = 'EXPENSE' AND e.type IN ('EXPENSE','SHARED_EXPENSE','PAID_FOR_USER') AND e.reversesId IS NULL
          AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id)""")
    suspend fun refundTarget(entryId: String): RefundTarget?
}
