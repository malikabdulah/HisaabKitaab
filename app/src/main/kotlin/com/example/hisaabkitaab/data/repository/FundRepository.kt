package com.example.hisaabkitaab.data.repository

import androidx.room.withTransaction
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.ledger.AccountKind
import java.time.LocalDate
import java.util.UUID

enum class FundResult { OK, NOT_ENOUGH_FREE, NOT_ENOUGH_IN_FUND, INVALID }

/** Setting money aside. Real money only ever moves through [LedgerRepository]. */
class FundRepository(private val db: AppDatabase, private val now: () -> Long = System::currentTimeMillis) {
    private val dao = db.funds()

    suspend fun create(name: String, kind: FundKind, target: Long?, currency: String = "PKR"): String = db.withTransaction {
        val id = UUID.randomUUID().toString()
        dao.addFund(FundEntity(id, name.trim(), kind, target, createdAt = now()))
        if (kind == FundKind.HELD) db.ledger().insertAccount(AccountEntity(FundBalance.heldAccount(id), name.trim(), AccountKind.CUSTODIAL, currency, createdAt = now()))
        id
    }
    suspend fun edit(id: String, name: String, target: Long?) = db.withTransaction { dao.edit(id, name.trim(), target); dao.renameAccount(id, name.trim()) }

    /** Only empty funds can be archived, so set-aside money can never disappear from view. */
    suspend fun setArchived(id: String, archived: Boolean): FundResult = db.withTransaction {
        val f = dao.load(id).singleOrNull() ?: return@withTransaction FundResult.INVALID
        if (archived && f.balanceMinor != 0L) return@withTransaction FundResult.INVALID
        dao.setArchived(id, archived); FundResult.OK
    }

    /** Positive sets aside, negative releases. The same rupee can never be set aside twice. [key] makes retries safe. */
    suspend fun allocate(id: String, amount: Long, key: String, day: LocalDate = LocalDate.now()): FundResult = db.withTransaction {
        if (dao.hasAllocation(key)) return@withTransaction FundResult.OK
        val all = dao.load()
        val f = all.find { it.id == id }
        if (f == null || f.archived || f.kind != FundKind.PERSONAL || amount == 0L) return@withTransaction FundResult.INVALID
        if (amount > 0 && amount > dao.liquid() - all.sumOf { it.balanceMinor }) return@withTransaction FundResult.NOT_ENOUGH_FREE
        if (amount < 0 && -amount > f.balanceMinor) return@withTransaction FundResult.NOT_ENOUGH_IN_FUND
        dao.addAllocations(listOf(FundAllocationEntity(key, id, amount, day.toEpochDay(), createdAt = now())))
        FundResult.OK
    }

    suspend fun move(from: String, to: String, amount: Long, key: String, day: LocalDate = LocalDate.now()): FundResult = db.withTransaction {
        if (dao.hasAllocation(key)) return@withTransaction FundResult.OK
        val funds = dao.load().filter { it.kind == FundKind.PERSONAL && !it.archived }.associateBy { it.id }
        val source = funds[from]
        if (source == null || to !in funds || from == to || amount <= 0) return@withTransaction FundResult.INVALID
        if (amount > source.balanceMinor) return@withTransaction FundResult.NOT_ENOUGH_IN_FUND
        fun row(fund: String, v: Long) = FundAllocationEntity(UUID.randomUUID().toString(), fund, v, day.toEpochDay(), key, now())
        dao.addAllocations(listOf(row(from, -amount), row(to, amount)))
        FundResult.OK
    }
}
