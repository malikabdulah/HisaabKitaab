package com.example.hisaabkitaab.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** A shrunken picture of a receipt. It lives inside the encrypted database, so it is as private as the entry it belongs to. */
@Entity(tableName = "receipt")
class ReceiptEntity(@PrimaryKey val logicalEventId: String, @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val image: ByteArray, val createdAt: Long)

/** How much the user means to send to a broker each month. */
@Entity(tableName = "broker_plan")
@Serializable
data class BrokerPlanEntity(@PrimaryKey val accountId: String, val monthlyTargetMinor: Long)

/** What a broker account was worth on a day. [cashMinor] waits there uninvested, and [includesCash] says whether [valueMinor] already has it. */
@Entity(tableName = "broker_value", foreignKeys = [ForeignKey(AccountEntity::class, ["id"], ["accountId"], onDelete = ForeignKey.RESTRICT)], indices = [Index("accountId")])
@Serializable
data class BrokerValueEntity(@PrimaryKey val id: String, val accountId: String, val epochDay: Long, val valueMinor: Long, @ColumnInfo(defaultValue = "0") val cashMinor: Long, val includesCash: Boolean, val createdAt: Long)

/** Terms agreed for one loan. The amount and what is left always come from the ledger. */
@Entity(tableName = "debt_terms")
@Serializable
data class DebtTermsEntity(@PrimaryKey val eventId: String, val dueDay: Long? = null, val installmentMinor: Long? = null, val everyMonths: Int = 1)

/** Ties a repayment or a write-off to one loan. Without this it settles the person's oldest loan first. */
@Entity(tableName = "debt_payment", indices = [Index("debtEventId")])
@Serializable
data class DebtPaymentEntity(@PrimaryKey val paymentEventId: String, val debtEventId: String)

data class BrokerAccount(val id: String, val name: String, val archived: Boolean, val cashMinor: Long, val transitMinor: Long, val monthMinor: Long, val targetMinor: Long)
/** A loan or a repayment with one person. [signedMinor] is above zero when it raises what is owed. */
data class DebtRow(val entryId: String, val eventId: String, val type: com.example.hisaabkitaab.domain.ledger.EntryType, val epochDay: Long, val createdAt: Long, val title: String, val signedMinor: Long, val mine: Boolean)

@Dao
interface ExtrasDao {
    @Upsert suspend fun setReceipt(r: ReceiptEntity)
    @Query("SELECT * FROM receipt WHERE logicalEventId = :event") suspend fun receipt(event: String): ReceiptEntity?
    @Query("DELETE FROM receipt WHERE logicalEventId = :event") suspend fun removeReceipt(event: String)
    @Query("SELECT logicalEventId FROM receipt") fun receipts(): Flow<List<String>>
    /** Pictures of entries that no longer exist, such as after restoring an older backup. */
    @Query("DELETE FROM receipt WHERE logicalEventId NOT IN (SELECT logicalEventId FROM entry)") suspend fun dropOrphans()

    @Query("""SELECT a.id, a.name, a.archived, COALESCE((SELECT SUM(p.signedMinor) FROM posting p WHERE p.accountId = a.id), 0) AS cashMinor,
          COALESCE((SELECT SUM(p.signedMinor) FROM posting p WHERE p.accountId = 'transit:' || a.id), 0) AS transitMinor,
          COALESCE((SELECT SUM(p.signedMinor) FROM posting p JOIN entry e ON e.id = p.entryId WHERE e.type = 'TRANSFER' AND e.epochDay >= :from AND e.epochDay < :to AND p.accountId IN (a.id, 'transit:' || a.id)), 0) AS monthMinor,
          COALESCE((SELECT monthlyTargetMinor FROM broker_plan b WHERE b.accountId = a.id), 0) AS targetMinor
        FROM account a WHERE a.kind = 'BROKER' ORDER BY a.archived, a.createdAt""")
    fun brokers(from: Long, to: Long): Flow<List<BrokerAccount>>
    @Upsert suspend fun setBrokerPlan(p: BrokerPlanEntity)
    @Upsert suspend fun setValue(v: BrokerValueEntity)
    @Query("DELETE FROM broker_value WHERE id = :id") suspend fun removeValue(id: String)
    @Query("SELECT * FROM broker_value ORDER BY epochDay DESC, createdAt DESC") fun values(): Flow<List<BrokerValueEntity>>
    /** Deposits sent but not confirmed. Each is matched to its arrival by the note the arrival carries. */
    @Query("""SELECT e.id AS entryId, e.logicalEventId AS eventId, e.type AS type, e.epochDay AS epochDay, e.createdAt AS createdAt, e.title AS title, p.signedMinor AS signedMinor, 1 AS mine
        FROM entry e JOIN posting p ON p.entryId = e.id WHERE p.accountId = 'transit:' || :account AND p.signedMinor > 0 AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id)
          AND NOT EXISTS (SELECT 1 FROM entry c WHERE c.source = 'broker:' || e.logicalEventId AND c.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = c.id))
        ORDER BY e.epochDay""")
    fun inTransit(account: String): Flow<List<DebtRow>>

    @Query("""SELECT e.id AS entryId, e.logicalEventId AS eventId, e.type AS type, e.epochDay AS epochDay, e.createdAt AS createdAt,
          CASE WHEN e.title != '' THEN e.title ELSE COALESCE((SELECT c.name FROM posting q JOIN category c ON c.id = q.categoryId WHERE q.entryId = e.id LIMIT 1), '') END AS title,
          CASE WHEN a.kind = 'PAYABLE' THEN -p.signedMinor ELSE p.signedMinor END AS signedMinor, a.kind = 'RECEIVABLE' AS mine
        FROM entry e JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId
        WHERE a.id IN ('recv:' || :person, 'pay:' || :person) AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id) ORDER BY e.epochDay, e.createdAt""")
    fun debts(person: String): Flow<List<DebtRow>>
    /** What a deposit put on its way, or null once it was undone. */
    @Query("""SELECT p.signedMinor FROM entry e JOIN posting p ON p.entryId = e.id WHERE e.logicalEventId = :event AND p.accountId LIKE 'transit:%' AND p.signedMinor > 0 AND e.reversesId IS NULL
        AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id) LIMIT 1""")
    suspend fun sentAmount(event: String): Long?
    @Query("SELECT * FROM debt_terms") fun terms(): Flow<List<DebtTermsEntity>>
    @Query("SELECT * FROM debt_payment") fun payments(): Flow<List<DebtPaymentEntity>>
    @Upsert suspend fun setTerms(t: DebtTermsEntity)
    @Upsert suspend fun setPayment(p: DebtPaymentEntity)

    @Query("SELECT * FROM broker_plan") suspend fun allPlans(): List<BrokerPlanEntity>
    @Query("SELECT * FROM broker_value") suspend fun allValues(): List<BrokerValueEntity>
    @Query("SELECT * FROM debt_terms") suspend fun allTerms(): List<DebtTermsEntity>
    @Query("SELECT * FROM debt_payment") suspend fun allPayments(): List<DebtPaymentEntity>
    @Insert suspend fun putPlans(l: List<BrokerPlanEntity>)
    @Insert suspend fun putValues(l: List<BrokerValueEntity>)
    @Insert suspend fun putTerms(l: List<DebtTermsEntity>)
    @Insert suspend fun putPayments(l: List<DebtPaymentEntity>)
    @Query("DELETE FROM broker_plan") suspend fun clearPlans()
    @Query("DELETE FROM broker_value") suspend fun clearValues()
    @Query("DELETE FROM debt_terms") suspend fun clearTerms()
    @Query("DELETE FROM debt_payment") suspend fun clearPayments()
}
