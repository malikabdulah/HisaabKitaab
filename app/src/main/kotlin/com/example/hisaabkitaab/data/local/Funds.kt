package com.example.hisaabkitaab.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** PERSONAL money is the user's own, set aside. HELD money belongs to someone else and is tracked as an obligation. */
enum class FundKind { PERSONAL, HELD }

@Entity(tableName = "fund")
@Serializable
data class FundEntity(
    @PrimaryKey val id: String, val name: String, val kind: FundKind, val targetMinor: Long? = null,
    val archived: Boolean = false, val createdAt: Long,
)

/** A change to what is set aside. It never moves money between accounts. A move is two rows sharing [moveId]. */
@Entity(
    tableName = "fund_allocation",
    foreignKeys = [ForeignKey(FundEntity::class, ["id"], ["fundId"], onDelete = ForeignKey.RESTRICT)], indices = [Index("fundId")],
)
@Serializable
data class FundAllocationEntity(@PrimaryKey val id: String, val fundId: String, val amountMinor: Long, val epochDay: Long, val moveId: String? = null, val createdAt: Long)

/** Choices behind the daily budget. One row. */
@Entity(tableName = "plan_setting")
@Serializable
data class PlanSettingEntity(@PrimaryKey val id: Int = 1, val extraReserveMinor: Long = 0, val includeOwed: Boolean = false, val lastDay: Long? = null)

data class FundBalance(val id: String, val name: String, val kind: FundKind, val targetMinor: Long?, val archived: Boolean, val balanceMinor: Long) {
    val accountId get() = heldAccount(id)
    companion object { fun heldAccount(id: String) = "held:$id" }
}

@Dao
interface FundDao {
    /**
     * Derived every time. PERSONAL: allocations, plus tagged income, less tagged spending (refunds add back);
     * reversed entries keep their tag and cancel out. HELD: what the ledger says is owed to the owner.
     */
    @Query("""SELECT f.id, f.name, f.kind, f.targetMinor, f.archived, CASE WHEN f.kind = 'HELD'
          THEN COALESCE((SELECT -SUM(p.signedMinor) FROM posting p WHERE p.accountId = 'held:' || f.id), 0)
          ELSE COALESCE((SELECT SUM(x.amountMinor) FROM fund_allocation x WHERE x.fundId = f.id), 0)
            - COALESCE((SELECT SUM(p.signedMinor) FROM entry e JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId
                WHERE e.fundId = f.id AND a.kind IN ('INCOME','EXPENSE')), 0) END AS balanceMinor
        FROM fund f WHERE :id IS NULL OR f.id = :id ORDER BY f.archived, f.createdAt""")
    fun observe(id: String? = null): Flow<List<FundBalance>>
    @Transaction
    @Query("""SELECT f.id, f.name, f.kind, f.targetMinor, f.archived, CASE WHEN f.kind = 'HELD'
          THEN COALESCE((SELECT -SUM(p.signedMinor) FROM posting p WHERE p.accountId = 'held:' || f.id), 0)
          ELSE COALESCE((SELECT SUM(x.amountMinor) FROM fund_allocation x WHERE x.fundId = f.id), 0)
            - COALESCE((SELECT SUM(p.signedMinor) FROM entry e JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId
                WHERE e.fundId = f.id AND a.kind IN ('INCOME','EXPENSE')), 0) END AS balanceMinor
        FROM fund f WHERE :id IS NULL OR f.id = :id""")
    suspend fun load(id: String? = null): List<FundBalance>

    @Query("SELECT COALESCE(SUM(p.signedMinor), 0) FROM posting p JOIN account a ON a.id = p.accountId WHERE a.kind IN ('CASH','BANK','DIGITAL_WALLET')")
    suspend fun liquid(): Long
    @Query("SELECT * FROM fund_allocation WHERE fundId = :id ORDER BY createdAt DESC") fun allocations(id: String): Flow<List<FundAllocationEntity>>
    @Query("SELECT EXISTS(SELECT 1 FROM fund_allocation WHERE id = :id OR moveId = :id)") suspend fun hasAllocation(id: String): Boolean
    @Insert suspend fun addFund(f: FundEntity)
    @Insert suspend fun addAllocations(rows: List<FundAllocationEntity>)
    @Query("UPDATE fund SET name = :name, targetMinor = :target WHERE id = :id") suspend fun edit(id: String, name: String, target: Long?)
    @Query("UPDATE account SET name = :name WHERE id = 'held:' || :id") suspend fun renameAccount(id: String, name: String)
    @Query("UPDATE fund SET archived = :archived WHERE id = :id") suspend fun setArchived(id: String, archived: Boolean)

    @Query("SELECT * FROM plan_setting WHERE id = 1") fun plan(): Flow<PlanSettingEntity?>
    @Upsert suspend fun savePlan(p: PlanSettingEntity)

    @Query("SELECT * FROM fund") suspend fun allFunds(): List<FundEntity>
    @Query("SELECT * FROM fund_allocation") suspend fun allAllocations(): List<FundAllocationEntity>
    @Query("SELECT * FROM plan_setting") suspend fun allPlans(): List<PlanSettingEntity>
    @Insert suspend fun putFunds(rows: List<FundEntity>)
    @Insert suspend fun putPlans(rows: List<PlanSettingEntity>)
    @Query("DELETE FROM fund_allocation") suspend fun clearAllocations()
    @Query("DELETE FROM fund") suspend fun clearFunds()
    @Query("DELETE FROM plan_setting") suspend fun clearPlans()
}
