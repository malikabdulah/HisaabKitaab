package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.AppLock
import com.example.hisaabkitaab.app.UiPrefs
import com.example.hisaabkitaab.data.repository.EditableEntry
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.data.local.ActivityRow
import com.example.hisaabkitaab.data.local.CategoryDirection
import com.example.hisaabkitaab.data.repository.AddType
import com.example.hisaabkitaab.domain.scale.Tarazu
import com.example.hisaabkitaab.data.local.BudgetProgress
import com.example.hisaabkitaab.data.local.DueItem
import com.example.hisaabkitaab.data.local.EVENT_TYPES
import com.example.hisaabkitaab.data.local.RefundTarget
import com.example.hisaabkitaab.domain.capture.Direction
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.data.repository.CaptureResult
import com.example.hisaabkitaab.platform.notifications.CaptureSettings
import com.example.hisaabkitaab.platform.notifications.ReviewNotifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** A request from outside the UI. Shared text is untrusted and only ever prefills a dialog. */
data class External(val sharedText: String?, val due: Boolean = false, val add: com.example.hisaabkitaab.data.repository.AddType? = null)

private enum class Tab(val label: Int) { HOME(R.string.home), ACTIVITY(R.string.activity), WALLETS(R.string.wallets), INSIGHTS(R.string.insights) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppShell(vm: LedgerViewModel, data: DataViewModel, lock: AppLock, capture: CaptureSettings, external: MutableStateFlow<External?>, prefs: UiPrefs, onboarded: Boolean, onOnboarded: () -> Unit, onDeleteAll: () -> Unit) {
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { vm.refreshToday(); onPauseOrDispose { } }
    val overview by vm.overview.collectAsStateWithLifecycle()
    val rows by vm.activity.collectAsStateWithLifecycle()
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    if (!onboarded) return Onboarding(vm, onOnboarded)

    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var addingAccount by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val drafts by vm.drafts.collectAsStateWithLifecycle()
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var draftId by rememberSaveable { mutableStateOf<String?>(null) }
    var regular by rememberSaveable { mutableStateOf(false) }
    var preset by remember { mutableStateOf<AddPreset?>(null) }
    var managing by rememberSaveable { mutableStateOf(false) }
    var paste by remember { mutableStateOf<String?>(null) }
    var pairing by remember { mutableStateOf<Pair<com.example.hisaabkitaab.data.local.CaptureDraftEntity, com.example.hisaabkitaab.data.local.CaptureDraftEntity>?>(null) }
    var reporting by remember { mutableStateOf<ReportedBalance?>(null) }
    val request by external.collectAsStateWithLifecycle()
    LaunchedEffect(request, overview != null) { request?.let {
        managing = false; settings = false
        if (it.add != null) { // Wait for accounts, so the form does not open without any.
            val o = overview ?: return@LaunchedEffect
            if (o.accounts.none { a -> !a.archived }) addingAccount = true else { preset = AddPreset(it.add, null); draftId = null; adding = true }
            external.value = null; return@LaunchedEffect
        }
        if (it.due) regular = true else { reviewing = true; paste = it.sharedText }; external.value = null } }
    val context = LocalContext.current
    var budgetEditor by remember { mutableStateOf<Pair<Boolean, BudgetProgress?>>(false to null) }
    var selected by remember { mutableStateOf<ActivityRow?>(null) }
    var undoing by remember { mutableStateOf<ActivityRow?>(null) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val res = LocalResources.current
    val accounts = overview?.accounts?.filter { !it.archived }.orEmpty()
    val feel = haptics()
    fun saved(id: String, message: String = res.getString(R.string.saved)) {
        scope.launch {
            if (snack.say(message, res.getString(R.string.undo), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed)
                vm.reverse(id) { r -> scope.launch { snack.say(res.getString(reverseText(r))) } }
        }
    }
    var bar by rememberSaveable { mutableStateOf(BarMode.NAV) }
    val pad = rememberSaveable(saver = Pad.Saver) { Pad() }
    val scale = remember { Tarazu() } // Kept here, so coming back to Home finds it at rest rather than filling up again.
    val homeList = rememberLazyListState()
    val add = { if (accounts.isEmpty()) addingAccount = true else bar = BarMode.MENU }
    androidx.activity.compose.BackHandler(bar == BarMode.NAV && (reviewing || tab != Tab.HOME)) { if (reviewing) reviewing = false else tab = Tab.HOME }

    var editing by remember { mutableStateOf<EditableEntry?>(null) }
    var accountId by rememberSaveable { mutableStateOf<String?>(null) }
    val checks by vm.reconciliations.collectAsStateWithLifecycle()
    val allCategories by vm.allCategories.collectAsStateWithLifecycle()

    val events by vm.events.collectAsStateWithLifecycle()
    val trend by vm.trend.collectAsStateWithLifecycle()
    val eventLinks by vm.eventLinks.collectAsStateWithLifecycle()
    val review by vm.review.collectAsStateWithLifecycle()
    val toReview by vm.monthToReview.collectAsStateWithLifecycle()
    var closing by rememberSaveable { mutableStateOf(false) }
    var eventId by rememberSaveable { mutableStateOf<String?>(null) }
    var addingEvent by rememberSaveable { mutableStateOf(false) }
    val rules by vm.rules.collectAsStateWithLifecycle()
    var ruling by rememberSaveable { mutableStateOf(false) }
    if (managing) return CategoriesScreen(vm) { managing = false }
    if (settings) return SettingsScreen(data, lock, capture, prefs, accounts, categories, { managing = true }, { settings = false; regular = true }, { settings = false; ruling = true }, onDeleteAll) { settings = false }

    val people by vm.people.collectAsStateWithLifecycle()
    var more by remember { mutableStateOf<MoreStart?>(null) }
    var personId by rememberSaveable { mutableStateOf<String?>(null) }
    val openMore = { m: MoreStart -> if (accounts.isEmpty()) addingAccount = true else more = m }

    val funds by vm.funds.collectAsStateWithLifecycle()
    val plan by vm.plan.collectAsStateWithLifecycle()
    var planning by rememberSaveable { mutableStateOf(false) }
    var fundId by rememberSaveable { mutableStateOf<String?>(null) }
    var addingFund by rememberSaveable { mutableStateOf(false) }
    val shownFund = funds.find { it.id == fundId }
    val shownPlan = plan

    val opened = overview?.accounts?.find { it.id == accountId }
    var brokerId by rememberSaveable { mutableStateOf<String?>(null) }
    val brokers by vm.brokers.collectAsStateWithLifecycle(); val shownBroker = brokers.find { it.id == brokerId }
    val shownPerson = people.find { it.id == personId }
    val due by vm.due.collectAsStateWithLifecycle()
    val pay = { d: DueItem -> if (accounts.isEmpty()) addingAccount = true else { preset = d.toPreset(); adding = true } }
    val shownEvent = events.find { it.id == eventId }
    val shownReview = review
    if (shownEvent != null) {
        EventScreen(vm, shownEvent, snack, { eventId = null }) { selected = it }
    } else if (accountId == null && !regular && closing && shownReview != null) {
        MonthReviewScreen(vm, shownReview, { closing = false }, { closing = false; reviewing = true }, { accountId = it }) { regular = true }
    } else if (ruling) {
        RulesScreen(vm, accounts, categories, funds, snack) { ruling = false }
    } else if (regular) {
        RecurringScreen(vm, accounts, categories, funds, snack, { regular = false }) { pay(it) }
    } else if (planning && shownPlan != null) {
        PlanScreen(vm, shownPlan, { regular = true }) { planning = false }
    } else if (shownFund != null) {
        val free = (overview?.liquid ?: 0) - funds.sumOf { it.balanceMinor }
        FundScreen(vm, shownFund, funds, free, snack, { fundId = null }, { selected = it }) { if (accounts.isEmpty()) addingAccount = true else { preset = it; adding = true } }
    } else if (shownPerson != null) {
        PersonScreen(vm, shownPerson, snack, { personId = null }, { selected = it }, { saved(it) }) { openMore(it) }
    } else if (shownBroker != null) {
        BrokerScreen(vm, shownBroker, accounts, snack, { brokerId = null }, { selected = it }) { saved(it) }
    } else if (opened != null) {
        AccountScreen(vm, opened, drafts?.size ?: 0, snack, { accountId = null }) { selected = it }
    } else {
        val home = tab == Tab.HOME && !reviewing
        val hiding = LocalHideAmounts.current
        val hiddenText = stringResource(R.string.hidden_amount)
        // The number pad belongs to the scale, so it always opens over Home and this month.
        val openPad = { reviewing = false; tab = Tab.HOME; vm.showToday(); bar = BarMode.PAD; scope.launch { homeList.animateScrollToItem(0) }; Unit }
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                // What is behind the open menu cannot be used, so screen readers skip it too. Behind the number pad it stays, because the verdict is read out as the amount changes.
                modifier = if (bar != BarMode.MENU) Modifier else Modifier.clearAndSetSemantics { },
                topBar = { if (!home) TopAppBar({ Text(stringResource(if (reviewing) R.string.review_inbox else tab.label), Modifier.semantics { heading() }) }, actions = {
                    IconButton({ reviewing = true }) { BadgedBox({ if (!drafts.isNullOrEmpty()) CompactText { Badge { Text("${drafts?.size}") } } }) { Icon(Icons.Outlined.Inbox, stringResource(R.string.review_inbox)) } }
                    IconButton({ settings = true }) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings)) }
                }) },
                snackbarHost = { SnackbarHost(snack) { Snackbar(it, shape = RoundedCornerShape(16.dp)) } },
                bottomBar = { BarSpace() },
            ) { inner ->
                if (home) HomeScreen(vm, overview, scale, pad, bar == BarMode.PAD, homeList, inner.calculateBottomPadding(), allCategories, budgets, drafts?.size ?: 0, plan, due, people, toReview, HomeActions(
                    hide = { prefs.setHideAmounts(!prefs.hideAmounts.value) }, inbox = { reviewing = true }, settings = { settings = true }, plan = { planning = true }, regular = { regular = true }, people = { tab = Tab.WALLETS },
                    reviewMonth = { toReview?.let { vm.period.value = it; closing = true } },
                    seeAll = { p -> vm.filter.value = ActivityFilter(from = p.start.toEpochDay(), to = p.endExclusive.toEpochDay() - 1); tab = Tab.ACTIVITY },
                    backupDays = prefs.lastBackup.collectAsStateWithLifecycle().value.let { prefs.backupDue() }, backUp = { settings = true },
                    addAccount = { addingAccount = true }, open = { selected = it }, reverse = { undoing = it },
                    editAmount = { e, title -> pad.edit(e, title); bar = BarMode.PAD; scope.launch { homeList.animateScrollToItem(0) } },
                ))
                else Box(Modifier.padding(inner)) {
                    if (reviewing) ReviewScreen(vm, drafts.orEmpty(), accounts, rules, categories, people, due, ReviewActions(
                        review = { if (accounts.isEmpty()) addingAccount = true else { draftId = it.id; preset = null; adding = true } },
                        ignore = { vm.ignoreDraft(it.id); ReviewNotifier.cancel(context, it.id) },
                        settle = { d, p -> openMore(MoreStart(if (d.direction == Direction.CREDIT) MoreKind.GOT_BACK else MoreKind.PAID_BACK, p, draft = d)) },
                        due = { d, x -> if (accounts.isEmpty()) addingAccount = true else { draftId = d.id; preset = x.toPreset(); adding = true } },
                        link = { d, e -> vm.linkDraft(d.id, e.id) { ok -> if (ok) { ReviewNotifier.cancel(context, d.id); scope.launch { if (snack.say(res.getString(R.string.linked), res.getString(R.string.undo), SnackbarDuration.Long) == SnackbarResult.ActionPerformed) vm.unlinkDraft(d.id) } } } },
                        merge = { d, t -> vm.mergeDraft(d.id, t.id) { ok -> if (ok) { ReviewNotifier.cancel(context, d.id); scope.launch { if (snack.say(res.getString(R.string.merged), res.getString(R.string.undo), SnackbarDuration.Long) == SnackbarResult.ActionPerformed) vm.unlinkDraft(d.id) } } } },
                        pair = { a, b -> pairing = a to b }, refund = { openMore(MoreStart(MoreKind.REFUND, draft = it)) },
                        cash = { d -> draftId = d.id; preset = AddPreset(AddType.TRANSFER, null, accountId = vm.matches.value[d.id]?.usualAccount, toAccountId = accounts.firstOrNull { it.kind == com.example.hisaabkitaab.domain.ledger.AccountKind.CASH }?.id); adding = true },
                        balance = { reporting = it }, paste = { paste = "" }))
                    else when (tab) {
                        Tab.HOME -> Unit
                        Tab.ACTIVITY -> ActivityScreen(vm, rows, overview?.accounts.orEmpty(), allCategories) { selected = it }
                        Tab.WALLETS -> WalletsScreen(vm, plan, { brokerId = it }, overview, checks, people, { personId = it }, funds, { fundId = it }, { addingFund = true }, { accountId = it }) { addingAccount = true }
                        Tab.INSIGHTS -> InsightsScreen(vm, overview, budgets, trend, events, { closing = true }, { eventId = it }, { addingEvent = true }) { budgetEditor = true to it }
                    }
                }
            }
            val weights by vm.weights.collectAsStateWithLifecycle()
            val favourites by prefs.favourites.collectAsStateWithLifecycle()
            val current = plan
            // Worked out by the same planner as the rest of the app, so what is shown is what recording it gives.
            val preview = remember(bar, pad.minor, pad.type, pad.accountId, pad.categoryId, pad.epochDay, budgets, current, weights, favourites) { if (bar != BarMode.PAD) null else {
                val income = pad.type == AddType.INCOME; val overall = budgets.find { it.scope == com.example.hisaabkitaab.data.local.BudgetEntity.OVERALL }
                val inMonth = overview?.period?.let { java.time.LocalDate.ofEpochDay(pad.epochDay) in it } != false
                val x = com.example.hisaabkitaab.domain.budget.PurchaseSimulator.preview(overview?.totals?.income ?: 0, overview?.totals?.spending ?: 0, pad.minor, income, accounts.find { it.id == pad.accountId }?.kind == com.example.hisaabkitaab.domain.ledger.AccountKind.CREDIT_CARD,
                    overall?.takeIf { inMonth }?.let { it.limitMinor - it.spentMinor }, current?.inputs?.let { i -> if (inMonth) i else i.copy(budgetRemaining = null) }, java.time.LocalDate.now(), current?.lastDay?.let(java.time.LocalDate::ofEpochDay))
                val parent = categories.find { it.id == pad.categoryId }?.parentId
                // The closest budget speaks first: this category, then its group, then everything.
                val over = if (income || !inMonth) null else listOfNotNull(budgets.find { it.scope == pad.categoryId }, budgets.find { it.scope == parent }, overall).firstOrNull { it.spentMinor + pad.minor > it.limitMinor }?.let { it.name to it.spentMinor + pad.minor - it.limitMinor }
                PadPreview(x.budgetLeft.takeIf { !income }, x.daily, over, favourites, weights?.second.orEmpty().mapNotNull { it.categoryId }.groupingBy { it }.eachCount())
            } }
            AddBar(bar, pad, tab.ordinal.takeIf { !reviewing }, { tab = Tab.entries[it]; reviewing = false }, add, { bar = BarMode.NAV }, accounts, categories, preview, { prefs.toggleFavourite(it) },
                onType = { t ->
                    if (t == AddType.TRANSFER) { bar = BarMode.NAV; preset = AddPreset(t, null); draftId = null; adding = true }
                    else {
                        // Starts from the account and category used last for this side. Both are on screen and one tap to change.
                        val last = weights?.second.orEmpty().sortedByDescending { it.createdAt }.filter { if (t == AddType.INCOME) it.income > 0 else it.spending > 0 }
                        val direction = if (t == AddType.INCOME) CategoryDirection.INCOME else CategoryDirection.EXPENSE
                        val fits = accounts.filter { t != AddType.INCOME || it.kind.isLiquid }
                        if (fits.isEmpty()) { bar = BarMode.NAV; addingAccount = true }
                        else {
                            pad.start(t, last.firstNotNullOfOrNull { w -> w.accountId?.takeIf { id -> fits.any { it.id == id } } } ?: fits.first().id,
                                last.firstNotNullOfOrNull { w -> w.categoryId?.takeIf { id -> categories.any { it.id == id && it.direction == direction } } } ?: categories.firstOrNull { it.direction == direction }?.id)
                            openPad()
                        }
                    }
                },
                onMore = { k -> bar = BarMode.NAV; openMore(MoreStart(k)) },
                onDetails = { preset = AddPreset(pad.type, null, amountMinor = pad.minor.takeIf { it > 0 }, accountId = pad.accountId, categoryId = pad.categoryId, epochDay = pad.epochDay); draftId = null; bar = BarMode.NAV; adding = true },
                onSave = {
                    val typed = pad.parsed; val account = pad.accountId; val category = pad.categoryId; val editingId = pad.editing
                    if (typed is Money.ParseResult.Invalid) feel.refused()
                    if (typed is Money.ParseResult.Invalid) pad.error = if (pad.text.all { it == '0' || it == '.' }) R.string.err_amount_empty else amountError(typed.reason)
                    else if (typed is Money.ParseResult.Ok && !pad.saving) {
                        pad.saving = true; pad.error = null
                        val name = categories.find { it.id == category }?.name.orEmpty(); val title = pad.title
                        val amount = if (hiding) hiddenText else formatPkr(typed.minor)
                        val done: (CommandResult) -> Unit = { r ->
                            if (r is CommandResult.Success) feel.done() else feel.refused()
                            if (r is CommandResult.Success && editingId == null && pad.another) pad.next(typed.minor)
                            else if (r is CommandResult.Success) {
                                // An entry for another month never reaches this scale, so there is nothing to wait for.
                                pad.savedId = r.entryId.takeIf { editingId != null || java.time.LocalDate.ofEpochDay(pad.epochDay) in vm.period.value }; pad.saving = false; bar = BarMode.NAV
                                if (editingId == null) saved(r.entryId, res.getString(R.string.amount_added, name, amount)) else scope.launch { snack.say(res.getString(R.string.updated)) }
                            } else { pad.saving = false; pad.error = failure(r) }
                        }
                        if (editingId == null) vm.save(AddForm(pad.type, typed.minor, account.orEmpty(), null, category, "", java.time.LocalDate.ofEpochDay(pad.epochDay), pad.key), done)
                        else vm.changeAmount(editingId, typed.minor, pad.key, funds, eventLinks, done)
                    }
                })
        }
    }
    pairing?.let { (a, b) -> OwnTransferDialog(vm, a, b, accounts, { pairing = null }) { id -> pairing = null; ReviewNotifier.cancel(context, a.id); ReviewNotifier.cancel(context, b.id); saved(id) } }
    reporting?.let { x -> ReportedBalanceDialog(vm, x, accounts, drafts.orEmpty(), { d, account -> draftId = d.id; preset = AddPreset(if (d.direction == Direction.CREDIT) AddType.INCOME else AddType.EXPENSE, null, accountId = account); adding = true }) { reporting = null } }
    paste?.let { initial ->
        PasteDialog(initial, { paste = null }) { text ->
            paste = null
            vm.readAlert(text) { r -> if (r !is CaptureResult.Drafted) scope.launch { snack.say(res.getString(if (r is CaptureResult.AlreadySeen) R.string.alert_seen else R.string.alert_ignored)) } }
        }
    }
    val draft = draftId?.let { id -> drafts?.find { it.id == id } }
    if (adding && (draftId == null || draft != null)) AddSheet(vm, accounts, categories, draft, null, funds, preset, rules, events, null, { k -> more = MoreStart(k, draft = draft); adding = false; draftId = null; preset = null }, { adding = false; draftId = null; preset = null }) { id ->
        draftId?.let { ReviewNotifier.cancel(context, it) }
        adding = false; draftId = null; preset = null
        saved(id)
    }
    more?.let { m -> MoreSheet(vm, m, accounts, categories, people, funds, events, { more = null }) { id -> m.draft?.let { ReviewNotifier.cancel(context, it.id) }; more = null; saved(id) } }
    if (addingEvent) EventEditor(vm, null) { addingEvent = false }
    if (addingFund) FundEditor(vm, null) { addingFund = false }
    if (budgetEditor.first) BudgetDialog(vm, categories, budgetEditor.second) { budgetEditor = false to null }
    if (addingAccount) ModalBottomSheet({ addingAccount = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        AccountForm(vm, { addingAccount = false }, Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) { addingAccount = false; settings = true }
    }
    editing?.let { e -> AddSheet(vm, accounts, allCategories.filter { !it.archived || it.id == e.categoryId || it.id == e.feeCategoryId }, null, e, funds, null, emptyList(), events, eventLinks[e.logicalEventId], {}, { editing = null }) {
        editing = null; scope.launch { snack.say(res.getString(R.string.updated)) } } }
    selected?.let { r ->
        // Loaded together so the warning is on screen before any action can be tapped.
        val refund by produceState<RefundTarget?>(null, r.id) { value = vm.refundTarget(r.id) }
        var reversing by remember { mutableStateOf(false) }
        val detail by produceState<Pair<EditableEntry?, Boolean>?>(null, r.id) { value = vm.editable(r.id) to vm.touchesReconciled(r.id) }
        AlertDialog({ selected = null }, {
            detail?.first?.let { e -> TextButton({ selected = null; editing = e }) { Text(stringResource(R.string.edit)) } }
            TextButton({ selected = null }) { Text(stringResource(R.string.close)) }
        }, dismissButton = {
            TextButton({ reversing = true }, enabled = detail != null) { Text(stringResource(R.string.reverse)) }
        }, title = { Text(r.title.ifBlank { typeLabel(r.type) }) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                Text(signOf(r) + money(r.amountMinor), style = MaterialTheme.typography.headlineSmall.merge(Tabular))
                Text(listOfNotNull(typeLabel(r.type), r.categoryName, r.people, r.accountNames).joinToString(" · "))
                Text(shortDate(r.epochDay))
                detail?.first?.let { e ->
                    funds.find { it.id == e.fundId }?.let { Text(stringResource(R.string.fund_value, it.name)) }
                    if (e.feeMinor > 0) Text(stringResource(R.string.fee_value, money(e.feeMinor)))
                    if (e.version > 1) Text(androidx.compose.ui.res.pluralStringResource(R.plurals.times_edited, e.version - 1, e.version - 1))
                }
                refund?.let { t ->
                    if (r.type == com.example.hisaabkitaab.domain.ledger.EntryType.SHARED_EXPENSE) Text(stringResource(R.string.your_share, money(t.spentMinor)))
                    if (t.refundedMinor > 0) Text(stringResource(R.string.refunded_so_far, money(t.refundedMinor)))
                    if (t.remaining > 0) OutlinedButton({ selected = null; openMore(MoreStart(MoreKind.REFUND, refund = t)) }) { Text(stringResource(R.string.add_refund)) }
                }
                val alerts by produceState(emptyList<com.example.hisaabkitaab.data.local.CaptureDraftEntity>(), r.logicalEventId) { value = vm.linkedAlerts(r.logicalEventId) }
                alerts.forEach { d -> Text(stringResource(R.string.linked_alert, alertTime(d))); TextButton({ vm.unlinkDraft(d.id); selected = null }) { Text(stringResource(R.string.unlink_alert)) } }
                if (r.type in EVENT_TYPES) EventPick(events, eventLinks[r.logicalEventId]) { vm.setEvent(r.logicalEventId, it) }
                if (r.notes.isNotBlank()) Text(r.notes)
                ReceiptField(vm, r.logicalEventId)
                if (detail?.second == true) Text(stringResource(R.string.reconciled_warning), color = MaterialTheme.colorScheme.error)
            }
        })
        if (reversing) ReverseDialog({ reversing = false }) { vm.reverse(r.id) { x -> scope.launch { snack.say(res.getString(reverseText(x))) } }; selected = null }
    }
    undoing?.let { r ->
        val checked by produceState(false, r.id) { value = vm.touchesReconciled(r.id) }
        ReverseDialog({ undoing = null }, checked) { vm.reverse(r.id) { x -> scope.launch { snack.say(res.getString(reverseText(x))) } }; undoing = null }
    }
}

@Composable
private fun ReverseDialog(onCancel: () -> Unit, reconciled: Boolean = false, onReverse: () -> Unit) = AlertDialog(onCancel, { TextButton(onReverse) { Text(stringResource(R.string.reverse)) } },
    dismissButton = { TextButton(onCancel) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.reverse_title)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.reverse_help))
            if (reconciled) Text(stringResource(R.string.reconciled_warning), color = MaterialTheme.colorScheme.error)
        }
    })

/** Shows a message now. Without this it would wait behind an earlier one, which with Undo lasts ten seconds. */
private suspend fun SnackbarHostState.say(message: String, action: String? = null, duration: SnackbarDuration = SnackbarDuration.Short): SnackbarResult {
    currentSnackbarData?.dismiss()
    return showSnackbar(message, action, duration = duration)
}

private fun reverseText(r: CommandResult) = when (r) { is CommandResult.Success -> R.string.reversed; is CommandResult.Dependent -> R.string.err_dependent; else -> R.string.err_reverse }

/** Fixed-height bars cannot grow, so their text stops at 1.3x; screen content still scales fully. */
@Composable
internal fun CompactText(content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.3f)), content = content)
}

@Composable
private fun Onboarding(vm: LedgerViewModel, done: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(16.dp)) {
            Spacer(Modifier.height(32.dp))
            if (step == 0) {
                Text(stringResource(R.string.welcome_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.welcome_body), style = MaterialTheme.typography.bodyLarge)
                Button({ step = 1 }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.get_started)) }
            } else {
                Text(stringResource(R.string.first_account), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.first_account_body))
                AccountForm(vm, done)
                TextButton(done, Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_up_later)) }
            }
        }
    }
}
