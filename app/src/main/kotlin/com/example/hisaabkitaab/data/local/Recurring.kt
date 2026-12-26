package com.example.hisaabkitaab.data.local

import androidx.room.*
import com.example.hisaabkitaab.domain.recurring.Cadence
import com.example.hisaabkitaab.domain.recurring.Recurrence
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import java.time.LocalDate

enum class RecurringStatus { ACTIVE, PAUSED, /** A suggestion the user dismissed. */ IGNORED }

/** An expectation, never a transaction. Only dates on or after [activeFrom] can be due. */
@Entity(tableName = "recurring")
@Serializable
data class RecurringEntity(
    @PrimaryKey val id: String, val title: String, val income: Boolean, val amountMinor: Long, val categoryId: String,
    val accountId: String? = null, val fundId: String? = null, val cadence: Cadence, val every: Int = 1, val anchorDay: Long, val activeFrom: Long,
    val remindDaysBefore: Int? = null, val status: RecurringStatus = RecurringStatus.ACTIVE, val createdAt: Long,
)

/** What happened to one due date. Paid only while [eventId] is still an effective entry. */
@Entity(tableName = "recurring_occurrence", primaryKeys = ["recurringId", "dueDay"],
    foreignKeys = [ForeignKey(RecurringEntity::class, ["id"], ["recurringId"], onDelete = ForeignKey.CASCADE)], indices = [Index("eventId", unique = true)])
@Serializable
data class OccurrenceEntity(val recurringId: String, val dueDay: Long, val skipped: Boolean, val eventId: String? = null)

@Entity(tableName = "due_reminder", primaryKeys = ["recurringId", "dueDay"],
    foreignKeys = [ForeignKey(RecurringEntity::class, ["id"], ["recurringId"], onDelete = ForeignKey.CASCADE)])
data class DueReminderEntity(val recurringId: String, val dueDay: Long)

data class Resolved(val recurringId: String, val dueDay: Long)
data class DueItem(val item: RecurringEntity, val dueDay: Long)
data class HistoryRow(val title: String, val income: Boolean, val categoryId: String, val accountId: String, val amountMinor: Long, val epochDay: Long)

/** Every unresolved due date up to [until], overdue ones included, soonest first. */
fun dueItems(items: List<RecurringEntity>, resolved: List<Resolved>, until: LocalDate): List<DueItem> {
    val done = resolved.toHashSet()
    return items.filter { it.status == RecurringStatus.ACTIVE }.flatMap { r ->
        Recurrence.dueDates(LocalDate.ofEpochDay(r.anchorDay), r.cadence, r.every, LocalDate.ofEpochDay(r.activeFrom), until)
            .map { it.toEpochDay() }.filter { Resolved(r.id, it) !in done }.map { DueItem(r, it) }
    }.sortedWith(compareBy({ it.dueDay }, { it.item.title }))
}

/** Bills still to pay, less what their own funds already hold, so the same money is not kept back twice. */
fun uncoveredBills(due: List<DueItem>, funds: List<FundBalance>): Long = due.filter { !it.item.income }.groupBy { it.item.fundId }.map { (fund, d) ->
    val total = d.sumOf { it.item.amountMinor }
    if (fund == null) total else maxOf(0, total - maxOf(0, funds.find { it.id == fund }?.balanceMinor ?: 0))
}.sum()

data class PaidRegular(val recurringId: String, val dueDay: Long, val minor: Long)

@Dao
interface RecurringDao {
    @Upsert suspend fun save(r: RecurringEntity)
    @Query("DELETE FROM recurring WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT * FROM recurring WHERE id = :id") suspend fun item(id: String): RecurringEntity?
    @Query("SELECT * FROM recurring ORDER BY status, title COLLATE NOCASE") fun items(): Flow<List<RecurringEntity>>
    @Query("SELECT * FROM recurring") suspend fun allItems(): List<RecurringEntity>

    @Query("""SELECT recurringId, dueDay FROM recurring_occurrence o WHERE skipped = 1 OR EXISTS (SELECT 1 FROM entry e WHERE e.logicalEventId = o.eventId
        AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id))""")
    fun resolved(): Flow<List<Resolved>>
    @Transaction
    @Query("""SELECT recurringId, dueDay FROM recurring_occurrence o WHERE skipped = 1 OR EXISTS (SELECT 1 FROM entry e WHERE e.logicalEventId = o.eventId
        AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id))""")
    suspend fun resolvedNow(): List<Resolved>
    /** What was really paid each time, oldest first. */
    @Query("""SELECT o.recurringId AS recurringId, o.dueDay AS dueDay, ABS(p.signedMinor) AS minor FROM recurring_occurrence o JOIN entry e ON e.logicalEventId = o.eventId JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId
        WHERE o.skipped = 0 AND a.kind IN ('EXPENSE','INCOME') AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id) ORDER BY o.dueDay""")
    fun paid(): Flow<List<PaidRegular>>
    @Query("SELECT EXISTS(SELECT 1 FROM recurring_occurrence WHERE eventId = :event)") suspend fun isLinked(event: String): Boolean
    @Upsert suspend fun resolve(rows: List<OccurrenceEntity>)

    /** Entries that could be the payment for a due date and are not already tied to another one. */
    @Query("""SELECT e.id FROM entry e WHERE e.type = CASE WHEN :income THEN 'INCOME' ELSE 'EXPENSE' END AND e.epochDay BETWEEN :from AND :to AND e.reversesId IS NULL
          AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id) AND NOT EXISTS (SELECT 1 FROM recurring_occurrence o WHERE o.eventId = e.logicalEventId)
        ORDER BY ABS(e.epochDay - :due), e.createdAt DESC LIMIT 30""")
    suspend fun candidates(income: Boolean, from: Long, to: Long, due: Long): List<String>

    @Query("""SELECT e.title, e.type = 'INCOME' AS income, c.categoryId AS categoryId, o.accountId AS accountId, ABS(o.signedMinor) AS amountMinor, e.epochDay
        FROM entry e JOIN posting c ON c.entryId = e.id AND c.categoryId IS NOT NULL
          JOIN posting o ON o.entryId = e.id JOIN account a ON a.id = o.accountId AND a.kind IN ('CASH','BANK','DIGITAL_WALLET','CREDIT_CARD')
        WHERE e.type IN ('EXPENSE','INCOME') AND e.title != '' AND e.epochDay >= :since AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id)""")
    fun history(since: Long): Flow<List<HistoryRow>>

    @Query("SELECT * FROM due_reminder") suspend fun reminded(): List<DueReminderEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun markReminded(rows: List<DueReminderEntity>)

    @Query("SELECT * FROM recurring_occurrence") suspend fun allOccurrences(): List<OccurrenceEntity>
    @Insert suspend fun putItems(rows: List<RecurringEntity>)
    @Insert suspend fun putOccurrences(rows: List<OccurrenceEntity>)
    @Query("DELETE FROM recurring") suspend fun clear()
}
