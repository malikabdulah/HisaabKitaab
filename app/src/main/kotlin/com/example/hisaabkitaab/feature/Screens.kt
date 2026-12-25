package com.example.hisaabkitaab.feature

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.data.repository.AddType
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.ledger.AccountKind
import com.example.hisaabkitaab.domain.ledger.EntryType
import java.time.format.DateTimeFormatter

val LocalHideAmounts = staticCompositionLocalOf { false }

/** Amount for display. Hidden amounts are absent from the semantics tree too, not just covered. */
@Composable fun money(minor: Long): String = if (LocalHideAmounts.current) stringResource(R.string.hidden_amount) else formatPkr(minor)

val Tabular = TextStyle(fontFeatureSettings = "tnum")
private val Pad = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)

@Composable fun SectionTitle(text: String) =
    Text(text, Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

@Composable fun Empty(text: String, action: String? = null, onClick: () -> Unit = {}) =
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) FilledTonalButton(onClick) { Text(action) }
    }

@Composable fun Loading() = Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }

@Composable fun kindLabel(k: AccountKind) = stringResource(when (k) {
    AccountKind.CASH -> R.string.kind_cash; AccountKind.BANK -> R.string.kind_bank
    AccountKind.DIGITAL_WALLET -> R.string.kind_wallet; else -> R.string.kind_card
})

/** Steps between the months in [months], which are the ones with something to show. */
@Composable fun PeriodPicker(p: Period, months: List<Period>, onPick: (Period) -> Unit) = Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    val before = months.lastOrNull { it.start < p.start }; val after = months.firstOrNull { it.start > p.start }
    val alone = before == null && after == null
    if (!alone) IconButton({ before?.let(onPick) }, enabled = before != null) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.previous_month)) }
    val day = DateTimeFormatter.ofPattern("d MMM")
    Text(if (p.start.dayOfMonth == 1) p.start.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        else "${p.start.format(day)} – ${p.endExclusive.minusDays(1).format(DateTimeFormatter.ofPattern("d MMM yyyy"))}", style = MaterialTheme.typography.titleMedium)
    if (!alone) IconButton({ after?.let(onPick) }, enabled = after != null) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.next_month)) }
}

@Composable private fun Metric(label: String, minor: Long, modifier: Modifier = Modifier) = Column(modifier) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Text(money(minor), style = MaterialTheme.typography.titleMedium.merge(Tabular), fontWeight = FontWeight.SemiBold)
}

@Composable private fun Panel(modifier: Modifier = Modifier, colors: CardColors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest), border: androidx.compose.foundation.BorderStroke? = CardDefaults.outlinedCardBorder(), content: @Composable ColumnScope.() -> Unit) = Card(
    Modifier.fillMaxWidth().clip(CardDefaults.shape).then(modifier), colors = colors, border = border,
) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), content = content) }

@Composable
fun HomeScreen(vm: LedgerViewModel, o: Overview?, onSeeAll: (Period) -> Unit, toReview: Period?, onReviewMonth: () -> Unit, budgets: List<BudgetProgress>, pending: Int, plan: PlanView?, onPlan: () -> Unit, due: List<DueItem>, onRegular: () -> Unit, onHide: () -> Unit, people: List<PersonBalance>, onPeople: () -> Unit, onReview: () -> Unit, onAdd: () -> Unit, onAddAccount: () -> Unit, onOpen: (ActivityRow) -> Unit) {
    if (o == null) return Loading()
    val all by vm.months.collectAsStateWithLifecycle()
    val current = remember(all) { all.firstOrNull { java.time.LocalDate.now() in it } }
    val months = all.filter { current == null || it.start >= current.start.minusMonths(12) } // Home looks back one year; Insights has the rest.
    LaunchedEffect(o.period, months) { if (current != null && o.period.start < months.first().start) vm.period.value = current }
    val now = java.time.LocalDate.now() in o.period
    LazyColumn(Modifier.fillMaxSize(), contentPadding = Pad, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PeriodPicker(o.period, months) { vm.period.value = it } }
        item {
            val c = MaterialTheme.colorScheme
            val dark = c.background.luminance() < .5f
            // The one strong block of brand colour, so the main figure is found first.
            Panel(colors = CardDefaults.cardColors(if (dark) c.primaryContainer else c.primary, if (dark) c.onPrimaryContainer else c.onPrimary), border = null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (now) R.string.recorded_balance else R.string.balance_now), Modifier.weight(1f))
                    val hidden = LocalHideAmounts.current
                    IconButton(onHide) { Icon(if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, stringResource(if (hidden) R.string.show_amounts else R.string.hide_amounts)) }
                }
                Text(money(o.liquid), style = MaterialTheme.typography.headlineLarge.merge(Tabular), fontWeight = FontWeight.SemiBold)
                if (o.owed != 0L) Text(stringResource(R.string.card_owed, money(o.owed)), style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider(color = LocalContentColor.current.copy(alpha = .25f))
                Row(Modifier.fillMaxWidth()) {
                    Metric(stringResource(R.string.income), o.totals.income, Modifier.weight(1f))
                    Metric(stringResource(R.string.personal_spending), o.totals.spending, Modifier.weight(1f))
                }
                Text(stringResource(R.string.balance_note), style = MaterialTheme.typography.bodySmall)
            }
        }
        // These are about today, so they would be misleading beside another month.
        if (now && toReview != null) item {
            Card(onReviewMonth, Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)) {
                Text(stringResource(R.string.review_last_month, toReview.start.format(DateTimeFormatter.ofPattern("MMMM"))), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium) }
        }
        if (now && plan != null) item { PlanCard(plan, onPlan) }
        val soon = due.filter { it.dueDay <= java.time.LocalDate.now().toEpochDay() + 14 }
        if (now && soon.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.coming_up)) }
            items(soon.take(3), key = { "u${it.item.id}${it.dueDay}" }) { DueRow(it, onRegular) }
            if (soon.size > 3) item { TextButton(onRegular) { Text(androidx.compose.ui.res.pluralStringResource(R.plurals.more_due, soon.size - 3, soon.size - 3)) } }
        }
        val owedToMe = people.sumOf { it.owesMe }; val iOwe = people.sumOf { it.iOwe }
        if (now && (owedToMe > 0 || iOwe > 0)) item {
            Panel(Modifier.clickableRow(onPeople)) {
                Row { Metric(stringResource(R.string.owed_to_you), owedToMe, Modifier.weight(1f)); Metric(stringResource(R.string.you_owe_total), iOwe, Modifier.weight(1f)) }
                Text(stringResource(R.string.owed_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (pending > 0) item {
            Card(onReview, Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(androidx.compose.ui.res.pluralStringResource(R.plurals.pending_review, pending, pending), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.review), fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (budgets.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.budgets)) }
            items(budgets.take(3), key = { "b" + it.scope }) { BudgetRow(it) {} }
        }
        item { SectionTitle(if (now) stringResource(R.string.recent_activity) else stringResource(R.string.activity_in, o.period.start.format(DateTimeFormatter.ofPattern("MMMM")))) }
        if (o.accounts.none { !it.archived }) item { Empty(stringResource(R.string.no_accounts), stringResource(R.string.add_account), onAddAccount) }
        else if (o.recent.isEmpty()) item { Empty(stringResource(R.string.no_activity), stringResource(R.string.add_transaction), onAdd) }
        items(o.recent, key = { it.id }) { EntryRow(it, onOpen) }
        if (!now && o.recent.size >= 6) item { TextButton({ onSeeAll(o.period) }) { Text(stringResource(R.string.see_all)) } }
    }
}

/** A tappable list row whose text lines up with the headings and cards around it. */
@Composable
fun FlatRow(onClick: () -> Unit, title: @Composable () -> Unit, supporting: @Composable (() -> Unit)? = null, leading: @Composable (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().clickableRow(onClick).heightIn(min = 56.dp).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        leading?.invoke()
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            ProvideTextStyle(MaterialTheme.typography.bodyLarge, title)
            if (supporting != null) CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) { ProvideTextStyle(MaterialTheme.typography.bodyMedium, supporting) }
        }
        if (trailing != null) Box(Modifier.widthIn(max = 200.dp)) { trailing() }
    }

/** A label and a figure. They share a line when they fit, and stack rather than break words when they do not. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LabelledAmount(label: String, amount: String, style: TextStyle = MaterialTheme.typography.bodyLarge) = FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(2.dp)) {
    Text(label, Modifier.padding(end = 12.dp), style = style); Text(amount, style = style.merge(Tabular)) }

@Composable
fun typeLabel(t: EntryType) = stringResource(when (t) {
    EntryType.OPENING -> R.string.type_opening; EntryType.EXPENSE -> R.string.expense; EntryType.INCOME -> R.string.income
    EntryType.TRANSFER -> R.string.transfer; EntryType.CARD_PAYMENT -> R.string.type_card_payment; EntryType.REFUND -> R.string.type_refund
    EntryType.ADJUSTMENT -> R.string.type_adjustment; EntryType.SHARED_EXPENSE -> R.string.split_bill; EntryType.PAID_FOR_USER -> R.string.paid_for_me
    EntryType.LEND -> R.string.lent; EntryType.LOAN_REPAID_TO_USER -> R.string.got_back; EntryType.BORROW -> R.string.borrowed; EntryType.REPAY_BORROWED -> R.string.paid_back
    EntryType.CUSTODIAL_RECEIPT -> R.string.held_received; EntryType.CUSTODIAL_SPEND -> R.string.held_spent
})

fun signOf(r: ActivityRow) = when (r.type) {
    EntryType.EXPENSE -> "−"; EntryType.INCOME, EntryType.REFUND -> "+"
    EntryType.TRANSFER, EntryType.CARD_PAYMENT, EntryType.PAID_FOR_USER -> ""
    else -> if (r.ownNet < 0) "−" else "+"
}

@Composable
fun EntryRow(r: ActivityRow, onOpen: (ActivityRow) -> Unit, showDate: Boolean = true, /** On an account's own page its name is not repeated. */ withinAccount: String? = null) {
    val sign = signOf(r)
    val type = typeLabel(r.type)
    val title = r.title.ifBlank { r.categoryName ?: type }
    val moneyIn = r.type == EntryType.INCOME || r.type == EntryType.REFUND
    FlatRow({ onOpen(r) }, { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supporting = { Text(listOfNotNull(if (showDate) shortDate(r.epochDay) else null, type.takeIf { it != title }, r.people, r.accountNames.takeIf { it != withinAccount }).joinToString(" · ")) },
        leading = { Box(Modifier.size(40.dp).background(if (moneyIn) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant, CircleShape), Alignment.Center) { Icon(when (r.type) {
            EntryType.EXPENSE -> Icons.AutoMirrored.Outlined.ReceiptLong; EntryType.INCOME -> Icons.Outlined.Payments
            EntryType.TRANSFER, EntryType.CARD_PAYMENT -> Icons.Outlined.SwapHoriz
            EntryType.REFUND -> Icons.Outlined.Replay; EntryType.OPENING, EntryType.ADJUSTMENT -> Icons.Outlined.Tune; else -> Icons.Outlined.Group }, null, Modifier.size(20.dp), if (moneyIn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) } },
        trailing = { Text(sign + money(r.amountMinor), style = MaterialTheme.typography.bodyLarge.merge(Tabular), textAlign = TextAlign.End,
            color = if (moneyIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) })
}

@Composable
fun ActivityScreen(vm: LedgerViewModel, rows: List<ActivityRow>?, accounts: List<AccountBalance>, categories: List<CategoryEntity>, onOpen: (ActivityRow) -> Unit) {
    val f by vm.filter.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf(f.query) } // Local, so typing never waits for the search.
    var filtering by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(query, { query = it; vm.filter.value = f.copy(query = it) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            label = { Text(stringResource(R.string.search)) }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true,
            trailingIcon = if (query.isEmpty()) null else ({ IconButton({ query = ""; vm.filter.value = f.copy(query = "") }) { Icon(Icons.Outlined.Close, stringResource(R.string.clear_search)) } }))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            FilterChip(f.extraCount > 0, { filtering = true }, { Text(if (f.extraCount > 0) stringResource(R.string.filters_count, f.extraCount) else stringResource(R.string.filters)) }, leadingIcon = { Icon(Icons.Outlined.FilterList, null) })
            listOf(null, AddType.EXPENSE, AddType.INCOME, AddType.TRANSFER).forEach { t ->
                FilterChip(f.type == t && !f.people, { vm.filter.value = f.copy(type = t, people = false) }, { Text(t?.let { addTypeLabel(it) } ?: stringResource(R.string.all)) })
            }
            FilterChip(f.people, { vm.filter.value = f.copy(type = null, people = !f.people) }, { Text(stringResource(R.string.people_refunds)) })
        }
        when {
            rows == null -> Loading()
            rows.isEmpty() -> Empty(stringResource(if (f == ActivityFilter()) R.string.no_activity else R.string.no_match))
            else -> LazyColumn(contentPadding = Pad) {
                rows.groupBy { it.epochDay }.forEach { (day, list) ->
                    item(key = "d$day") { Text(shortDate(day), Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(list, key = { it.id }) { EntryRow(it, onOpen, showDate = false) }
                }
                if (rows.size >= f.limit) item { TextButton({ vm.filter.value = f.copy(limit = f.limit + 200) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.show_more)) } }
            }
        }
    }
    if (filtering) FilterDialog(f, accounts, categories, { filtering = false }) { vm.filter.value = it }
}

@Composable
fun WalletsScreen(o: Overview?, checks: Map<String, ReconciliationState>, people: List<PersonBalance>, onPerson: (String) -> Unit, funds: List<FundBalance>, onFund: (String) -> Unit, onAddFund: () -> Unit, onOpen: (String) -> Unit, onAddAccount: () -> Unit) {
    if (o == null) return Loading()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = Pad, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val (liquid, cards) = o.accounts.filter { !it.archived }.partition { it.kind.isLiquid }
        if (liquid.isEmpty() && cards.isEmpty()) item { Empty(stringResource(R.string.no_accounts)) }
        listOf(R.string.liquid_accounts to liquid, R.string.credit_cards to cards, R.string.archived to o.accounts.filter { it.archived }).forEach { (title, list) ->
            if (list.isNotEmpty()) item { SectionTitle(stringResource(title)) }
            items(list, key = { it.id }) { a ->
                Panel(Modifier.clickableRow { onOpen(a.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.titleMedium)
                            Text(kindLabel(a.kind), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(reconciliationText(checks[a.id]), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val card = a.kind == AccountKind.CREDIT_CARD
                        Column(horizontalAlignment = Alignment.End) {
                            Text(money(if (card) Math.abs(a.balanceMinor) else a.balanceMinor), style = MaterialTheme.typography.titleMedium.merge(Tabular))
                            if (card) Text(stringResource(if (a.balanceMinor > 0) R.string.prepaid else R.string.owed), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        item { OutlinedButton(onAddAccount, Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.add_account)) } }
        item { SectionTitle(stringResource(R.string.funds)); Text(stringResource(R.string.funds_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(funds, key = { "f" + it.id }) { f -> FundRow(f) { onFund(f.id) } }
        item { TextButton(onAddFund) { Text(stringResource(R.string.add_fund)) } }
        if (people.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.people)) }
            items(people.filter { !it.archived || it.owesMe > 0 || it.iOwe > 0 }, key = { "p" + it.id }) { p -> PersonRow(p) { onPerson(p.id) } }
            val archived = people.filter { it.archived && it.owesMe == 0L && it.iOwe == 0L }
            items(archived, key = { "p" + it.id }) { p -> PersonRow(p) { onPerson(p.id) } }
        }
    }
}

@Composable
fun InsightsScreen(vm: LedgerViewModel, o: Overview?, budgets: List<BudgetProgress>, trend: List<MonthBar>, events: List<EventTotal>, onReviewMonth: () -> Unit, onEvent: (String) -> Unit, onAddEvent: () -> Unit, onBudget: (BudgetProgress?) -> Unit) {
    if (o == null) return Loading()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = Pad, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { val months by vm.months.collectAsStateWithLifecycle(); PeriodPicker(o.period, months) { vm.period.value = it } }
        item { Panel {
            Row { Metric(stringResource(R.string.income), o.totals.income, Modifier.weight(1f)); Metric(stringResource(R.string.personal_spending), o.totals.spending, Modifier.weight(1f)) }
            Row { Metric(stringResource(R.string.cash_in), o.totals.inflow, Modifier.weight(1f)); Metric(stringResource(R.string.cash_out), o.totals.outflow, Modifier.weight(1f)) }
            Text(stringResource(R.string.cashflow_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } }
        if (trend.any { it.income > 0 || it.spending > 0 }) item { Panel {
            Text(stringResource(R.string.trend_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            TrendChart(trend, o.period) { if (it in vm.months.value) vm.period.value = it }
        } }
        item { OutlinedButton(onReviewMonth, Modifier.fillMaxWidth()) { Text(stringResource(R.string.monthly_review)) } }
        item { SectionTitle(stringResource(R.string.budgets)) }
        if (budgets.isEmpty()) item { Text(stringResource(R.string.no_budgets), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(budgets, key = { "b" + it.scope }) { b -> BudgetRow(b) { onBudget(b) } }
        item { FilledTonalButton({ onBudget(null) }) { Text(stringResource(R.string.set_budget)) } }
        item { SectionTitle(stringResource(R.string.spending_by_category)) }
        if (o.categories.isEmpty()) item { Empty(stringResource(R.string.no_spending)) }
        // Bars show the share of everything spent. A category with more refunds than spending has no share.
        val spent = o.categories.sumOf { maxOf(0, it.totalMinor) }.coerceAtLeast(1)
        items(o.categories, key = { it.categoryId }) { c ->
            Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp)) {
                val share = maxOf(0, c.totalMinor).toDouble() / spent
                LabelledAmount(c.name, if (c.totalMinor <= 0) money(c.totalMinor) else stringResource(R.string.amount_share, money(c.totalMinor), if (share < .01) "<1" else "${Math.round(share * 100)}"))
                LinearProgressIndicator({ share.toFloat() }, Modifier.fillMaxWidth().height(8.dp), drawStopIndicator = {})
            }
        }
        item { SectionTitle(stringResource(R.string.events)); Text(stringResource(R.string.events_help), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(events, key = { "e" + it.id }) { e -> EventRow(e) { onEvent(e.id) } }
        item { FilledTonalButton(onAddEvent) { Text(stringResource(R.string.add_event)) } }
    }
}
