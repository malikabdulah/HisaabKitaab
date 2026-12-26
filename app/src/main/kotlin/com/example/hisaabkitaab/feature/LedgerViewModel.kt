package com.example.hisaabkitaab.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.hisaabkitaab.app.LedgerServices
import com.example.hisaabkitaab.app.UiPrefs
import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.budget.PlanInputs
import com.example.hisaabkitaab.domain.budget.SpendingPlanner
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.domain.recurring.PastEntry
import com.example.hisaabkitaab.domain.recurring.RecurrenceDetector
import com.example.hisaabkitaab.domain.recurring.Suggestion
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID

data class ActivityFilter(
    val query: String = "", val type: AddType? = null, val accountId: String? = null, val categoryId: String? = null,
    val from: Long? = null, val to: Long? = null, val min: Long? = null, val max: Long? = null, val limit: Int = 200, val people: Boolean = false,
) {
    fun types() = when (type) {
        null -> if (!people) EntryType.entries.toList() else listOf(EntryType.REFUND, EntryType.SHARED_EXPENSE, EntryType.PAID_FOR_USER, EntryType.LEND,
            EntryType.LOAN_REPAID_TO_USER, EntryType.BORROW, EntryType.REPAY_BORROWED, EntryType.CUSTODIAL_RECEIPT, EntryType.CUSTODIAL_SPEND)
        AddType.EXPENSE -> listOf(EntryType.EXPENSE, EntryType.SHARED_EXPENSE, EntryType.PAID_FOR_USER); AddType.INCOME -> listOf(EntryType.INCOME)
        AddType.TRANSFER -> listOf(EntryType.TRANSFER, EntryType.CARD_PAYMENT)
    }
    val extraCount get() = listOf(accountId, categoryId, from ?: to, min ?: max).count { it != null }
}

data class Overview(
    val period: Period, val accounts: List<AccountBalance>, val totals: PeriodTotals,
    val categories: List<CategoryTotal>, val recent: List<ActivityRow>,
) {
    val liquid = accounts.filter { it.kind.isLiquid }.sumOf { it.balanceMinor }
    val owed = accounts.filter { it.kind == AccountKind.CREDIT_CARD }.sumOf { -it.balanceMinor }
}

/** [accountId] is the account it seems to be about; [sure] when a recorded payment says so. */
data class ReportedBalance(val draft: CaptureDraftEntity, val accountId: String?, val sure: Boolean)

data class AddForm(
    val type: AddType, val amountMinor: Long, val accountId: String, val toAccountId: String?,
    val categoryId: String?, val title: String, val date: LocalDate, val key: String = UUID.randomUUID().toString(), val draftId: String? = null,
    val notes: String = "", val feeMinor: Long = 0, val feeCategoryId: String? = null, val editingId: String? = null, val fund: FundBalance? = null, val due: DueItem? = null,
    /** Rules to remember, saved only if the entry itself is saved. */
    val learn: List<RuleEntity> = emptyList(),
    val eventLink: EventLink? = null,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class LedgerViewModel(private val services: LedgerServices, private val prefs: UiPrefs, private val onScheduleChanged: suspend () -> Unit = {}) : ViewModel() {
    private val repo = services.ledger
    private val dao = services.db.ledger()
    val period = MutableStateFlow(Period.monthly(LocalDate.now(), prefs.startDay.value))
    val filter = MutableStateFlow(ActivityFilter())
    init { viewModelScope.launch { prefs.startDay.drop(1).collect { period.value = Period.monthly(LocalDate.now(), it) } } }

    private val today = MutableStateFlow(LocalDate.now())
    val months: StateFlow<List<Period>> = combine(dao.activeDays(), prefs.startDay, today) { d, first, now -> Period.withRecords(d.map(LocalDate::ofEpochDay), now, first) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, listOf(period.value))
    // A month whose last transaction was removed is no longer there to look at.
    init { viewModelScope.launch { months.collect { if (period.value !in it) period.value = Period.monthly(today.value, prefs.startDay.value) } } }

    fun showToday() { period.value = Period.monthly(LocalDate.now(), prefs.startDay.value) }

    /** Called when the app comes back, so one left open overnight does not stay in last month. */
    fun refreshToday(now: LocalDate = LocalDate.now()) {
        if (now == today.value) return
        val was = Period.monthly(today.value, prefs.startDay.value); today.value = now
        if (period.value == was) period.value = Period.monthly(now, prefs.startDay.value)
    }

    val overview: StateFlow<Overview?> = period.flatMapLatest { p ->
        val s = p.start.toEpochDay(); val e = p.endExclusive.toEpochDay()
        combine(dao.balances(), dao.periodTotals(s, e), dao.spendingByCategory(s, e), if (LocalDate.now() in p) dao.activity("", 6) else dao.activity("", 6, from = s, to = e - 1)) { a, t, c, r -> Overview(p, a, t, c, r) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** What stands on the scale: every entry that counts towards the month on screen, with the month it belongs to. */
    val weights: StateFlow<Pair<Period, List<EntryWeight>>?> = period.flatMapLatest { p -> dao.weights(p.start.toEpochDay(), p.endExclusive.toEpochDay()).map { p to it } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    /** The six months before the one on screen, to say what is usual. */
    val earlier: StateFlow<List<EntryWeight>> = period.flatMapLatest { p -> dao.weights(p.start.minusMonths(6).toEpochDay(), p.start.toEpochDay()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val paidRegular: StateFlow<List<PaidRegular>> = services.db.recurring().paid().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** The month before the one on screen, for comparison. Null when nothing was recorded in it. */
    val before: StateFlow<Pair<Period, PeriodTotals>?> = combine(period, months, prefs.startDay) { p, all, first -> Period.monthly(p.start.minusDays(1), first).takeIf { b -> all.any { it.start == b.start } } }
        .flatMapLatest { b -> if (b == null) flowOf(null) else dao.periodTotals(b.start.toEpochDay(), b.endExclusive.toEpochDay()).map { b to it } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The entries that can add to one side of [p]. Transfers are included because their fees are spending. */
    fun sideActivity(p: Period) = dao.activity("", 2_000, from = p.start.toEpochDay(), to = p.endExclusive.toEpochDay() - 1)

    /** Up to six months, starting no earlier than the first record: up to now when that includes the month on screen, otherwise up to that month. */
    val trend: StateFlow<List<MonthBar>> = combine(period, prefs.startDay, months) { p, first, all -> Triple(p, first, all) }.flatMapLatest { (p, first, all) ->
        val now = Period.monthly(LocalDate.now(), first)
        val last = if (p.start <= now.start && p.start > now.start.minusMonths(6)) now else p
        val months = (5L downTo 0L).map { Period.monthly(last.start.minusMonths(it), first) }.filter { it.start >= minOf(all.first().start, last.start) }
        combine(months.map { m -> dao.periodTotals(m.start.toEpochDay(), m.endExclusive.toEpochDay()) }) { t -> months.zip(t.toList()) { m, x -> MonthBar(m, x.income, x.spending) } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activity: StateFlow<List<ActivityRow>?> = filter.debounce { if (it.query.isEmpty()) 0L else 200L }
        .flatMapLatest { f -> dao.activity(f.query.trim(), f.limit, f.types(), f.accountId, f.categoryId, f.from, f.to, f.min, f.max) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val categories: StateFlow<List<CategoryEntity>> =
        dao.categories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val budgets: StateFlow<List<BudgetProgress>> = period.flatMapLatest { services.db.data().budgets(it.start.toEpochDay(), it.endExclusive.toEpochDay()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val drafts: StateFlow<List<CaptureDraftEntity>?> = services.capture.pending.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun ignoreDraft(id: String) = viewModelScope.launch { services.capture.ignore(id) }
    fun readAlert(text: String, done: (CaptureResult) -> Unit) = viewModelScope.launch {
        done(services.capture.ingest("paste", "", com.example.hisaabkitaab.domain.capture.SharedText.read(text, null).orEmpty(), System.currentTimeMillis(), Channel.SHARED))
    }
    private val anyChange = dao.balances() // Emits whenever an account or posting changes.
    val matches: StateFlow<Map<String, DraftMatch>> = combine(services.capture.pending, anyChange) { d, _ -> d }.mapLatest { services.capture.matches(it) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    fun linkDraft(id: String, entryId: String, done: (Boolean) -> Unit) = viewModelScope.launch { done(services.capture.link(id, entryId)) }
    fun mergeDraft(id: String, into: String, done: (Boolean) -> Unit) = viewModelScope.launch { done(services.capture.merge(id, into)) }
    fun unlinkDraft(id: String) = viewModelScope.launch { services.capture.unlink(id) }
    suspend fun linkedAlerts(event: String) = services.capture.linkedTo(event)
    fun confirmTransfer(outId: String, inId: String, from: String, to: String, done: (CommandResult) -> Unit) = viewModelScope.launch {
        done(guard { repo.confirmTransfer(outId, inId, repo.account(from) ?: return@guard CommandResult.NotFound, repo.account(to) ?: return@guard CommandResult.NotFound, "fees") }) }

    /** Balances the bank reported, one per account, once any payment in the same alert has been dealt with. */
    val reported: StateFlow<List<ReportedBalance>> = combine(services.capture.balances, anyChange, services.db.manage().latest()) { d, _, _ -> d }.mapLatest { all ->
        all.filter { it.balanceType != com.example.hisaabkitaab.domain.capture.BalanceType.AVAILABLE_CREDIT }.distinctBy { it.source to it.accountHint }
            .filter { it.status != DraftStatus.PENDING || it.kind == com.example.hisaabkitaab.domain.capture.AlertKind.BALANCE }.map { d ->
                val own = services.db.capture().accountOf(d.id, d.linkedTo); ReportedBalance(d, own ?: d.accountHint?.let { services.db.capture().usualAccount(d.source, it) }, own != null) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** Every reported balance that belongs to no account yet, so a new account can start from it. */
    val detected: StateFlow<List<ReportedBalance>> = combine(services.capture.balances, anyChange) { d, _ -> d }.mapLatest { all ->
        all.filter { it.balanceType != com.example.hisaabkitaab.domain.capture.BalanceType.AVAILABLE_CREDIT }.distinctBy { it.source to it.accountHint }
            .filter { d -> services.db.capture().accountOf(d.id, d.linkedTo) == null && d.accountHint?.let { services.db.capture().usualAccount(d.source, it) } == null }.map { ReportedBalance(it, null, false) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    suspend fun recordedAt(account: String, d: CaptureDraftEntity) = services.db.capture().balanceAt(account, d.epochDay, d.occurredAt ?: Long.MAX_VALUE)
    suspend fun couldExplain(account: String, signed: Long, day: Long) = services.db.capture().couldExplain(account, signed, day)
    suspend fun lastCheck(account: String) = services.db.manage().lastCheck(account)
    fun checks(account: String) = services.db.manage().checks(account)
    suspend fun alsoCovered(d: CaptureDraftEntity) = services.db.capture().alsoCovered(d.source, d.accountHint, d.receivedAt, d.id)
    fun checkReported(account: String, d: CaptureDraftEntity, signed: Long, reason: String?, key: String, done: (CommandResult) -> Unit) = viewModelScope.launch {
        done(guard { repo.account(account)?.let { repo.checkReported(it, LocalDate.ofEpochDay(d.epochDay), d.occurredAt ?: Long.MAX_VALUE, signed, reason, d.id, key) } ?: CommandResult.NotFound }) }
    fun openFromBalance(name: String, kind: AccountKind, d: CaptureDraftEntity, covered: Boolean, done: (CommandResult) -> Unit) = viewModelScope.launch { done(guard { repo.openFromBalance(name, kind, d.id, covered) }) }
    fun setBalanceAside(d: CaptureDraftEntity) = viewModelScope.launch { services.capture.setBalanceAside(d) }

    fun setBudget(scope: String, minor: Long) = viewModelScope.launch { services.db.data().setBudget(BudgetEntity(scope, minor, System.currentTimeMillis())) }
    fun removeBudget(scope: String) = viewModelScope.launch { services.db.data().removeBudget(scope) }


    val reconciliations: StateFlow<Map<String, ReconciliationState>> = services.db.manage().latest().map { l -> l.associateBy { it.accountId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val allCategories: StateFlow<List<CategoryEntity>> = services.db.manage().allCategories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun accountActivity(id: String) = dao.activity("", 200, accountId = id)
    suspend fun editable(id: String) = repo.editable(id)
    /** True when changing this entry would undo a reconciliation that is still valid. */
    suspend fun touchesReconciled(id: String) = services.db.manage().touchesReconciled(id)
    suspend fun balanceAsOf(id: String, day: LocalDate) = services.db.manage().balanceAsOf(id, day.toEpochDay())
    fun reconcile(id: String, day: LocalDate, balance: Long, reason: String?, key: String, done: (CommandResult) -> Unit) = viewModelScope.launch {
        done(guard { repo.account(id)?.let { repo.reconcile(it, day, balance, reason, key) } ?: CommandResult.NotFound })
    }
    val people: StateFlow<List<PersonBalance>> = services.db.people().people().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun personActivity(p: PersonBalance) = combine(dao.activity("", 200, accountId = p.receivableId), dao.activity("", 200, accountId = p.payableId)) { a, b ->
        (a + b).distinctBy { it.id }.sortedByDescending { it.epochDay } }
    val funds: StateFlow<List<FundBalance>> = services.db.funds().observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun fundActivity(f: FundBalance) = if (f.kind == FundKind.HELD) dao.activity("", 200, accountId = f.accountId) else dao.activity("", 200, fundId = f.id)
    fun fundAllocations(id: String) = services.db.funds().allocations(id)
    fun createFund(name: String, kind: FundKind, target: Long?) = viewModelScope.launch { services.funds.create(name, kind, target) }
    fun editFund(id: String, name: String, target: Long?) = viewModelScope.launch { services.funds.edit(id, name, target) }
    fun archiveFund(id: String, archived: Boolean) = viewModelScope.launch { services.funds.setArchived(id, archived) }
    fun allocateFund(id: String, amount: Long, key: String, done: (FundResult) -> Unit) = viewModelScope.launch { done(services.funds.allocate(id, amount, key)) }
    fun moveFund(from: String, to: String, amount: Long, key: String, done: (FundResult) -> Unit) = viewModelScope.launch { done(services.funds.move(from, to, amount, key)) }
    fun savePlan(p: PlanSettingEntity) = viewModelScope.launch { services.db.funds().savePlan(p) }

    val recurring: StateFlow<List<RecurringEntity>> = services.db.recurring().items().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val schedule = combine(services.db.recurring().items(), services.db.recurring().resolved()) { i, r -> i to r }
    val due: StateFlow<List<DueItem>> = schedule.map { (i, r) -> dueItems(i, r, LocalDate.now().plusDays(400)) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val suggestions: StateFlow<List<Suggestion>> = combine(services.db.recurring().history(LocalDate.now().minusDays(400).toEpochDay()), services.db.recurring().items()) { h, items ->
        val known = items.map { it.title.trim().lowercase() to it.income }.toSet()
        RecurrenceDetector.detect(h.map { PastEntry(it.title, it.income, it.categoryId, it.accountId, it.amountMinor, LocalDate.ofEpochDay(it.epochDay)) }, LocalDate.now())
            .filter { (it.latest.title.trim().lowercase() to it.latest.income) !in known }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val rules: StateFlow<List<RuleEntity>> = services.db.rules().rules().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val rulePreview = MutableStateFlow<RulePreview?>(null)
    val ruleUndo = MutableStateFlow<List<Recategorised>>(emptyList())
    fun saveRule(r: RuleEntity) = viewModelScope.launch { services.db.rules().save(r) }
    fun deleteRule(id: String) = viewModelScope.launch { services.db.rules().delete(id) }

    /** Updates the rule with the same conditions rather than adding one that would conflict with it. */
    private suspend fun learn(r: RuleEntity) {
        val same = services.db.rules().all().find { it.copy(id = r.id, createdAt = r.createdAt, enabled = true, categoryId = r.categoryId, accountId = r.accountId, fundId = r.fundId, title = r.title) == r }
        services.db.rules().save(if (same == null) r else same.copy(enabled = true, categoryId = r.categoryId ?: same.categoryId, accountId = r.accountId ?: same.accountId, title = r.title ?: same.title))
    }

    /** Only transactions for which this rule wins, so a more specific rule is never overridden. */
    fun previewRule(r: RuleEntity, nothing: () -> Unit) = viewModelScope.launch {
        val all = services.db.rules().all()
        val hits = services.db.rules().targets().filter { t -> t.categoryId != r.categoryId && RuleEngine.suggest(all, RuleInput(t.title, t.income, t.amountMinor)).by[RuleField.CATEGORY]?.id == r.id }
        if (hits.isEmpty()) nothing() else rulePreview.value = RulePreview(r, hits, hits.count { touchesReconciled(it.id) })
    }
    fun applyRule(p: RulePreview) = viewModelScope.launch {
        rulePreview.value = null
        ruleUndo.value = repo.recategorise(p.targets.associate { it.id to p.rule.categoryId!! }).orEmpty()
    }
    fun undoRule() = viewModelScope.launch { if (repo.recategorise(ruleUndo.value.associate { it.entryId to it.oldCategoryId }) != null) ruleUndo.value = emptyList() }

    val events: StateFlow<List<EventTotal>> = services.db.events().totals().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val eventLinks: StateFlow<Map<String, String>> = services.db.events().links().map { l -> l.associate { it.logicalEventId to it.groupId } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    fun eventCategories(id: String) = services.db.events().categories(id)
    fun eventActivity(id: String) = dao.activity("", 500, groupId = id)
    /** Spending within the event's dates, or the latest spending when it has none. */
    fun eventCandidates(e: EventTotal) = dao.activity("", 500, EVENT_TYPES, from = e.startDay, to = e.endDay)
    fun setEvent(logicalEventId: String, group: String?) = viewModelScope.launch { services.db.events().run { if (group == null) unlink(logicalEventId) else link(EventLinkEntity(logicalEventId, group)) } }
    fun saveEvent(id: String, name: String, start: Long?, end: Long?, old: EventTotal?) = viewModelScope.launch {
        services.db.events().save(EventGroupEntity(id, name.trim(), start, end, old?.archived ?: false, services.db.events().group(id)?.createdAt ?: System.currentTimeMillis())) }
    fun archiveEvent(id: String, archived: Boolean) = viewModelScope.launch { services.db.events().run { group(id)?.let { save(it.copy(archived = archived)) } } }
    fun deleteEvent(id: String) = viewModelScope.launch { services.db.events().delete(id) }

    val review: StateFlow<MonthReview?> = period.flatMapLatest { p ->
        val s = p.start.toEpochDay(); val e = p.endExclusive.toEpochDay()
        val before = Period.monthly(p.start.minusDays(1), prefs.startDay.value)
        val figures = combine(dao.periodTotals(s, e), dao.periodTotals(before.start.toEpochDay(), before.endExclusive.toEpochDay()), services.db.events().entryCount(before.start.toEpochDay(), before.endExclusive.toEpochDay())) { a, b, n -> Triple(a, b, n > 0) }
        val open = combine(dao.balances(), services.db.manage().latest(), services.capture.pending, schedule, services.db.events().accountsUsedBefore(e)) { accounts, checks, drafts, (items, done), used ->
            val fine = checks.filter { !it.stale && it.epochDay >= e - 1 }.map { it.accountId }.toSet()
            Triple(accounts.filter { !it.archived && it.id in used && it.id !in fine }, drafts.count { it.epochDay in s until e }, dueItems(items, done, p.endExclusive.minusDays(1)).count { it.dueDay >= s })
        }
        combine(figures, open, services.db.data().budgets(s, e), services.db.events().entryCount(s, e), services.db.events().latestClose(s, e)) { (now, prev, has), (unchecked, drafts, bills), budgets, n, close ->
            MonthReview(p, now, prev, has, budgets.filter { it.spentMinor > it.limitMinor }, unchecked, drafts, bills, n, close) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun closeMonth(p: Period) = viewModelScope.launch { repo.closePeriod(p) }

    /** Last month, offered on Home for the first ten days if it has entries and was never closed. */
    val monthToReview: StateFlow<Period?> = prefs.startDay.flatMapLatest { first ->
        val today = LocalDate.now(); val current = Period.monthly(today, first); val last = Period.monthly(current.start.minusDays(1), first)
        if (today >= current.start.plusDays(10)) flowOf(null)
        else combine(services.db.events().latestClose(last.start.toEpochDay(), last.endExclusive.toEpochDay()), services.db.events().entryCount(last.start.toEpochDay(), last.endExclusive.toEpochDay())) { c, n -> last.takeIf { c == null && n > 0 } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun saveRegular(r: RecurringEntity) = viewModelScope.launch { services.db.recurring().save(r); onScheduleChanged() }
    fun deleteRegular(id: String) = viewModelScope.launch { services.db.recurring().delete(id); onScheduleChanged() }
    fun dismissSuggestion(s: Suggestion) = viewModelScope.launch {
        val day = s.next.toEpochDay()
        services.db.recurring().save(RecurringEntity(UUID.randomUUID().toString(), s.latest.title.trim(), s.latest.income, s.latest.amountMinor, s.latest.categoryId, cadence = s.cadence,
            anchorDay = day, activeFrom = day, status = RecurringStatus.IGNORED, createdAt = System.currentTimeMillis()))
    }
    fun skipDue(d: DueItem, earlierToo: Boolean) = viewModelScope.launch {
        services.db.recurring().resolve(due.value.filter { it.item.id == d.item.id && (it.dueDay == d.dueDay || earlierToo && it.dueDay < d.dueDay) }.map { OccurrenceEntity(d.item.id, it.dueDay, true) })
    }
    fun matchDue(d: DueItem, entryId: String, done: (Boolean) -> Unit) = viewModelScope.launch { done(repo.matchDue(d.item.id, d.dueDay, entryId)) }
    /** Recent entries that could be this payment: near the due date, and either the exact amount or a similar one with the same name or category. */
    suspend fun dueMatches(d: DueItem): List<ActivityRow> {
        val category = services.db.manage().allCategories().first().find { it.id == d.item.categoryId }?.name
        val ids = services.db.recurring().candidates(d.item.income, d.dueDay - 10, d.dueDay + 40, d.dueDay)
        val rows = dao.activity("", 500, listOf(if (d.item.income) EntryType.INCOME else EntryType.EXPENSE), from = d.dueDay - 10, to = d.dueDay + 40).first().associateBy { it.id }
        return ids.mapNotNull { rows[it] }.filter {
            val similar = it.amountMinor * 5 in d.item.amountMinor * 4..d.item.amountMinor * 6
            it.amountMinor == d.item.amountMinor || similar && (it.categoryName == category || it.title.trim().equals(d.item.title.trim(), true))
        }.take(3)
    }

    val plan: StateFlow<PlanView?> = planFlow(services.db, prefs.startDay).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val brokers: StateFlow<List<BrokerAccount>> = prefs.startDay.flatMapLatest { first -> val p = Period.monthly(LocalDate.now(), first); services.db.extras().brokers(p.start.toEpochDay(), p.endExclusive.toEpochDay()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val brokerValues: StateFlow<List<BrokerValueEntity>> = services.db.extras().values().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun inTransit(id: String) = services.db.extras().inTransit(id)
    fun setTarget(id: String, minor: Long) = viewModelScope.launch { services.db.extras().setBrokerPlan(BrokerPlanEntity(id, minor)) }
    fun setValue(id: String, day: Long, value: Long, cash: Long, includes: Boolean) = viewModelScope.launch { services.db.extras().setValue(BrokerValueEntity(UUID.randomUUID().toString(), id, day, value, cash, includes, System.currentTimeMillis())) }
    fun removeValue(id: String) = viewModelScope.launch { services.db.extras().removeValue(id) }
    fun brokerArrived(id: String, event: String, amount: Long, day: LocalDate, key: String, done: (CommandResult) -> Unit) = viewModelScope.launch { done(guard { repo.account(id)?.let { repo.arriveAtBroker(it, event, amount, day, key) } ?: CommandResult.NotFound }) }
    fun brokerMove(id: String, act: BrokerAct, other: String?, amount: Long, day: LocalDate, key: String, done: (CommandResult) -> Unit) = viewModelScope.launch { done(guard {
        val b = repo.account(id) ?: return@guard CommandResult.NotFound; val o = other?.let { repo.account(it) }
        when (act) {
            BrokerAct.SEND -> repo.sendToBroker(o ?: return@guard CommandResult.NotFound, b, amount, day, key); BrokerAct.TAKE -> repo.post(EntryCommand.Transfer(b, o ?: return@guard CommandResult.NotFound, amount), EntryDetails(day), key)
            BrokerAct.DIVIDEND -> repo.post(EntryCommand.Income(b, amount, "income.dividend"), EntryDetails(day), key); BrokerAct.CHARGE -> repo.post(EntryCommand.Expense(b, amount, "fees"), EntryDetails(day), key); else -> CommandResult.NotFound }
    }) }

    fun debtRows(person: String) = services.db.extras().debts(person)
    val debtTerms: StateFlow<List<DebtTermsEntity>> = services.db.extras().terms().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val debtPayments: StateFlow<List<DebtPaymentEntity>> = services.db.extras().payments().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun setTerms(event: String, due: Long?, installment: Long?, every: Int) = viewModelScope.launch { services.db.extras().setTerms(DebtTermsEntity(event, due, installment, every)) }
    fun writeOff(p: PersonBalance, mine: Boolean, l: com.example.hisaabkitaab.domain.people.Loan, key: String, done: (CommandResult) -> Unit) = viewModelScope.launch {
        done(guard { repo.account(if (mine) p.receivableId else p.payableId)?.let { repo.writeOff(it, l.id, l.left, LocalDate.now(), key) } ?: CommandResult.NotFound }) }

    suspend fun receipt(event: String) = services.db.extras().receipt(event)
    fun setReceipt(event: String, image: ByteArray?, done: () -> Unit) = viewModelScope.launch { services.db.extras().run { if (image == null) removeReceipt(event) else setReceipt(ReceiptEntity(event, image, System.currentTimeMillis())) }; done() }

    fun renamePerson(id: String, name: String) = viewModelScope.launch { services.db.people().rename(id, name.trim()) }
    fun setPersonArchived(id: String, archived: Boolean) = viewModelScope.launch { services.db.people().setArchived(id, archived) }
    fun refundable() = dao.activity("", 100, listOf(EntryType.EXPENSE, EntryType.SHARED_EXPENSE))
    suspend fun refundTarget(entryId: String) = services.db.people().refundTarget(entryId)

    fun saveMore(f: MoreForm, done: (CommandResult) -> Unit) = viewModelScope.launch {
        done(guard {
            val own = f.accountId?.let { repo.account(it) }
            if (own == null && f.kind != MoreKind.PAID_FOR_ME) return@guard CommandResult.NotFound
            val who = f.people.map { (name, share) -> repo.ensurePerson(name) to share }
            suspend fun recv() = repo.account(PersonBalance.receivable(who.single().first))!!
            suspend fun pay() = repo.account(PersonBalance.payable(who.single().first))!!
            val a = f.amountMinor
            // Zero limits are replaced with the real ones inside the ledger transaction.
            val command = when (f.kind) {
                MoreKind.SPLIT -> EntryCommand.SharedExpense(own!!, a, f.ownShare, f.categoryId.orEmpty(), who.map { (id, v) -> repo.account(PersonBalance.receivable(id))!! to v })
                MoreKind.REFUND -> EntryCommand.Refund(own!!, a, f.categoryId.orEmpty(), if (f.refundOfEvent == null) a else 0)
                MoreKind.LEND -> EntryCommand.Lend(own!!, recv(), a)
                MoreKind.GOT_BACK -> EntryCommand.RepaidToUser(own!!, recv(), a, 0)
                MoreKind.BORROW -> EntryCommand.Borrow(own!!, pay(), a)
                MoreKind.PAID_BACK -> EntryCommand.RepayBorrowed(own!!, pay(), a, 0)
                MoreKind.PAID_FOR_ME -> EntryCommand.PaidForUser(pay(), a, f.categoryId.orEmpty())
            }
            val details = EntryDetails(f.date, f.title, f.notes, refundOfEvent = f.refundOfEvent, fundId = f.fundId, eventLink = f.eventId?.let(::EventLink))
            val r = if (f.draftId != null) repo.confirmDraft(f.draftId, command, details) else repo.post(command, details, f.key)
            if (r is CommandResult.Success && f.loanId != null) dao.entry(r.entryId)?.let { services.db.extras().setPayment(DebtPaymentEntity(it.logicalEventId, f.loanId)) }
            r
        })
    }

    fun renameAccount(id: String, name: String) = viewModelScope.launch { services.db.manage().renameAccount(id, name.trim()) }
    fun setArchived(id: String, archived: Boolean) = viewModelScope.launch { repo.setArchived(id, archived) }
    fun addCategory(name: String, direction: CategoryDirection, parentId: String?) = viewModelScope.launch {
        services.db.manage().insertCategory(CategoryEntity(UUID.randomUUID().toString(), name.trim(), direction, parentId, displayOrder = 1000)) }
    fun renameCategory(id: String, name: String) = viewModelScope.launch { services.db.manage().renameCategory(id, name.trim()) }
    fun archiveCategory(id: String, archived: Boolean) = viewModelScope.launch { services.db.manage().archiveCategory(id, archived) }

    fun createAccount(name: String, kind: AccountKind, openingMinor: Long, done: (CommandResult) -> Unit) = viewModelScope.launch {
        val signed = if (kind == AccountKind.CREDIT_CARD) -openingMinor else openingMinor
        done(guard { repo.createAccount(name, kind, signed, LocalDate.now()) })
    }

    fun save(f: AddForm, done: (CommandResult) -> Unit) = viewModelScope.launch {
        done(guard {
            val from = repo.account(f.accountId) ?: return@guard CommandResult.NotFound
            val held = f.fund?.takeIf { it.kind == FundKind.HELD }?.let { repo.account(it.accountId) ?: return@guard CommandResult.NotFound }
            // Money held for someone else is an obligation, so it bypasses income and spending entirely.
            val command = if (held != null && f.type != AddType.TRANSFER) {
                if (f.type == AddType.INCOME) EntryCommand.CustodialReceipt(from, held, f.amountMinor) else EntryCommand.CustodialSpend(from, held, f.amountMinor, 0)
            } else when (f.type) {
                AddType.EXPENSE -> EntryCommand.Expense(from, f.amountMinor, f.categoryId.orEmpty())
                AddType.INCOME -> EntryCommand.Income(from, f.amountMinor, f.categoryId.orEmpty())
                AddType.TRANSFER -> EntryCommand.Transfer(from, f.toAccountId?.let { repo.account(it) } ?: return@guard CommandResult.NotFound, f.amountMinor, f.feeMinor, f.feeCategoryId)
            }
            val details = EntryDetails(f.date, f.title, f.notes, fundId = f.fund?.id.takeIf { held == null && f.type != AddType.TRANSFER }, eventLink = f.eventLink)
            when {
                f.due != null -> repo.postDue(f.due.item.id, f.due.dueDay, command, details, f.key, f.draftId)
                f.editingId != null -> repo.correct(f.editingId, command, details, f.key)
                f.draftId != null -> repo.confirmDraft(f.draftId, command, details)
                else -> repo.post(command, details, f.key)
            }.also { if (it is CommandResult.Success) f.learn.forEach { r -> learn(r) } }
        })
    }

    /** Changes only the amount. Everything else about the entry is carried over as it is. */
    fun changeAmount(id: String, minor: Long, key: String, funds: List<FundBalance>, links: Map<String, String>, done: (CommandResult) -> Unit) = viewModelScope.launch {
        val e = repo.editable(id) ?: return@launch done(CommandResult.NotFound)
        save(AddForm(e.type, minor, e.accountId, e.toAccountId, e.categoryId, e.title, LocalDate.ofEpochDay(e.epochDay), key, notes = e.notes, feeMinor = e.feeMinor, feeCategoryId = e.feeCategoryId, editingId = e.id,
            fund = funds.find { it.id == e.fundId }, eventLink = EventLink(links[e.logicalEventId]).takeIf { e.type == AddType.EXPENSE }), done)
    }

    fun reverse(entryId: String, done: (CommandResult) -> Unit) = viewModelScope.launch { done(guard { repo.reverse(entryId) }) }

    private suspend fun guard(block: suspend () -> CommandResult): CommandResult = try { block() }
        catch (e: android.database.SQLException) { CommandResult.Conflict }
}
