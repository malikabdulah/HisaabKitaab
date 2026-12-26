package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.AppLock
import com.example.hisaabkitaab.app.UiPrefs
import com.example.hisaabkitaab.data.repository.EditableEntry
import com.example.hisaabkitaab.data.local.ActivityRow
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
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val res = LocalResources.current
    val accounts = overview?.accounts?.filter { !it.archived }.orEmpty()
    val add = { if (accounts.isEmpty()) addingAccount = true else adding = true }
    androidx.activity.compose.BackHandler(reviewing || tab != Tab.HOME) { if (reviewing) reviewing = false else tab = Tab.HOME }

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
        PersonScreen(vm, shownPerson, snack, { personId = null }, { selected = it }) { openMore(it) }
    } else if (opened != null) {
        AccountScreen(vm, opened, drafts?.size ?: 0, snack, { accountId = null }) { selected = it }
    } else {
        Scaffold(
            // Home carries its own month and settings row.
            topBar = { if (tab != Tab.HOME || reviewing) TopAppBar({ Text(stringResource(if (reviewing) R.string.review_inbox else if (tab == Tab.HOME) R.string.app_name else tab.label), Modifier.padding(start = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) }, actions = {
                IconButton({ reviewing = true }) { BadgedBox({ if (!drafts.isNullOrEmpty()) CompactText { Badge { Text("${drafts?.size}") } } }) { Icon(Icons.Outlined.Inbox, stringResource(R.string.review_inbox)) } }
                IconButton({ settings = true }, Modifier.padding(end = 8.dp)) { Icon(Icons.Outlined.Tune, stringResource(R.string.settings)) }
            }) },
            snackbarHost = { SnackbarHost(snack) },
            floatingActionButton = { if (tab != Tab.HOME && !reviewing) FloatingActionButton({ add() }, Modifier.size(64.dp), shape = com.example.hisaabkitaab.core.ui.StoneShape, containerColor = com.example.hisaabkitaab.core.ui.LocalIsland.current.yellow, contentColor = com.example.hisaabkitaab.core.ui.LocalIsland.current.ink, elevation = FloatingActionButtonDefaults.loweredElevation()) { Icon(Icons.Outlined.Add, stringResource(R.string.add), Modifier.size(30.dp)) } },
            bottomBar = {
                NavigationBar {
                    @Composable fun item(t: Tab, icon: androidx.compose.ui.graphics.vector.ImageVector) = this@NavigationBar.run {
                        NavigationBarItem(tab == t && !reviewing, { tab = t; reviewing = false }, { Icon(icon, null) }, label = { BarLabel(t.label) }, colors = NavigationBarItemDefaults.colors(selectedTextColor = MaterialTheme.colorScheme.onSurface)) }
                    item(Tab.HOME, Icons.Outlined.Home); item(Tab.ACTIVITY, Icons.AutoMirrored.Outlined.ReceiptLong)
                    item(Tab.WALLETS, Icons.Outlined.AccountBalanceWallet); item(Tab.INSIGHTS, Icons.Outlined.Insights)
                }
            },
        ) { inner ->
            Box(Modifier.padding(inner)) {
                if (reviewing) ReviewScreen(drafts.orEmpty(), rules, categories, people, { d, p -> openMore(MoreStart(if (d.direction == Direction.CREDIT) MoreKind.GOT_BACK else MoreKind.PAID_BACK, p, draft = d)) }, due, { d, x -> if (accounts.isEmpty()) addingAccount = true else { draftId = d.id; preset = x.toPreset(); adding = true } }, { if (accounts.isEmpty()) addingAccount = true else { draftId = it.id; adding = true } },
                    { vm.ignoreDraft(it.id); ReviewNotifier.cancel(context, it.id) }, { paste = "" })
                else when (tab) {
                    Tab.HOME -> HomeScreen(vm, overview, toReview, budgets, drafts?.size ?: 0, plan, due, people, HomeActions(
                        settings = { settings = true }, hide = { prefs.setHideAmounts(!prefs.hideAmounts.value) },
                        add = { t -> if (accounts.isEmpty()) addingAccount = true else { preset = AddPreset(t, null); adding = true } }, more = { openMore(MoreStart(it)) },
                        account = { accountId = it }, addAccount = { addingAccount = true }, plan = { planning = true }, inbox = { reviewing = true },
                        month = { if (java.time.LocalDate.now() in vm.period.value) toReview?.let { vm.period.value = it }; closing = true }, bills = { regular = true }, people = { tab = Tab.WALLETS },
                        seeAll = { p -> vm.filter.value = ActivityFilter(from = p.start.toEpochDay(), to = p.endExclusive.toEpochDay() - 1); tab = Tab.ACTIVITY }, open = { selected = it }))
                    Tab.ACTIVITY -> ActivityScreen(vm, rows, overview?.accounts.orEmpty(), allCategories) { selected = it }
                    Tab.WALLETS -> WalletsScreen(overview, checks, people, { personId = it }, funds, { fundId = it }, { addingFund = true }, { accountId = it }) { addingAccount = true }
                    Tab.INSIGHTS -> InsightsScreen(vm, overview, budgets, trend, events, { closing = true }, { eventId = it }, { addingEvent = true }) { budgetEditor = true to it }
                }
            }
        }
    }
    paste?.let { initial ->
        PasteDialog(initial, { paste = null }) { text ->
            paste = null
            vm.readAlert(text) { r -> if (r !is CaptureResult.Drafted) scope.launch { snack.say(res.getString(if (r is CaptureResult.AlreadySeen) R.string.alert_seen else R.string.alert_ignored)) } }
        }
    }
    val draft = draftId?.let { id -> drafts?.find { it.id == id } }
    val saved = { id: String ->
        scope.launch {
            if (snack.say(res.getString(R.string.saved), res.getString(R.string.undo), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed)
                vm.reverse(id) { r -> scope.launch { snack.say(res.getString(reverseText(r))) } }
        }
    }
    if (adding && (draftId == null || draft != null)) AddSheet(vm, accounts, categories, draft, null, funds, preset, rules, events, null, { k -> more = MoreStart(k, draft = draft); adding = false; draftId = null; preset = null }, { adding = false; draftId = null; preset = null }) { id ->
        draftId?.let { ReviewNotifier.cancel(context, it) }
        adding = false; draftId = null; preset = null
        saved(id)
    }
    more?.let { m -> MoreSheet(vm, m, accounts, categories, people, funds, events, { more = null }) { id -> m.draft?.let { ReviewNotifier.cancel(context, it.id) }; more = null; saved(id) } }
    if (addingEvent) EventEditor(vm, null) { addingEvent = false }
    if (addingFund) FundEditor(vm, null) { addingFund = false }
    if (budgetEditor.first) BudgetDialog(vm, categories, budgetEditor.second) { budgetEditor = false to null }
    if (addingAccount) ModalBottomSheet({ addingAccount = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.background) {
        AccountForm(vm, { addingAccount = false }, Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = PageSide).padding(bottom = 24.dp))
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
                Text(signOf(r) + money(r.amountMinor), style = MaterialTheme.typography.displaySmall.merge(Tabular), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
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
                    if (t.remaining > 0) ActionGrid(listOf(Act(stringResource(R.string.add_refund)) { selected = null; openMore(MoreStart(MoreKind.REFUND, refund = t)) }), Modifier.padding(top = 6.dp))
                }
                if (r.type in EVENT_TYPES) EventPick(events, eventLinks[r.logicalEventId]) { vm.setEvent(r.logicalEventId, it) }
                if (r.notes.isNotBlank()) Text(r.notes)
                if (detail?.second == true) Text(stringResource(R.string.reconciled_warning), color = MaterialTheme.colorScheme.error)
            }
        })
        if (reversing) AlertDialog({ reversing = false }, { TextButton({ vm.reverse(r.id) { x -> scope.launch { snack.say(res.getString(reverseText(x))) } }; selected = null }) { Text(stringResource(R.string.reverse)) } },
            dismissButton = { TextButton({ reversing = false }) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.reverse_title)) }, text = { Text(stringResource(R.string.reverse_help)) })
    }
}

/** Shows a message now. Without this it would wait behind an earlier one, which with Undo lasts ten seconds. */
private suspend fun SnackbarHostState.say(message: String, action: String? = null, duration: SnackbarDuration = SnackbarDuration.Short): SnackbarResult {
    currentSnackbarData?.dismiss()
    return showSnackbar(message, action, duration = duration)
}

private fun reverseText(r: CommandResult) = when (r) { is CommandResult.Success -> R.string.reversed; is CommandResult.Dependent -> R.string.err_dependent; else -> R.string.err_reverse }

/** Fixed-height bars cannot grow, so their text stops at 1.3x; screen content still scales fully. */
@Composable
private fun CompactText(content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.3f)), content = content)
}

@Composable
private fun BarLabel(text: Int) = CompactText { Text(stringResource(text), maxLines = 1, softWrap = false) }

@Composable
private fun Onboarding(vm: LedgerViewModel, done: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    Surface(Modifier.fillMaxSize()) {
        val c = com.example.hisaabkitaab.core.ui.LocalIsland.current
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = PageSide, vertical = 24.dp), Arrangement.spacedBy(16.dp)) {
            if (step == 0) {
                Spacer(Modifier.height(24.dp))
                PageIsland(c.land) {
                    Text(stringResource(R.string.welcome_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    com.example.hisaabkitaab.core.ui.MonthPath(.6f, c, Modifier.padding(vertical = 12.dp))
                    Text(stringResource(R.string.welcome_body), style = MaterialTheme.typography.bodyLarge)
                }
                MainButton(stringResource(R.string.get_started)) { step = 1 }
            } else {
                Text(stringResource(R.string.first_account), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.first_account_body))
                AccountForm(vm, done)
                TextButton(done, Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_up_later)) }
            }
        }
    }
}
