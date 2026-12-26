package com.example.hisaabkitaab.feature

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.core.ui.AccentColors
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.core.ui.WeightShape
import com.example.hisaabkitaab.core.ui.softPolygon
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.EditableEntry
import com.example.hisaabkitaab.domain.ledger.EntryType
import com.example.hisaabkitaab.domain.scale.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Where Home can lead. */
class HomeActions(
    val hide: () -> Unit, val inbox: () -> Unit, val settings: () -> Unit, val plan: () -> Unit, val regular: () -> Unit, val people: () -> Unit, val reviewMonth: () -> Unit,
    val seeAll: (Period) -> Unit, /** Days since the last good backup, once it is time for another. */ val backupDays: Int?, val backUp: () -> Unit, val addAccount: () -> Unit, val open: (ActivityRow) -> Unit, val reverse: (ActivityRow) -> Unit, val editAmount: (EditableEntry, String) -> Unit,
)

/** What makes one weight on a pan. */
enum class Grouping { CATEGORY, ACCOUNT, PLACE }

/** One weight and what it is made of. [totalMinor] is negative when refunds outweigh the spending. */
private class Group(val key: String, val name: String, val icon: ImageVector, val totalMinor: Long, val rows: List<ActivityRow>)

private val Edge = 16.dp
private val CardShape = RoundedCornerShape(16.dp)
@Composable private fun Modifier.card() = clip(CardShape).background(MaterialTheme.colorScheme.surfaceContainerLowest)
private val monthName: DateTimeFormatter get() = DateTimeFormatter.ofPattern("MMMM")

private fun EntryWeight.groupKey(by: Grouping, side: Side) = when (by) {
    Grouping.CATEGORY -> categoryId ?: "none"
    Grouping.ACCOUNT -> accountId ?: "none"
    Grouping.PLACE -> RuleEngine.normalize(title).ifEmpty { "category:" + categoryId }
} + "|" + side.name

@Composable
fun HomeScreen(vm: LedgerViewModel, o: Overview?, scale: Tarazu, pad: Pad, typing: Boolean, list: LazyListState, bottom: Dp, categories: List<CategoryEntity>, budgets: List<BudgetProgress>, pending: Int, plan: PlanView?, due: List<DueItem>, people: List<PersonBalance>, toReview: Period?, act: HomeActions) {
    if (o == null) return Loading()
    val a = LocalAccents.current
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val all by vm.months.collectAsStateWithLifecycle()
    val current = remember(all) { all.firstOrNull { LocalDate.now() in it } }
    val months = all.filter { current == null || it.start >= current.start.minusMonths(12) } // Home looks back one year; Insights has the rest.
    LaunchedEffect(o.period, months) { if (current != null && o.period.start < months.first().start) vm.period.value = current }
    val now = LocalDate.now() in o.period
    val named = o.period.start.format(monthName)
    var side by rememberSaveable { mutableStateOf<Side?>(null) }
    var by by rememberSaveable { mutableStateOf(Grouping.CATEGORY) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var openGroup by rememberSaveable { mutableStateOf<String?>(null) }
    val close = { opened = null; openGroup = null }
    LaunchedEffect(typing) { if (typing) { side = null; close() } }

    // Held still while an amount is being saved, so the outline on the pan turns into the weight in one go.
    val live by vm.weights.collectAsStateWithLifecycle()
    val held = remember { arrayOf(live) }
    if (!pad.saving) held[0] = live
    val entries = held[0]
    val arrived = pad.savedId != null && entries?.second?.any { it.id == pad.savedId } == true
    LaunchedEffect(arrived) { if (arrived) pad.savedId = null }
    val draft = if ((typing || pad.savedId != null) && !arrived) pad.draft else null
    val weights = remember(entries, by) { entries?.let { (p, l) -> p to l.flatMap { w -> listOfNotNull(
        w.income.takeIf { it != 0L }?.let { Weight(w.id, Side.INCOME, it, w.groupKey(by, Side.INCOME)) }, w.spending.takeIf { it != 0L }?.let { Weight(w.id, Side.SPENDING, it, w.groupKey(by, Side.SPENDING)) }) } } }

    val hidden = LocalHideAmounts.current
    val before = draft?.editing?.let { id -> entries?.second?.find { it.id == id } }
    val income = o.totals.income - (before?.income ?: 0) + (draft?.takeIf { it.side == Side.INCOME }?.minor ?: 0)
    val spending = o.totals.spending - (before?.spending ?: 0) + (draft?.takeIf { it.side == Side.SPENDING }?.minor ?: 0)
    val ahead = income - spending
    val verdict = when {
        hidden -> stringResource(R.string.amounts_hidden)
        income == 0L && spending == 0L -> stringResource(R.string.scale_empty)
        ahead == 0L -> stringResource(R.string.even)
        draft != null -> stringResource(if (ahead > 0) R.string.leaves_ahead else R.string.leaves_over, money(Math.abs(ahead)))
        now -> stringResource(if (ahead > 0) R.string.ahead_now else R.string.over_now, money(Math.abs(ahead)))
        else -> stringResource(if (ahead > 0) R.string.ahead_in else R.string.over_in, money(Math.abs(ahead)), named)
    }
    val h = haptics()
    val pick = { s: Side -> side = if (side == s) null else s; close() }

    val rowsFlow = remember(o.period, side != null) { if (side == null) null else vm.sideActivity(o.period) }
    val sideRows = rowsFlow?.collectAsStateWithLifecycle(null)?.value
    val counts = remember(entries, side) { if (side == null) emptyMap() else entries?.second.orEmpty().associate { it.id to if (side == Side.INCOME) it.income else it.spending } }
    val nobody = stringResource(R.string.no_account_used)
    val groups = side?.let { s -> sideRows?.let { rows -> remember(rows, entries, s, by, categories, o.accounts) {
        val row = rows.associateBy { it.id }
        entries?.second.orEmpty().filter { (counts[it.id] ?: 0L) != 0L && it.id in row }.groupBy { it.groupKey(by, s) }.map { (key, l) ->
            val category = categories.find { it.id == l[0].categoryId }
            val name = when (by) {
                Grouping.CATEGORY -> category?.name ?: row.getValue(l[0].id).categoryName.orEmpty()
                Grouping.ACCOUNT -> o.accounts.find { it.id == l[0].accountId }?.name ?: nobody
                Grouping.PLACE -> l.maxBy { it.createdAt }.title.ifBlank { category?.name.orEmpty() }
            }
            Group(key, name, if (by == Grouping.ACCOUNT) Icons.Outlined.AccountBalanceWallet else categoryIcon(l[0].categoryId), l.sumOf { counts.getValue(it.id) }, l.map { row.getValue(it.id) }.sortedByDescending { counts[it.id] })
        }.sortedWith(compareByDescending<Group> { it.totalMinor }.thenBy { it.name })
    } } }

    // Brings a side's list into view once it has loaded, with the pans still showing above it. Not again when returning to it.
    val near = with(LocalDensity.current) { 190.dp.roundToPx() }
    var broughtUp by rememberSaveable { mutableStateOf<Side?>(null) }
    LaunchedEffect(side, groups != null) { if (side == null) broughtUp = null else if (groups != null && broughtUp != side) { broughtUp = side; list.animateScrollToItem(1, -near) } }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = bottom + 16.dp)) {
            item(key = "scale") {
                Column(Modifier.fillMaxWidth().background(a.air).statusBarsPadding()) {
                    TopRow(o.period, months, hidden, pending, act) { vm.period.value = it; side = null; close() }
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Text(stringResource(if (now) R.string.recorded_balance else R.string.balance_now), color = a.airSoft, fontSize = 15.sp, lineHeight = 20.sp)
                        Balance(money(o.liquid))
                        Text(verdict, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, style = LocalTextStyle.current.merge(Tabular))
                    }
                    val says = if (hidden) verdict else stringResource(R.string.scale_says, money(income), money(spending)) + " " + verdict
                    Scale(scale, weights, draft, hidden, side, says) { h.pick(); pick(it) }
                    Box(Modifier.fillMaxWidth().height(4.dp).background(a.iron))
                }
            }
            // The pans are always income on the left, so their figures stay under them in right-to-left languages too.
            item(key = "sides") {
                val last by vm.before.collectAsStateWithLifecycle()
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(top = 12.dp).height(IntrinsicSize.Min).selectableGroup(), Arrangement.spacedBy(8.dp)) {
                        SideCard(R.string.income, o.totals.income, last?.let { it.first to it.second.income }, a.income, a.onIncome, side == Side.INCOME, Modifier.weight(1f)) { pick(Side.INCOME) }
                        SideCard(R.string.personal_spending, o.totals.spending, last?.let { it.first to it.second.spending }, a.spending, a.onSpending, side == Side.SPENDING, Modifier.weight(1f)) { pick(Side.SPENDING) }
                    }
                }
            }
            val s = side
            if (s != null) {
                item(key = "groupby") { GroupBy(s, by) { by = it; close() } }
                if (groups != null && groups.isEmpty()) item { EmptyCard(stringResource(if (s == Side.INCOME) R.string.no_income_yet else R.string.no_spending_yet)) }
                val largest = groups?.maxOfOrNull { it.totalMinor }?.coerceAtLeast(1) ?: 1
                val total = groups?.sumOf { it.totalMinor }?.coerceAtLeast(1) ?: 1
                groups?.forEachIndexed { i, g ->
                    item(key = "g" + g.key) {
                        GroupRow(vm, g, s, largest, total, counts, i == 0, i == groups.lastIndex, openGroup == g.key, opened, bottom, { opened = null; openGroup = if (openGroup == g.key) null else g.key }, { opened = if (opened == it) null else it }, act)
                    }
                }
            } else {
                item(key = "now") {
                    Column(Modifier.padding(horizontal = Edge).padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                        if (now && plan != null || o.owed != 0L) MoneyCard(plan.takeIf { now }, o.owed, act.plan)
                        if (pending > 0) Waiting(Icons.Outlined.Inbox, pluralStringResource(R.plurals.to_review, pending, pending), act.inbox)
                        if (now && act.backupDays != null && o.recent.size >= 5) Waiting(Icons.Outlined.Save, pluralStringResource(R.plurals.backup_due, act.backupDays, act.backupDays), act.backUp, R.string.back_up)
                        // A finished month to review is about today, so it would be misleading beside another month.
                        if (now && toReview != null) Waiting(Icons.Outlined.EventAvailable, stringResource(R.string.review_last_month, toReview.start.format(monthName)), act.reviewMonth)
                    }
                }
                item(key = "title") { Heading(if (now) stringResource(R.string.recent_activity) else stringResource(R.string.activity_in, named)) }
                if (o.accounts.none { !it.archived }) item { Box(Modifier.padding(horizontal = Edge)) { Empty(stringResource(R.string.no_accounts), stringResource(R.string.add_account), act.addAccount) } }
                else if (o.recent.isEmpty()) item { EmptyCard(stringResource(R.string.no_activity)) }
                o.recent.groupBy { it.epochDay }.forEach { (day, rows) ->
                    item(key = "d$day") { DayCard(vm, day, rows, opened, bottom, { opened = if (opened == it) null else it }, act) }
                }
                if (!now && o.recent.size >= 6) item { LinkText(stringResource(R.string.see_all), Modifier.padding(horizontal = 20.dp)) { act.seeAll(o.period) } }
                more(now, due, people, budgets, act)
            }
        }
        // The list passes behind the bar and ends there, rather than showing again underneath it.
        Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height((bottom - 46.dp).coerceAtLeast(0.dp)).background(MaterialTheme.colorScheme.background))
        // Keeps the clock readable while the list passes under it.
        Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(a.air))
    }
}

private fun LazyListScope.more(now: Boolean, due: List<DueItem>, people: List<PersonBalance>, budgets: List<BudgetProgress>, act: HomeActions) {
    val soon = due.filter { it.dueDay <= LocalDate.now().toEpochDay() + 14 }
    val side = Modifier.padding(horizontal = Edge)
    if (now && soon.isNotEmpty()) {
        item { Heading(stringResource(R.string.coming_up)) }
        item { Column(side.fillMaxWidth().card().padding(horizontal = 14.dp)) {
            soon.take(3).forEachIndexed { i, d -> if (i > 0) Rule(); DueRow(d, act.regular) }
            if (soon.size > 3) { Rule(); LinkText(pluralStringResource(R.plurals.more_due, soon.size - 3, soon.size - 3), Modifier.fillMaxWidth(), act.regular) }
        } }
    }
    val owedToMe = people.sumOf { it.owesMe }; val iOwe = people.sumOf { it.iOwe }
    if (now && (owedToMe > 0 || iOwe > 0)) item {
        Column(side.padding(top = 16.dp).fillMaxWidth().card().clickableRow(act.people).padding(14.dp), Arrangement.spacedBy(8.dp)) {
            Row { Metric(stringResource(R.string.owed_to_you), owedToMe, Modifier.weight(1f)); Metric(stringResource(R.string.you_owe_total), iOwe, Modifier.weight(1f)) }
            Text(stringResource(R.string.owed_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (budgets.isNotEmpty()) {
        item { Heading(stringResource(R.string.budgets)) }
        item { Column(side.fillMaxWidth().card().padding(horizontal = 14.dp, vertical = 4.dp)) { budgets.take(3).forEachIndexed { i, b -> if (i > 0) Rule(); BudgetRow(b) {} } } }
    }
}

@Composable private fun Rule(start: Dp = 0.dp) = Box(Modifier.padding(start = start).fillMaxWidth().height(1.dp).background(LocalAccents.current.rule))

@Composable private fun Heading(text: String) =
    Text(text, Modifier.padding(horizontal = 20.dp).padding(top = 24.dp, bottom = 10.dp).semantics { heading() }, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)

@Composable private fun EmptyCard(text: String) =
    Text(text, Modifier.padding(horizontal = Edge).fillMaxWidth().card().padding(horizontal = 14.dp, vertical = 18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp)

@Composable
private fun LinkText(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.clip(RoundedCornerShape(8.dp)).clickableRow(onClick).heightIn(min = 48.dp), Alignment.CenterStart) { Text(text, color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }

/** The month is the title. The year shows once it is needed to tell. */
@Composable
private fun TopRow(p: Period, months: List<Period>, hidden: Boolean, pending: Int, act: HomeActions, onPick: (Period) -> Unit) {
    val before = months.lastOrNull { it.start < p.start }; val after = months.firstOrNull { it.start > p.start }
    val arrows = before != null || after != null
    val full = p.start.format(DateTimeFormatter.ofPattern("MMMM yyyy")); val day = DateTimeFormatter.ofPattern("d MMM")
    val title = if (p.start.dayOfMonth != 1) "${p.start.format(day)} – ${p.endExclusive.minusDays(1).format(day)}" else p.start.format(DateTimeFormatter.ofPattern(if (p.start.year == LocalDate.now().year) "MMMM" else "MMM yyyy"))
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (arrows) 4.dp else 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
        if (arrows) IconButton({ before?.let(onPick) }, enabled = before != null) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.previous_month)) }
        Text(title, Modifier.weight(1f, false).semantics { heading(); contentDescription = full; liveRegion = LiveRegionMode.Polite }, autoSize = TextAutoSize.StepBased(15.sp, 23.sp, 1.sp), maxLines = 1, fontWeight = FontWeight.Bold, letterSpacing = (-.01).em)
        if (arrows) IconButton({ after?.let(onPick) }, enabled = after != null) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.next_month)) }
        }
        IconButton(act.hide) { Icon(if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, stringResource(if (hidden) R.string.show_amounts else R.string.hide_amounts)) }
        IconButton(act.inbox) { BadgedBox({ if (pending > 0) CompactText { Badge(containerColor = LocalAccents.current.spending, contentColor = LocalAccents.current.onSpending) { Text("$pending") } } }) { Icon(Icons.Outlined.Inbox, stringResource(R.string.review_inbox)) } }
        IconButton(act.settings) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings)) }
    }
}

/** The one figure that leads. "Rs." is smaller, and the whole line shrinks before it would wrap. */
@Composable
private fun Balance(text: String) {
    val sign = text.substringBefore("Rs. ", ""); val rest = text.substringAfter("Rs. ")
    Text(buildAnnotatedString { append(sign); withStyle(SpanStyle(fontSize = .5.em, fontWeight = FontWeight.SemiBold, letterSpacing = 0.em)) { append("Rs. ") }; append(rest) },
        Modifier.fillMaxWidth(), autoSize = TextAutoSize.StepBased(20.sp, 44.sp, 1.sp), maxLines = 1, lineHeight = 1.05.em, fontWeight = FontWeight.Bold, letterSpacing = (-.02).em, style = LocalTextStyle.current.merge(Tabular))
}

@Composable
private fun SideCard(label: Int, minor: Long, last: Pair<Period, Long>?, color: Color, onColor: Color, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val fill by animateColorAsState(if (on) color else MaterialTheme.colorScheme.surfaceContainerLowest, tween(160), label = "side")
    val ink by animateColorAsState(if (on) onColor else MaterialTheme.colorScheme.onSurface, tween(160), label = "ink")
    val turn by animateFloatAsState(if (on) 180f else 0f, tween(220), label = "turn")
    val h = haptics()
    val quiet = if (on) ink else MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxHeight().clip(CardShape).background(fill).toggleable(on, role = Role.Button) { h.pick(); onClick() }.heightIn(min = 100.dp).padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp, 11.dp).background(if (on) onColor else color, WeightShape))
            Text(stringResource(label), Modifier.padding(start = 6.dp), color = quiet, fontSize = 15.sp, lineHeight = 20.sp)
        }
        CompositionLocalProvider(LocalContentColor provides ink) { Figure(money(minor), 21) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val change = last?.let { (p, v) -> val month = p.start.format(DateTimeFormatter.ofPattern("MMM")); val d = minor - v
                if (LocalHideAmounts.current) "" else if (d == 0L) stringResource(R.string.same_as, month) else stringResource(if (d > 0) R.string.over_before else R.string.under_before, money(Math.abs(d)).removePrefix("Rs. "), month) }
            Text(change.orEmpty(), Modifier.weight(1f), color = quiet, fontSize = 14.sp, lineHeight = 18.sp, style = LocalTextStyle.current.merge(Tabular))
            Icon(Icons.Outlined.ExpandMore, null, Modifier.size(20.dp).rotate(turn), quiet)
        }
    }
}

@Composable
private fun Figure(text: String, size: Int = 21) = Text(text, Modifier.fillMaxWidth(), autoSize = TextAutoSize.StepBased(13.sp, size.sp, .5.sp), maxLines = 1, fontWeight = FontWeight.SemiBold, lineHeight = 1.32.em, style = LocalTextStyle.current.merge(Tabular))

/** What can be spent and what is already owed, together. */
@Composable
private fun MoneyCard(p: PlanView?, owed: Long, onPlan: () -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    @Composable fun line(icon: ImageVector, text: String, modifier: Modifier = Modifier, end: @Composable () -> Unit) = Row(modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), soft); Text(text, Modifier.weight(1f), fontSize = 15.sp, lineHeight = 20.sp); end() }
    Column(Modifier.fillMaxWidth().card()) {
        if (p != null) {
            Column(Modifier.padding(horizontal = 14.dp).padding(top = 14.dp, bottom = 12.dp), Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) { Text(stringResource(R.string.available_to_spend), color = soft, fontSize = 15.sp, lineHeight = 20.sp); Figure(money(p.plan.available)) }
                    Column(Modifier.weight(1f).padding(start = 18.dp)) { Text(stringResource(R.string.per_day), color = soft, fontSize = 15.sp, lineHeight = 20.sp); Figure(money(p.plan.daily)) }
                }
                if (p.plan.shortfall > 0) Text(stringResource(R.string.shortfall, money(p.plan.shortfall)), color = MaterialTheme.colorScheme.error, fontSize = 15.sp, lineHeight = 20.sp)
                if (p.plan.limitedByBudget) Text(stringResource(R.string.per_day_budget), color = soft, fontSize = 14.sp, lineHeight = 19.sp)
            }
            Rule()
        }
        if (owed != 0L) line(Icons.Outlined.CreditCard, stringResource(R.string.owed_on_cards)) { Text(money(owed), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, style = LocalTextStyle.current.merge(Tabular)) }
        if (p != null) line(Icons.Outlined.Event, pluralStringResource(R.plurals.days_left, p.plan.days, p.plan.days, LocalDate.ofEpochDay(p.lastDay).format(DateTimeFormatter.ofPattern("d MMM"))), Modifier.clickableRow(onPlan)) {
            Text(stringResource(R.string.see_calculation), color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
    }
}

/** Something that needs the user, with the one thing to do about it. */
@Composable
private fun Waiting(icon: ImageVector, text: String, onReview: () -> Unit, action: Int = R.string.review) =
    Row(Modifier.fillMaxWidth().card().padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
        Button(onReview, Modifier.heightIn(min = 44.dp), shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 18.dp)) { Text(stringResource(action), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
    }

@Composable
private fun GroupBy(side: Side, by: Grouping, onPick: (Grouping) -> Unit) { val h = haptics()
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 10.dp).horizontalScroll(rememberScrollState()).padding(horizontal = Edge).selectableGroup(), Arrangement.spacedBy(8.dp)) {
        Grouping.entries.forEach { g ->
            val on = g == by
            Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest).selectable(on, role = Role.RadioButton) { h.pick(); onPick(g) }.heightIn(min = 48.dp).padding(horizontal = 16.dp), Alignment.Center) {
                Text(stringResource(when (g) { Grouping.CATEGORY -> R.string.group_category; Grouping.ACCOUNT -> R.string.group_account; Grouping.PLACE -> if (side == Side.INCOME) R.string.group_place_income else R.string.group_place }),
                    color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium)
            }
        }
    }
}

/** The icon on a weight. The heavier the group, the bigger its weight. */
@Composable
private fun WeightTile(icon: ImageVector, fill: Color, part: Float = 1f) = Box(Modifier.size(46.dp, 42.dp), Alignment.Center) {
    val k = .6f + .4f * sqrt(part.coerceIn(0f, 1f))
    Box(Modifier.size(46.dp * k, 42.dp * k).background(fill, WeightShape))
    Icon(icon, null, Modifier.size((12 + 9 * k).dp))
}

/** A row in a card that is spread over several list items, so long lists stay smooth. */
@Composable
private fun Modifier.slice(first: Boolean, last: Boolean): Modifier {
    val r = 16.dp
    return clip(RoundedCornerShape(if (first) r else 0.dp, if (first) r else 0.dp, if (last) r else 0.dp, if (last) r else 0.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest)
}

@Composable
private fun GroupRow(vm: LedgerViewModel, g: Group, side: Side, largest: Long, total: Long, counts: Map<String, Long>, first: Boolean, last: Boolean, open: Boolean, opened: String?, bottom: Dp, onToggle: () -> Unit, onOpen: (String) -> Unit, act: HomeActions) {
    val a = LocalAccents.current
    val hidden = LocalHideAmounts.current
    val turn by animateFloatAsState(if (open) 180f else 0f, tween(220), label = "turn")
    val percent = Math.round(g.totalMinor * 100.0 / total).toInt()
    val only = g.rows.singleOrNull()
    val note = listOfNotNull(only?.title?.takeIf { it.isNotBlank() && it != g.name } ?: only?.let { shortDay(it.epochDay) } ?: pluralStringResource(R.plurals.entries, g.rows.size, g.rows.size),
        if (hidden || g.totalMinor <= 0) null else if (percent < 1) stringResource(R.string.share_small) else stringResource(R.string.share, percent)).joinToString(", ")
    Column(Modifier.padding(horizontal = Edge).fillMaxWidth().slice(first, last)) {
        if (!first) Rule(72.dp)
        Row(Modifier.fillMaxWidth().clickableRow(onToggle).semantics { if (open) collapse { onToggle(); true } else expand { onToggle(); true } }.heightIn(min = 64.dp).padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            WeightTile(g.icon, if (side == Side.INCOME) a.incomeTint else a.spendingTint, if (hidden) .5f else g.totalMinor.toFloat() / largest)
            Column(Modifier.weight(1f)) { Text(g.name, fontSize = 16.sp, lineHeight = 22.sp); Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, lineHeight = 20.sp) }
            Text((if (g.totalMinor < 0) "−" else "") + money(Math.abs(g.totalMinor)).removePrefix("Rs. "), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = LocalTextStyle.current.merge(Tabular))
            Icon(Icons.Outlined.ExpandMore, null, Modifier.size(20.dp).rotate(turn), MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(open, enter = expandVertically(tween(220)) + fadeIn(tween(160)), exit = shrinkVertically(tween(180)) + fadeOut(tween(100))) {
            Column(Modifier.padding(start = 72.dp, end = 14.dp)) {
                if (only != null) RowActions(vm, only, bottom, act)
                else g.rows.forEach { r -> EntryLine(vm, r, counts[r.id], opened == r.id, bottom, { onOpen(r.id) }, act, leading = null) }
            }
        }
    }
}

@Composable
private fun DayCard(vm: LedgerViewModel, day: Long, rows: List<ActivityRow>, opened: String?, bottom: Dp, onOpen: (String) -> Unit, act: HomeActions) = Column(Modifier.padding(horizontal = Edge).padding(bottom = 14.dp)) {
    Text(shortDay(day), Modifier.padding(start = 4.dp, bottom = 6.dp).semantics { heading() }, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    Column(Modifier.fillMaxWidth().card()) {
        rows.forEachIndexed { i, r ->
            if (i > 0) Rule(72.dp)
            Box(Modifier.padding(horizontal = 14.dp)) { EntryLine(vm, r, null, opened == r.id, bottom, { onOpen(r.id) }, act, leading = { WeightTile(entryIcon(r), if (r.type == EntryType.INCOME || r.type == EntryType.REFUND) LocalAccents.current.incomeTint else LocalAccents.current.tile) }) }
        }
    }
}

/** "Today", "2 Dec", or "2 Dec 2025" once the year is needed to tell. */
@Composable
private fun shortDay(epochDay: Long): String {
    val day = LocalDate.ofEpochDay(epochDay); val today = LocalDate.now()
    return if (day == today || day == today.minusDays(1)) dayLabel(epochDay) else day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMM" else "d MMM yyyy"))
}

@Composable
private fun EntryLine(vm: LedgerViewModel, r: ActivityRow, /** What it adds to the side being shown: a share of a split bill, or the fee of a transfer. */ counts: Long?, open: Boolean, bottom: Dp, onToggle: () -> Unit, act: HomeActions, leading: @Composable (() -> Unit)?) {
    val type = typeLabel(r.type)
    val title = r.title.ifBlank { r.categoryName ?: type }
    val moneyIn = r.type == EntryType.INCOME || r.type == EntryType.REFUND
    val plainType = r.type == EntryType.EXPENSE || r.type == EntryType.INCOME || type == title
    // In a day's card the day is above it, so the category takes its place; inside a group it is the other way round.
    val note = listOfNotNull(if (counts != null) shortDay(r.epochDay) else r.categoryName?.takeIf { it != title }, type.takeIf { !plainType }, r.people, r.accountNames).joinToString(", ")
    Column {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickableRow(onToggle).semantics { if (open) collapse { onToggle(); true } else expand { onToggle(); true } }.heightIn(min = if (leading == null) 54.dp else 64.dp).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            leading?.invoke()
            Column(Modifier.weight(1f)) { Text(title, fontSize = 16.sp, lineHeight = 22.sp); if (note.isNotEmpty()) Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, lineHeight = 20.sp) }
            val sign = if (counts == null) signOf(r) else if ((counts > 0) == (r.type == EntryType.INCOME)) "+" else "−"
            Text(sign + money(Math.abs(counts ?: r.amountMinor)).removePrefix("Rs. "), color = if (moneyIn) LocalAccents.current.income else MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = LocalTextStyle.current.merge(Tabular))
        }
        AnimatedVisibility(open, enter = expandVertically(tween(200)) + fadeIn(tween(160)), exit = shrinkVertically(tween(160)) + fadeOut(tween(100))) { Box(Modifier.padding(start = if (leading == null) 0.dp else 58.dp)) { RowActions(vm, r, bottom, act) } }
    }
}

@Composable
private fun RowActions(vm: LedgerViewModel, r: ActivityRow, bottom: Dp, act: HomeActions) {
    val title = r.title.ifBlank { r.categoryName ?: typeLabel(r.type) }
    // Only plain entries have just an amount to change, and one that was checked against a statement opens with its warning instead.
    val edit by produceState<EditableEntry?>(null, r.id) { value = vm.editable(r.id)?.takeIf { (r.type == EntryType.EXPENSE || r.type == EntryType.INCOME) && !vm.touchesReconciled(r.id) } }
    // Near the bottom these would open behind the bar or the message above it, so the list moves up to show them.
    val view = remember { BringIntoViewRequester() }
    val reach = with(LocalDensity.current) { (bottom + 136.dp).toPx() }
    LaunchedEffect(Unit) { view.bringIntoView(Rect(0f, 0f, 1f, reach)) }
    FlowRow(Modifier.bringIntoViewRequester(view).padding(top = 2.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        @Composable fun action(label: Int, onClick: () -> Unit) = Box(Modifier.clip(RoundedCornerShape(12.dp)).background(LocalAccents.current.tile).clickableRow(onClick).heightIn(min = 48.dp).padding(horizontal = 14.dp), Alignment.Center) { Text(stringResource(label), fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        edit?.let { e -> action(R.string.edit_amount) { act.editAmount(e, title) } }
        action(R.string.reverse) { act.reverse(r) }
        action(R.string.details) { act.open(r) }
    }
}

private fun entryIcon(r: ActivityRow) = when (r.type) {
    EntryType.EXPENSE -> Icons.Outlined.ShoppingBag; EntryType.INCOME -> Icons.Outlined.Payments
    EntryType.TRANSFER, EntryType.CARD_PAYMENT -> Icons.Outlined.SwapHoriz; EntryType.REFUND -> Icons.AutoMirrored.Outlined.Undo
    EntryType.OPENING, EntryType.ADJUSTMENT -> Icons.Outlined.Tune; else -> Icons.Outlined.Group
}

/** Matches the built-in categories; one the user made shares its parent's icon or gets a tag. */
fun categoryIcon(id: String?): ImageVector = when (id) {
    null -> Icons.Outlined.Group
    "food.groceries" -> Icons.Outlined.ShoppingBasket; "food.coffee" -> Icons.Outlined.LocalCafe
    "transport.fuel" -> Icons.Outlined.LocalGasStation; "transport.maintenance" -> Icons.Outlined.Build; "transport.parking" -> Icons.Outlined.LocalParking
    "bills.phone" -> Icons.Outlined.Wifi; "bills.subscriptions" -> Icons.Outlined.Subscriptions
    "income.salary", "income.allowance" -> Icons.Outlined.Payments; "income.freelance" -> Icons.Outlined.WorkOutline; "income.gift" -> Icons.Outlined.CardGiftcard
    else -> when (id.substringBefore('.')) {
        "food" -> Icons.Outlined.Restaurant; "transport" -> Icons.Outlined.DirectionsCar; "bills" -> Icons.Outlined.Receipt; "shopping" -> Icons.Outlined.ShoppingBag
        "health" -> Icons.Outlined.MedicalServices; "education" -> Icons.Outlined.School; "entertainment" -> Icons.Outlined.LocalActivity; "housing" -> Icons.Outlined.HomeWork
        "travel" -> Icons.Outlined.Flight; "gifts" -> Icons.Outlined.CardGiftcard; "fees" -> Icons.Outlined.AccountBalance; "income" -> Icons.Outlined.Payments; else -> Icons.AutoMirrored.Outlined.Label
    }
}

// Drawn in the units of a 360 by 214 picture and scaled to the width there is.
private const val W = 360f
private const val H = 214f
private const val ARM = 110f
private const val PIVOT = 58f

private fun hang(angle: Float, s: Side): Offset {
    val f = if (s == Side.INCOME) -1 else 1; val r = angle * PI.toFloat() / 180
    return Offset(W / 2 + f * ARM * cos(r), PIVOT + f * ARM * sin(r))
}

@Composable
internal fun Scale(scale: Tarazu, weights: Pair<Period, List<Weight>>?, draft: Draft?, hidden: Boolean, chosen: Side?, says: String, onSide: (Side) -> Unit) {
    val a = LocalAccents.current
    val resolver = LocalContext.current.contentResolver
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(weights, draft, hidden) {
        val (period, all) = weights ?: return@LaunchedEffect
        scale.load(period, all, draft, hidden)
        // Animations turned off on the phone: show the result at once.
        if (android.provider.Settings.Global.getFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) { scale.settle(); frame++; return@LaunchedEffect }
        var last = withFrameNanos { it }
        var busy = true
        while (busy) withFrameNanos { t -> if (t > last) { busy = scale.step((t - last) / 1e9f); last = t; frame++ } }
    }
    val pans = remember { panPath() }
    val beam = remember { beamPath() }
    val foot = remember { Path().apply { moveTo(132f, H); cubicTo(132f, 206f, 158f, 202f, 180f, 202f); cubicTo(202f, 202f, 228f, 206f, 228f, H); close() } }
    val post = remember { Path().apply { moveTo(176f, PIVOT); lineTo(184f, PIVOT); lineTo(187f, 204f); lineTo(173f, 204f); close() } }
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Canvas(Modifier.widthIn(max = 440.dp).fillMaxWidth().aspectRatio(W / H).semantics { contentDescription = says; role = Role.Image }
            .pointerInput(Unit) { detectTapGestures { p ->
                val k = size.width / W
                Side.entries.find { s -> val c = hang(scale.angle, s); Rect(c.x - 60, c.y + 6, c.x + 60, c.y + 122).contains(p / k) }?.let(onSide)
            } }) {
            frame // Read here, so a new position only redraws the picture.
            withTransform({ scale(size.width / W, size.width / W, Offset.Zero) }) {
                drawArc(a.thread, 227f, 86f, false, Offset(136f, 14f), Size(88f, 88f), style = Stroke(2f, cap = StrokeCap.Round))
                drawLine(a.iron, Offset(180f, 9f), Offset(180f, 18f), 3f, StrokeCap.Round)
                drawPath(post, a.iron); drawPath(foot, a.iron)
                Side.entries.forEach { s -> val c = hang(scale.angle, s); withTransform({ translate(c.x, c.y); rotate(scale.swing(s), Offset.Zero) }) { pan(scale.layers(s), s, chosen != null && chosen != s, a, pans) } }
                withTransform({ translate(W / 2, PIVOT); rotate(scale.angle, Offset.Zero) }) {
                    drawPath(beam, a.iron)
                    drawCircle(a.iron, 5.5f, Offset(-ARM, 0f)); drawCircle(a.iron, 5.5f, Offset(ARM, 0f)); drawCircle(a.air, 4.5f, Offset.Zero)
                }
            }
        }
    }
}

private fun beamPath() = Path().apply {
    moveTo(-2.4f, -6f); lineTo(0f, -36f); lineTo(2.4f, -6f); close()
    moveTo(-113f, -2.5f); lineTo(-14f, -7f); quadraticTo(0f, -13f, 14f, -7f); lineTo(113f, -2.5f); lineTo(113f, 2.5f); lineTo(14f, 6f); quadraticTo(0f, 10f, -14f, 6f); lineTo(-113f, 2.5f); close()
}
private fun panPath() = Path().apply { moveTo(-49f, 99f); cubicTo(-38f, 119f, 38f, 119f, 49f, 99f); close() }

/** Cut corners like the iron weights in a shop, and wider the heavier it is. */
private fun weight(layer: Layer, gap: Float): Path? {
    val h = layer.height - gap
    if (h <= .3f) return null
    val half = 27 + 15 * kotlin.math.sqrt((layer.height / 40).coerceAtMost(1f)); val cut = minOf(6f, h / 2)
    val top = 96 - layer.base - layer.height - layer.lift + gap; val end = top + h
    return Path().apply { softPolygon(listOf(Offset(-half + cut, top), Offset(half - cut, top), Offset(half, top + cut), Offset(half, end - cut), Offset(half - cut, end), Offset(-half + cut, end), Offset(-half, end - cut), Offset(-half, top + cut)), 1.6f) }
}

private fun DrawScope.pan(layers: List<Layer>, side: Side, quiet: Boolean, a: AccentColors, bowl: Path) {
    listOf(-51f, 0f, 51f).forEach { drawLine(a.thread, Offset.Zero, Offset(it, 97f), 1.6f) }
    val (one, two) = if (side == Side.INCOME) a.income to a.incomeAlt else a.spending to a.spendingAlt
    layers.forEachIndexed { n, l ->
        val shape = weight(l, if (l.height > 5) 1.5f else .7f) ?: return@forEachIndexed
        if (l.ghost) { drawPath(shape, a.air); drawPath(shape, one, style = Stroke(1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f)))) }
        else drawPath(shape, (if (n % 2 == 0) one else two).let { if (quiet) lerp(it, a.air, .62f) else it }, alpha = l.alpha.coerceIn(0f, 1f))
    }
    drawPath(bowl, a.iron)
    drawRoundRect(a.iron, Offset(-56f, 96f), Size(112f, 5f), CornerRadius(2.5f))
    drawCircle(a.iron, 5f, Offset.Zero, style = Stroke(3f))
}
