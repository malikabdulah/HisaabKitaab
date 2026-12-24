package com.example.hisaabkitaab.data.local

import androidx.room.*
import com.example.hisaabkitaab.domain.ledger.EntryType
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** A trip or occasion. It groups spending; it never holds money. */
@Entity(tableName = "event_group")
@Serializable
data class EventGroupEntity(@PrimaryKey val id: String, val name: String, val startDay: Long? = null, val endDay: Long? = null, val archived: Boolean = false, val createdAt: Long)

/**
 * Keyed by the logical event, so a link survives corrections and an entry has at most one group.
 * Kept outside the ledger: linking changes no posting and leaves balance checks valid.
 */
@Entity(tableName = "event_link", foreignKeys = [ForeignKey(EventGroupEntity::class, ["id"], ["groupId"], onDelete = ForeignKey.CASCADE)], indices = [Index("groupId")])
@Serializable
data class EventLinkEntity(@PrimaryKey val logicalEventId: String, val groupId: String)

/** [personal] is the user's own spending, [paid] what left their accounts, [shared] what others were asked to repay. All after refunds. */
data class EventTotal(
    val id: String, val name: String, val startDay: Long?, val endDay: Long?, val archived: Boolean,
    val personal: Long, val paid: Long, val shared: Long, val entries: Int,
)

/** Figures as they stood when a month was closed. Closing again adds a version; nothing is locked. */
@Entity(tableName = "period_close", primaryKeys = ["startDay", "endDay", "version"])
@Serializable
data class PeriodCloseEntity(
    val startDay: Long, val endDay: Long, val version: Int, val closedAt: Long, val income: Long, val spending: Long, val inflow: Long, val outflow: Long,
    val liquidAtEnd: Long, val entryCount: Int,
)

/** Only spending can belong to an event; refunds follow the expense they belong to. */
val EVENT_TYPES = listOf(EntryType.EXPENSE, EntryType.SHARED_EXPENSE, EntryType.PAID_FOR_USER)

@Dao
interface EventDao {
    @Query("""WITH x AS (SELECT l.groupId, a.kind, p.signedMinor AS v FROM event_link l
          JOIN entry e ON e.logicalEventId = l.logicalEventId OR e.refundOfEvent = l.logicalEventId
          JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId)
        SELECT g.id, g.name, g.startDay, g.endDay, g.archived,
          COALESCE((SELECT SUM(v) FROM x WHERE groupId = g.id AND kind = 'EXPENSE'), 0) AS personal,
          COALESCE((SELECT -SUM(v) FROM x WHERE groupId = g.id AND kind IN ('CASH','BANK','DIGITAL_WALLET','CREDIT_CARD')), 0) AS paid,
          COALESCE((SELECT SUM(v) FROM x WHERE groupId = g.id AND kind = 'RECEIVABLE'), 0) AS shared,
          (SELECT COUNT(*) FROM event_link l JOIN entry e ON e.logicalEventId = l.logicalEventId WHERE l.groupId = g.id AND e.reversesId IS NULL
             AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id)) AS entries
        FROM event_group g ORDER BY g.archived, COALESCE(g.startDay, g.createdAt / 86400000) DESC""")
    fun totals(): Flow<List<EventTotal>>

    @Query("""SELECT c.id AS categoryId, c.name AS name, SUM(p.signedMinor) AS totalMinor FROM event_link l
          JOIN entry e ON e.logicalEventId = l.logicalEventId OR e.refundOfEvent = l.logicalEventId
          JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId AND a.kind = 'EXPENSE' JOIN category c ON c.id = p.categoryId
        WHERE l.groupId = :id GROUP BY c.id HAVING SUM(p.signedMinor) != 0 ORDER BY totalMinor DESC""")
    fun categories(id: String): Flow<List<CategoryTotal>>

    @Query("SELECT * FROM event_link") fun links(): Flow<List<EventLinkEntity>>
    @Upsert suspend fun link(l: EventLinkEntity)
    @Query("DELETE FROM event_link WHERE logicalEventId = :event") suspend fun unlink(event: String)
    @Upsert suspend fun save(g: EventGroupEntity)
    @Query("SELECT * FROM event_group WHERE id = :id") suspend fun group(id: String): EventGroupEntity?
    @Query("DELETE FROM event_group WHERE id = :id") suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM entry WHERE epochDay >= :start AND epochDay < :end") fun entryCount(start: Long, end: Long): Flow<Int>
    /** Accounts that existed by then, judged by having any entry. */
    @Query("SELECT DISTINCT p.accountId FROM posting p JOIN entry e ON e.id = p.entryId WHERE e.epochDay < :end") fun accountsUsedBefore(end: Long): Flow<List<String>>
    @Query("""SELECT COALESCE(SUM(p.signedMinor), 0) FROM posting p JOIN entry e ON e.id = p.entryId JOIN account a ON a.id = p.accountId
        WHERE a.kind IN ('CASH','BANK','DIGITAL_WALLET') AND e.epochDay < :end""") suspend fun liquidBefore(end: Long): Long
    @Query("SELECT * FROM period_close WHERE startDay = :start AND endDay = :end ORDER BY version DESC LIMIT 1") fun latestClose(start: Long, end: Long): Flow<PeriodCloseEntity?>
    @Insert suspend fun addClose(c: PeriodCloseEntity)

    @Query("SELECT * FROM event_group") suspend fun allGroups(): List<EventGroupEntity>
    @Query("SELECT * FROM event_link") suspend fun allLinks(): List<EventLinkEntity>
    @Query("SELECT * FROM period_close") suspend fun allCloses(): List<PeriodCloseEntity>
    @Insert suspend fun putGroups(rows: List<EventGroupEntity>)
    @Insert suspend fun putLinks(rows: List<EventLinkEntity>)
    @Insert suspend fun putCloses(rows: List<PeriodCloseEntity>)
    @Query("DELETE FROM event_group") suspend fun clearGroups()
    @Query("DELETE FROM period_close") suspend fun clearCloses()
}
