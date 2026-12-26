package com.example.hisaabkitaab.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.example.hisaabkitaab.domain.ledger.AccountKind
import com.example.hisaabkitaab.domain.ledger.EntryType
import kotlinx.coroutines.flow.Flow

data class BudgetProgress(val scope: String, val name: String?, val limitMinor: Long, val spentMinor: Long)
data class ExportPosting(
    val entryId: String, val logicalEventId: String, val version: Int, val type: EntryType, val epochDay: Long,
    val title: String, val notes: String, val source: String, val accountName: String, val kind: AccountKind,
    val currency: String, val signedMinor: Long, val categoryName: String?, val fundName: String?, val eventName: String?,
)

/** Budgets plus whole-ledger reads and writes used by export, backup and restore. */
@Dao
interface DataDao {
    @Upsert suspend fun setBudget(budget: BudgetEntity)
    @Query("DELETE FROM budget WHERE scope = :scope") suspend fun removeBudget(scope: String)

    @Query("""SELECT b.scope, c.name AS name, b.limitMinor,
          COALESCE((SELECT SUM(p.signedMinor) FROM posting p JOIN entry en ON en.id = p.entryId
            JOIN account a ON a.id = p.accountId LEFT JOIN category pc ON pc.id = p.categoryId
            WHERE a.kind = 'EXPENSE' AND en.epochDay >= :start AND en.epochDay < :end
              AND (b.scope = 'overall' OR pc.id = b.scope OR pc.parentId = b.scope)), 0) AS spentMinor
        FROM budget b LEFT JOIN category c ON c.id = b.scope ORDER BY b.scope != 'overall', c.displayOrder""")
    fun budgets(start: Long, end: Long): Flow<List<BudgetProgress>>

    @Query("""SELECT EXISTS(SELECT 1 FROM entry e WHERE e.logicalEventId = :logicalId AND e.reversesId IS NULL
        AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id))""")
    suspend fun hasEffectiveVersion(logicalId: String): Boolean

    @Query("""SELECT e.id FROM entry e WHERE e.source = :source AND e.reversesId IS NULL
        AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id)""")
    suspend fun effectiveBySource(source: String): List<String>

    @Query("""SELECT en.id AS entryId, en.logicalEventId, en.version, en.type, en.epochDay, en.title, en.notes, en.source,
          a.name AS accountName, a.kind, a.currency, p.signedMinor, c.name AS categoryName, (SELECT name FROM fund WHERE id = en.fundId) AS fundName,
          (SELECT g.name FROM event_link l JOIN event_group g ON g.id = l.groupId WHERE l.logicalEventId IN (en.logicalEventId, en.refundOfEvent) LIMIT 1) AS eventName
        FROM entry en JOIN posting p ON p.entryId = en.id JOIN account a ON a.id = p.accountId
          LEFT JOIN category c ON c.id = p.categoryId
        WHERE en.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = en.id)
        ORDER BY en.epochDay, en.createdAt, en.id, p.position""")
    suspend fun exportPostings(): List<ExportPosting>

    /** What one account already holds between two days, one row per current entry. */
    @Query("""SELECT e.id AS entryId, e.epochDay AS epochDay, SUM(p.signedMinor) AS signedMinor FROM entry e JOIN posting p ON p.entryId = e.id
        WHERE p.accountId = :account AND e.epochDay BETWEEN :from AND :to AND e.type NOT IN ('OPENING','ADJUSTMENT') AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id) GROUP BY e.id""")
    suspend fun postingsOf(account: String, from: Long, to: Long): List<com.example.hisaabkitaab.data.importexport.KnownPosting>
    @Query("SELECT entry.idempotencyKey FROM entry WHERE idempotencyKey IN (:keys)") suspend fun keysPresent(keys: List<String>): List<String>
    @Query("SELECT * FROM account") suspend fun allAccounts(): List<AccountEntity>
    @Query("SELECT * FROM category") suspend fun allCategories(): List<CategoryEntity>
    @Query("SELECT * FROM entry") suspend fun allEntries(): List<EntryEntity>
    @Query("SELECT * FROM posting ORDER BY entryId, position") suspend fun allPostings(): List<PostingEntity>
    @Query("SELECT * FROM budget") suspend fun allBudgets(): List<BudgetEntity>

    @Insert suspend fun putAccounts(rows: List<AccountEntity>)
    @Insert suspend fun putCategories(rows: List<CategoryEntity>)
    @Insert suspend fun putEntries(rows: List<EntryEntity>)
    @Insert suspend fun putPostings(rows: List<PostingEntity>)
    @Insert suspend fun putBudgets(rows: List<BudgetEntity>)

    @Query("DELETE FROM posting") suspend fun clearPostings()
    @Query("DELETE FROM entry WHERE reversesId IS NOT NULL") suspend fun clearReversals()
    @Query("DELETE FROM entry") suspend fun clearEntries()
    @Query("DELETE FROM budget") suspend fun clearBudgets()
    @Query("DELETE FROM category WHERE parentId IS NOT NULL") suspend fun clearChildCategories()
    @Query("DELETE FROM category") suspend fun clearCategories()
    @Query("DELETE FROM account") suspend fun clearAccounts()
}
