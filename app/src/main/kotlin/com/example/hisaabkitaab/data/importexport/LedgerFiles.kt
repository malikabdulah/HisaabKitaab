package com.example.hisaabkitaab.data.importexport

import androidx.room.withTransaction
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.core.security.BackupCrypto
import com.example.hisaabkitaab.core.security.BackupException
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.ledger.AccountKind
import com.example.hisaabkitaab.domain.ledger.PostingFactory
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.time.LocalDate

@Serializable
data class BackupContents(
    val schema: Int, val createdAt: Long, val accounts: List<AccountEntity>, val categories: List<CategoryEntity>,
    val entries: List<EntryEntity>, val postings: List<PostingEntity>, val budgets: List<BudgetEntity>,
    val reconciliations: List<ReconciliationEntity> = emptyList(),
    val funds: List<FundEntity> = emptyList(), val allocations: List<FundAllocationEntity> = emptyList(), val plans: List<PlanSettingEntity> = emptyList(),
    val recurring: List<RecurringEntity> = emptyList(), val occurrences: List<OccurrenceEntity> = emptyList(),
    val rules: List<RuleEntity> = emptyList(),
    val groups: List<EventGroupEntity> = emptyList(), val links: List<EventLinkEntity> = emptyList(), val closes: List<PeriodCloseEntity> = emptyList(),
    val brokerPlans: List<BrokerPlanEntity> = emptyList(), val brokerValues: List<BrokerValueEntity> = emptyList(), val debtTerms: List<DebtTermsEntity> = emptyList(), val debtPayments: List<DebtPaymentEntity> = emptyList(),
)

class InvalidBackupContents : Exception()

class LedgerFiles(private val db: AppDatabase, private val now: () -> Long = System::currentTimeMillis) {
    private val dao = db.data()

    /** One row per effective entry. Reversed entries are left out, so totals can be summed directly. */
    suspend fun exportCsv(): String {
        val out = StringBuilder("entry_id,event_id,version,date,type,title,category,from_account,to_account,amount,currency,income,personal_spending,liquid_change,notes,source,people,fund,event\r\n")
        dao.exportPostings().groupBy { it.entryId }.values.forEach { ps ->
            val e = ps.first()
            val own = ps.filter { it.kind.isUserAccount }
            fun sum(f: (ExportPosting) -> Boolean) = ps.filter(f).sumOf { it.signedMinor }
            out.append(listOf(
                Csv.text(e.entryId), Csv.text(e.logicalEventId), "${e.version}", LocalDate.ofEpochDay(e.epochDay).toString(), e.type.name, Csv.text(e.title),
                Csv.text(ps.firstNotNullOfOrNull { it.categoryName }.orEmpty()),
                Csv.text(own.firstOrNull { it.signedMinor < 0 }?.accountName.orEmpty()), Csv.text(own.firstOrNull { it.signedMinor > 0 }?.accountName.orEmpty()),
                Csv.amount(sum { it.signedMinor > 0 }), e.currency, Csv.amount(-sum { it.kind == AccountKind.INCOME }),
                Csv.amount(sum { it.kind == AccountKind.EXPENSE }), Csv.amount(sum { it.kind.isLiquid }), Csv.text(e.notes), Csv.text(e.source),
                Csv.text(ps.filter { it.kind == AccountKind.RECEIVABLE || it.kind == AccountKind.PAYABLE }.map { it.accountName }.distinct().joinToString("; ")),
                Csv.text(e.fundName ?: ps.find { it.kind == AccountKind.CUSTODIAL }?.accountName.orEmpty()), Csv.text(e.eventName.orEmpty()),
            ).joinToString(",")).append("\r\n")
        }
        return out.toString()
    }

    suspend fun backup(passphrase: CharArray): ByteArray {
        val contents = db.withTransaction {
            BackupContents(SCHEMA, now(), dao.allAccounts(), dao.allCategories(), dao.allEntries(), dao.allPostings(), dao.allBudgets(), db.manage().allReconciliations(),
                db.funds().allFunds(), db.funds().allAllocations(), db.funds().allPlans(), db.recurring().allItems(), db.recurring().allOccurrences(), db.rules().all(),
                db.events().allGroups(), db.events().allLinks(), db.events().allCloses(),
                db.extras().allPlans(), db.extras().allValues(), db.extras().allTerms(), db.extras().allPayments())
        }
        return BackupCrypto.encrypt(Json.encodeToString(contents).toByteArray(), passphrase)
    }

    /** Decrypts and fully validates without touching the current ledger. */
    fun read(data: ByteArray, passphrase: CharArray): BackupContents {
        val text = BackupCrypto.decrypt(data, passphrase).decodeToString()
        val c = try { Json.decodeFromString<BackupContents>(text) } catch (e: SerializationException) { throw InvalidBackupContents() }
            catch (e: IllegalArgumentException) { throw InvalidBackupContents() }
        if (c.schema !in 2..SCHEMA) throw BackupException(BackupException.Reason.UNSUPPORTED_VERSION)
        validate(c)
        return c
    }

    /** Replaces everything in one transaction; any failure leaves the current records untouched. */
    suspend fun restore(c: BackupContents) {
        validate(c)
        db.withTransaction {
            db.extras().run { clearPlans(); clearValues(); clearTerms(); clearPayments() }
            db.recurring().clear(); db.rules().clear(); db.events().run { clearGroups(); clearCloses() }
            db.funds().run { clearAllocations(); clearFunds(); clearPlans() }
            db.manage().clearReconciliations(); dao.clearPostings(); dao.clearReversals(); dao.clearEntries(); dao.clearBudgets()
            dao.clearChildCategories(); dao.clearCategories(); dao.clearAccounts()
            dao.putAccounts(c.accounts)
            dao.putCategories(c.categories.sortedBy { it.parentId != null })
            dao.putEntries(c.entries.sortedBy { it.reversesId != null })
            dao.putPostings(c.postings); dao.putBudgets(c.budgets)
            db.manage().putReconciliations(c.reconciliations)
            db.funds().run { putFunds(c.funds); addAllocations(c.allocations); putPlans(c.plans) }
            db.recurring().run { putItems(c.recurring); putOccurrences(c.occurrences) }
            db.rules().put(c.rules)
            db.extras().run { putPlans(c.brokerPlans); putValues(c.brokerValues); putTerms(c.debtTerms); putPayments(c.debtPayments) }
            db.events().run { putGroups(c.groups); putLinks(c.links); putCloses(c.closes) }
        }
    }

    private fun validate(c: BackupContents) {
        fun need(ok: Boolean) { if (!ok) throw InvalidBackupContents() }
        // A date far outside normal use crashes date maths; absurd text and bad currencies mean tampering.
        fun day(d: Long) = need(d in DAY_MIN..DAY_MAX)
        fun ms(t: Long) = need(t in 0..MS_MAX)
        fun text(s: String, max: Int = 100) = need(s.length <= max)
        c.accounts.forEach { text(it.name); need(it.name.isNotBlank()); need(runCatching { java.util.Currency.getInstance(it.currency) }.isSuccess); it.maskedIdentifier?.let { m -> text(m, 40) }; ms(it.createdAt) }
        c.categories.forEach { text(it.name); need(it.name.isNotBlank()) }
        c.entries.forEach { text(it.title, 200); text(it.notes, 4000); text(it.source, 100); text(it.idempotencyKey, 5000); day(it.epochDay); ms(it.createdAt); it.occurredAt?.let(::ms) }
        c.funds.forEach { text(it.name); need(it.name.isNotBlank()); ms(it.createdAt); it.targetMinor?.let { t -> need(t in 1..Money.MAX_MINOR) } }
        c.allocations.forEach { need(it.amountMinor in -Money.MAX_MINOR..Money.MAX_MINOR); day(it.epochDay); ms(it.createdAt) }
        c.groups.forEach { text(it.name); need(it.name.isNotBlank()); it.startDay?.let(::day); it.endDay?.let(::day); ms(it.createdAt) }
        c.recurring.forEach { text(it.title); need(it.title.isNotBlank()); day(it.anchorDay); day(it.activeFrom); it.remindDaysBefore?.let { n -> need(n in 0..3650) } }
        c.occurrences.forEach { day(it.dueDay) }
        c.reconciliations.forEach { day(it.epochDay); ms(it.createdAt); need(it.balanceMinor in -Money.MAX_MINOR..Money.MAX_MINOR) }
        c.closes.forEach { day(it.startDay); day(it.endDay); ms(it.closedAt); need(it.version > 0) }
        c.rules.forEach { it.merchant?.let { m -> text(m, 5000) }; it.title?.let { t -> text(t, 120) }; it.accountHint?.let { h -> text(h, 40) } }
        c.plans.forEach { need(it.id == 1); it.lastDay?.let(::day) }
        val accounts = c.accounts.associateBy { it.id }
        val categories = c.categories.associateBy { it.id }
        val entries = c.entries.associateBy { it.id }
        need(accounts.size == c.accounts.size && categories.size == c.categories.size && entries.size == c.entries.size)
        // Posting depends on the built-in accounts, so a backup without them is not usable.
        c.accounts.filter { it.kind.isUserAccount }.map { it.currency }.plus("PKR").distinct().forEach { currency ->
            listOf(PostingFactory.incomeAccount(currency), PostingFactory.expenseAccount(currency), PostingFactory.equityAccount(currency))
                .forEach { need(accounts[it.id]?.kind == it.kind && accounts[it.id]?.currency == currency) }
        }
        need(c.entries.map { it.idempotencyKey }.toSet().size == c.entries.size)
        val drafts = c.entries.mapNotNull { it.sourceDraftId }; need(drafts.toSet().size == drafts.size)
        c.categories.forEach { x -> need(x.parentId == null || categories[x.parentId]?.let { it.parentId == null } == true) }
        val byEntry = c.postings.groupBy { it.entryId }
        need(byEntry.keys == entries.keys)
        byEntry.values.forEach { ps ->
            need(ps.size >= 2 && ps.all { it.signedMinor != 0L && it.signedMinor in -Money.MAX_MINOR..Money.MAX_MINOR && it.accountId in accounts })
            need(ps.sumOf { it.signedMinor } == 0L && ps.map { accounts.getValue(it.accountId).currency }.toSet().size == 1)
            need(ps.all { it.categoryId == null || it.categoryId in categories })
            need(ps.map { it.position }.toSet().size == ps.size)
        }
        val events = c.entries.map { it.logicalEventId }.toSet()
        need(c.entries.all { it.refundOfEvent == null || it.refundOfEvent in events })
        val balances = c.postings.groupBy { it.accountId }.mapValues { (_, p) -> p.sumOf { it.signedMinor } }
        c.accounts.forEach { a ->
            val v = balances[a.id] ?: 0
            need(when (a.kind) { AccountKind.RECEIVABLE -> v >= 0; AccountKind.PAYABLE, AccountKind.CUSTODIAL -> v <= 0; else -> true })
        }
        val funds = c.funds.associateBy { it.id }
        need(funds.size == c.funds.size && c.allocations.map { it.id }.toSet().size == c.allocations.size && c.plans.size <= 1)
        need(c.funds.all { it.kind != FundKind.HELD || accounts[FundBalance.heldAccount(it.id)]?.kind == AccountKind.CUSTODIAL })
        need(c.plans.all { it.extraReserveMinor in 0..Money.MAX_MINOR })
        need(c.allocations.all { funds[it.fundId]?.kind == FundKind.PERSONAL } && c.entries.all { it.fundId == null || funds[it.fundId]?.kind == FundKind.PERSONAL })
        val regular = c.recurring.associateBy { it.id }
        need(regular.size == c.recurring.size && c.recurring.all { r -> r.amountMinor in 1..Money.MAX_MINOR && r.every in 1..99 && r.categoryId in categories &&
            (r.accountId == null || accounts[r.accountId]?.kind?.isUserAccount == true) && (r.fundId == null || funds[r.fundId]?.kind == FundKind.PERSONAL) })
        val linked = c.occurrences.mapNotNull { it.eventId }
        need(c.occurrences.map { it.recurringId to it.dueDay }.toSet().size == c.occurrences.size && linked.toSet().size == linked.size)
        need(c.occurrences.all { it.recurringId in regular && (it.eventId == null || it.eventId in events) })
        need(c.rules.map { it.id }.toSet().size == c.rules.size && c.rules.all { r -> r.isUsable && (r.categoryId == null || r.categoryId in categories) &&
            (r.accountId == null || accounts[r.accountId]?.kind?.isUserAccount == true) && (r.fundId == null || funds[r.fundId]?.kind == FundKind.PERSONAL) })
        val groups = c.groups.map { it.id }.toSet()
        need(groups.size == c.groups.size && c.links.map { it.logicalEventId }.toSet().size == c.links.size && c.links.all { it.groupId in groups && it.logicalEventId in events })
        need(c.closes.map { Triple(it.startDay, it.endDay, it.version) }.toSet().size == c.closes.size && c.closes.all { it.startDay < it.endDay })
        need(c.brokerPlans.all { accounts[it.accountId]?.kind == AccountKind.BROKER && it.monthlyTargetMinor in 0..Money.MAX_MINOR } && c.brokerPlans.map { it.accountId }.toSet().size == c.brokerPlans.size)
        need(c.brokerValues.all { v -> day(v.epochDay); ms(v.createdAt); accounts[v.accountId]?.kind == AccountKind.BROKER && v.valueMinor in 0..Money.MAX_MINOR && v.cashMinor in 0..Money.MAX_MINOR } && c.brokerValues.map { it.id }.toSet().size == c.brokerValues.size)
        need(c.debtTerms.all { t -> t.dueDay?.let(::day); t.eventId in events && t.everyMonths in 1..120 && (t.installmentMinor == null || t.installmentMinor in 1..Money.MAX_MINOR) } && c.debtTerms.map { it.eventId }.toSet().size == c.debtTerms.size)
        need(c.debtPayments.all { it.paymentEventId in events && it.debtEventId in events } && c.debtPayments.map { it.paymentEventId }.toSet().size == c.debtPayments.size)
        need(c.accounts.all { it.kind != AccountKind.TRANSIT || (balances[it.id] ?: 0) >= 0 })
        val tagged = c.entries.filter { it.fundId != null }.groupBy { it.fundId }
        c.funds.filter { it.kind == FundKind.PERSONAL }.forEach { f ->
            val used = tagged[f.id].orEmpty().flatMap { byEntry.getValue(it.id) }.filter { accounts.getValue(it.accountId).kind.let { k -> k == AccountKind.INCOME || k == AccountKind.EXPENSE } }.sumOf { it.signedMinor }
            need(c.allocations.filter { it.fundId == f.id }.sumOf { it.amountMinor } - used >= 0)
        }
        val reversals = c.entries.filter { it.reversesId != null }
        need(reversals.map { it.reversesId }.toSet().size == reversals.size)
        reversals.forEach { r ->
            val original = entries[r.reversesId]
            need(original != null && original.reversesId == null)
            fun net(id: String, sign: Long) = byEntry.getValue(id).map { Triple(it.accountId, it.categoryId, sign * it.signedMinor) }
                .sortedBy { it.toString() }
            need(net(r.id, -1) == net(original!!.id, 1) && r.epochDay == original.epochDay)
        }
        need(c.reconciliations.map { it.id }.toSet().size == c.reconciliations.size && c.reconciliations.all { it.id > 0 && accounts[it.accountId]?.kind?.isUserAccount == true })
        c.budgets.forEach { need(it.limitMinor in 1..Money.MAX_MINOR && (it.scope == BudgetEntity.OVERALL || it.scope in categories)) }
    }

    private companion object {
        /* 2 had no reconciliations; 3 no refund links; 4 no funds; 5 no regular items; 6 no rules; 7 no events or closes; 8 no brokers or loan terms. */
        const val SCHEMA = 9
        private val DAY_MIN = java.time.LocalDate.of(1900, 1, 1).toEpochDay()
        private val DAY_MAX = java.time.LocalDate.of(2200, 1, 1).toEpochDay()
        private val MS_MAX = DAY_MAX * 86_400_000L
    }
}
