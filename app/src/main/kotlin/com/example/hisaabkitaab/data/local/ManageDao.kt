package com.example.hisaabkitaab.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class ReconciliationState(val accountId: String, val epochDay: Long, val stale: Boolean)

/** Account and category upkeep, and reconciliation. */
@Dao
interface ManageDao {
    @Query("UPDATE account SET name = :name WHERE id = :id") suspend fun renameAccount(id: String, name: String)
    @Query("UPDATE account SET maskedIdentifier = :mask WHERE id = :id") suspend fun setMask(id: String, mask: String)
    @Query("SELECT * FROM category ORDER BY archived, displayOrder, name") fun allCategories(): Flow<List<CategoryEntity>>
    @Insert suspend fun insertCategory(c: CategoryEntity)
    @Query("UPDATE category SET name = :name WHERE id = :id") suspend fun renameCategory(id: String, name: String)
    /** Subcategories follow their parent. History keeps its categories either way. */
    @Query("UPDATE category SET archived = :archived WHERE id = :id OR parentId = :id") suspend fun archiveCategory(id: String, archived: Boolean)

    @Query("SELECT COALESCE(SUM(p.signedMinor), 0) FROM posting p JOIN entry e ON e.id = p.entryId WHERE p.accountId = :id AND e.epochDay <= :day")
    suspend fun balanceAsOf(id: String, day: Long): Long
    @Query("SELECT COUNT(*) FROM posting p JOIN entry e ON e.id = p.entryId WHERE p.accountId = :id AND e.epochDay <= :day")
    suspend fun postingCountAsOf(id: String, day: Long): Int
    @Query("SELECT * FROM reconciliation WHERE accountId = :id ORDER BY epochDay DESC, id DESC LIMIT 1") suspend fun lastCheck(id: String): ReconciliationEntity?
    @Query("SELECT * FROM reconciliation WHERE accountId = :id ORDER BY id DESC LIMIT 50") fun checks(id: String): Flow<List<ReconciliationEntity>>
    @Insert suspend fun addReconciliation(r: ReconciliationEntity)

    @Query("""SELECT r.accountId, r.epochDay, r.postingCount != (SELECT COUNT(*) FROM posting p JOIN entry e ON e.id = p.entryId
          WHERE p.accountId = r.accountId AND e.epochDay <= r.epochDay) AS stale
        FROM reconciliation r WHERE r.id = (SELECT MAX(id) FROM reconciliation x WHERE x.accountId = r.accountId)""")
    fun latest(): Flow<List<ReconciliationState>>

    @Query("""SELECT EXISTS(SELECT 1 FROM posting q JOIN entry en ON en.id = q.entryId JOIN reconciliation r ON r.accountId = q.accountId
        WHERE q.entryId = :entryId AND r.epochDay >= en.epochDay
          AND r.id = (SELECT MAX(id) FROM reconciliation x WHERE x.accountId = r.accountId)
          AND r.postingCount = (SELECT COUNT(*) FROM posting p JOIN entry e ON e.id = p.entryId WHERE p.accountId = r.accountId AND e.epochDay <= r.epochDay))""")
    suspend fun touchesReconciled(entryId: String): Boolean

    @Query("SELECT * FROM reconciliation") suspend fun allReconciliations(): List<ReconciliationEntity>
    @Insert suspend fun putReconciliations(rows: List<ReconciliationEntity>)
    @Query("DELETE FROM reconciliation") suspend fun clearReconciliations()
}
