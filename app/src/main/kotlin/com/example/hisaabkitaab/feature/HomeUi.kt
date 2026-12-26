package com.example.hisaabkitaab.feature

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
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
import com.example.hisaabkitaab.core.ui.AccentColors
import com.example.hisaabkitaab.core.ui.LocalAccents
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.EditableEntry
import com.example.hisaabkitaab.domain.ledger.EntryType
import com.example.hisaabkitaab.domain.scale.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Where Home can lead. */
class HomeActions(
    val hide: () -> Unit, val inbox: () -> Unit, val settings: () -> Unit, val plan: () -> Unit, val regular: () -> Unit, val people: () -> Unit, val reviewMonth: () -> Unit,
    val seeAll: (com.example.hisaabkitaab.core.time.Period) -> Unit, val addAccount: () -> Unit, val open: (ActivityRow) -> Unit, val reverse: (ActivityRow) -> Unit, val editAmount: (EditableEntry, String) -> Unit,
)

@Composable
fun HomeScreen(vm: LedgerViewModel, o: Overview?, scale: Tarazu, pad: Pad, typing: Boolean, list: LazyListState, bottom: Dp, budgets: List<BudgetProgress>, pending: Int, plan: PlanView?, due: List<DueItem>, people: List<PersonBalance>, toReview: com.example.hisaabkitaab.core.time.Period?, act: HomeActions) {
    if (o == null) return Loading()
    val a = LocalAccents.current
    val all by vm.months.collectAsStateWithLifecycle()
    val current = remember(all) { all.firstOrNull { LocalDate.now() in it } }
    val months = all.filter { current == null || it.start >= current.start.minusMonths(12) } // Home looks back one year; Insights has the rest.
    LaunchedEffect(o.period, months) { if (current != null && o.period.start < months.first().start) vm.period.value = current }
    val now = LocalDate.now() in o.period
    val named = o.period.start.format(DateTimeFormatter.ofPattern("MMMM"))
    var side by rememberSaveable { mutableStateOf<Side?>(null) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(typing) { if (typing) { side = null; opened = null } }

    // Held still while an amount is being saved, so the outline on the pan turns into the weight in one go.
    val live by vm.weights.collectAsStateWithLifecycle()
    val held = remember { arrayOf(live) }
    if (!pad.saving) held[0] = live
    val weights = held[0]
    val arrived = pad.savedId != null && weights?.second?.any { it.id == pad.savedId } == true
    LaunchedEffect(arrived) { if (arrived) pad.savedId = null }
    val draft = if ((typing || pad.savedId != null) && !arrived) pad.draft else null

    val hidden = LocalHideAmounts.current
    val before = draft?.editing?.let { id -> weights?.second?.find { it.id == id } }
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
    val pick = { s: Side -> side = if (side == s) null else s; opened = null }

    val rowsFlow = remember(o.period, side != null) { if (side == null) null else vm.sideActivity(o.period) }
    val sideRows = rowsFlow?.collectAsStateWithLifecycle(null)?.value
    val by = remember(weights, side) { if (side == null) emptyMap() else weights?.second.orEmpty().associate { it.id to if (side == Side.INCOME) it.income else it.spending } }
    val shown = side.let { s ->
        if (s == null) o.recent else {
            sideRows?.filter { (by[it.id] ?: 0L) != 0L }?.sortedByDescending { by[it.id] }
        }
    }

    // Brings a side's list into view once it has loaded, with the pans still showing above it. Not again when returning to it.
    val near = with(LocalDensity.current) { 150.dp.roundToPx() }
    var broughtUp by rememberSaveable { mutableStateOf<Side?>(null) }
    LaunchedEffect(side, shown != null) { if (side == null) broughtUp = null else if (shown != null && broughtUp != side) { broughtUp = side; list.animateScrollToItem(1, -near) } }

    Box(Modifier.fillMaxSize().background(a.counter)) {
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = bottom + 16.dp)) {
            item(key = "scale") {
                Column(Modifier.fillMaxWidth().background(a.air).statusBarsPadding()) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 20.dp, end = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF17684E)), Alignment.Center) { Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(54.dp)) }
                        Text(stringResource(R.string.app_name), Modifier.weight(1f).semantics { heading() }, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Row {
                            IconButton(act.inbox) { BadgedBox({ if (pending > 0) CompactText { Badge { Text("$pending") } } }) { Icon(Icons.Outlined.Inbox, stringResource(R.string.review_inbox)) } }
                            IconButton(act.settings) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings)) }
                        }
                    }
                    MonthRow(o.period, months, hidden, act.hide) { vm.period.value = it; opened = null; side = null }
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Text(stringResource(if (now) R.string.recorded_balance else R.string.balance_now), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, lineHeight = 20.sp)
                        Balance(money(o.liquid))
                        Text(verdict, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, style = LocalTextStyle.current.merge(Tabular))
                    }
                    val says = if (hidden) verdict else stringResource(R.string.scale_says, money(income), money(spending)) + " " + verdict
                    Scale(scale, weights, draft, hidden, says, pick)
                    Box(Modifier.fillMaxWidth().height(4.dp).background(a.iron))
                }
            }
            // The pans are always income on the left, so their figures stay under them in right-to-left languages too.
            item(key = "sides") {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        SideTotal(R.string.income, o.totals.income, a.income, side == Side.INCOME, Modifier.weight(1f)) { pick(Side.INCOME) }
                        SideTotal(R.string.personal_spending, o.totals.spending, a.spending, side == Side.SPENDING, Modifier.weight(1f)) { pick(Side.SPENDING) }
                    }
                }
            }
            item(key = "now") {
                Column(Modifier.padding(horizontal = 20.dp).padding(top = 12.dp), Arrangement.spacedBy(4.dp)) {
                    if (now && plan != null) PlanFigures(plan, act.plan)
                    if (o.owed != 0L) Text(stringResource(R.string.card_owed, money(o.owed)), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                    if (pending > 0) Waiting(pluralStringResource(R.plurals.to_review, pending, pending), act.inbox)
                    // A finished month to review is about today, so it would be misleading beside another month.
                    if (now && toReview != null) Waiting(stringResource(R.string.review_last_month, toReview.start.format(DateTimeFormatter.ofPattern("MMMM"))), act.reviewMonth)
                }
            }
            item(key = "title") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 16.dp).heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Text(when (side) {
                        null -> if (now) stringResource(R.string.recent_activity) else stringResource(R.string.activity_in, named)
                        Side.INCOME -> if (now) stringResource(R.string.income_now) else stringResource(R.string.income_in, named)
                        Side.SPENDING -> if (now) stringResource(R.string.spending_now) else stringResource(R.string.spending_in, named)
                    }, Modifier.weight(1f).semantics { heading() }, fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
                    if (side != null) LinkText(stringResource(R.string.show_all)) { side = null; opened = null }
                }
            }
            when {
                o.accounts.none { !it.archived } -> item { Empty(stringResource(R.string.no_accounts), stringResource(R.string.add_account), act.addAccount) }
                shown == null -> Unit
                shown.isEmpty() -> item { Text(stringResource(when (side) { null -> R.string.no_activity; Side.INCOME -> R.string.no_income_yet; Side.SPENDING -> R.string.no_spending_yet }), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                else -> items(shown, key = { it.id }) { r -> HomeRow(vm, r, by[r.id], opened == r.id, bottom, { opened = if (opened == r.id) null else r.id }, act) }
            }
            if (side == null && !now && o.recent.size >= 6) item { LinkText(stringResource(R.string.see_all), Modifier.padding(horizontal = 20.dp)) { act.seeAll(o.period) } }
            if (side == null) more(now, due, people, budgets, act)
        }
        // The list passes behind the bar and ends there, rather than showing again underneath it.
        Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height((bottom - 46.dp).coerceAtLeast(0.dp)).background(a.counter))
        // Keeps the clock readable while the list passes under it.
        Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(a.air))
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.more(now: Boolean, due: List<DueItem>, people: List<PersonBalance>, budgets: List<BudgetProgress>, act: HomeActions) {
    val soon = due.filter { it.dueDay <= LocalDate.now().toEpochDay() + 14 }
    val side = Modifier.padding(horizontal = 20.dp)
    if (now && soon.isNotEmpty()) {
        item { Column(side.padding(top = 8.dp)) { SectionTitle(stringResource(R.string.coming_up)) } }
        items(soon.take(3), key = { "u${it.item.id}${it.dueDay}" }) { Box(side) { DueRow(it, act.regular) } }
        if (soon.size > 3) item { LinkText(pluralStringResource(R.plurals.more_due, soon.size - 3, soon.size - 3), side, act.regular) }
    }
    val owedToMe = people.sumOf { it.owesMe }; val iOwe = people.sumOf { it.iOwe }
    if (now && (owedToMe > 0 || iOwe > 0)) item {
        Column(side.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LocalAccents.current.tint).clickableRow(act.people).padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Row { Metric(stringResource(R.string.owed_to_you), owedToMe, Modifier.weight(1f)); Metric(stringResource(R.string.you_owe_total), iOwe, Modifier.weight(1f)) }
            Text(stringResource(R.string.owed_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (budgets.isNotEmpty()) {
        item { Column(side.padding(top = 8.dp)) { SectionTitle(stringResource(R.string.budgets)) } }
        items(budgets.take(3), key = { "b" + it.scope }) { Box(side) { BudgetRow(it) {} } }
    }
}

@Composable
private fun LinkText(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.clip(RoundedCornerShape(8.dp)).clickableRow(onClick).heightIn(min = 48.dp), Alignment.CenterStart) { Text(text, color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }

@Composable
private fun MonthRow(p: com.example.hisaabkitaab.core.time.Period, months: List<com.example.hisaabkitaab.core.time.Period>, hidden: Boolean, onHide: () -> Unit, onPick: (com.example.hisaabkitaab.core.time.Period) -> Unit) {
    val before = months.lastOrNull { it.start < p.start }; val after = months.firstOrNull { it.start > p.start }
    val day = DateTimeFormatter.ofPattern("d MMM")
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (p.start.dayOfMonth == 1) p.start.format(DateTimeFormatter.ofPattern("MMMM yyyy")) else "${p.start.format(day)} – ${p.endExclusive.minusDays(1).format(DateTimeFormatter.ofPattern("d MMM yyyy"))}",
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
        IconButton(onHide) { Icon(if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, stringResource(if (hidden) R.string.show_amounts else R.string.hide_amounts)) }
        if (before != null || after != null) {
            IconButton({ before?.let(onPick) }, enabled = before != null) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.previous_month)) }
            IconButton({ after?.let(onPick) }, enabled = after != null) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.next_month)) }
        }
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
private fun SideTotal(label: Int, minor: Long, color: Color, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val a = LocalAccents.current
    val fill by androidx.compose.animation.animateColorAsState(if (on) a.tint else a.counter, androidx.compose.animation.core.tween(150), label = "side")
    Column(modifier.fillMaxHeight().background(fill).toggleable(on, role = Role.Button) { onClick() }.heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp, 8.dp).background(color, RoundedCornerShape(2.dp)))
            Text(stringResource(label), Modifier.padding(start = 7.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, lineHeight = 20.sp)
        }
        Figure(money(minor))
    }
}

@Composable
private fun Figure(text: String) = Text(text, Modifier.fillMaxWidth(), autoSize = TextAutoSize.StepBased(13.sp, 20.sp, .5.sp), maxLines = 1, fontWeight = FontWeight.SemiBold, lineHeight = 1.3.em, style = LocalTextStyle.current.merge(Tabular))

@Composable
private fun PlanFigures(p: PlanView, onPlan: () -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) { Text(stringResource(R.string.available_to_spend), color = soft, fontSize = 15.sp, lineHeight = 20.sp); Figure(money(p.plan.available)) }
        Column(Modifier.weight(1f).padding(start = 20.dp)) { Text(stringResource(R.string.per_day), color = soft, fontSize = 15.sp, lineHeight = 20.sp); Figure(money(p.plan.daily)) }
    }
    if (p.plan.shortfall > 0) Text(stringResource(R.string.shortfall, money(p.plan.shortfall)), color = MaterialTheme.colorScheme.error, fontSize = 15.sp, lineHeight = 20.sp)
    if (p.plan.limitedByBudget) Text(stringResource(R.string.per_day_budget), color = soft, fontSize = 15.sp, lineHeight = 20.sp)
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Text(pluralStringResource(R.plurals.days_left, p.plan.days, p.plan.days, LocalDate.ofEpochDay(p.lastDay).format(DateTimeFormatter.ofPattern("d MMM"))), Modifier.padding(end = 12.dp), color = soft, fontSize = 15.sp)
        LinkText(stringResource(R.string.see_calculation), onClick = onPlan)
    }
}

/** Something that needs the user, with the one thing to do about it. */
@Composable
private fun Waiting(text: String, onReview: () -> Unit) =
    Row(Modifier.padding(top = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LocalAccents.current.tint).padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
        Button(onReview, Modifier.heightIn(min = 44.dp), shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 18.dp)) { Text(stringResource(R.string.review), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
    }

/** "Today", "2 Dec", or "2 Dec 2025" once the year is needed to tell. */
@Composable
private fun shortDay(epochDay: Long): String {
    val day = LocalDate.ofEpochDay(epochDay); val today = LocalDate.now()
    return if (day == today || day == today.minusDays(1)) dayLabel(epochDay) else day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMM" else "d MMM yyyy"))
}

@Composable
private fun HomeRow(vm: LedgerViewModel, r: ActivityRow, /** What it adds to the side being shown: a share of a split bill, or the fee of a transfer. */ counts: Long?, open: Boolean, bottom: Dp, onToggle: () -> Unit, act: HomeActions) {
    val a = LocalAccents.current
    val type = typeLabel(r.type)
    val title = r.title.ifBlank { r.categoryName ?: type }
    val moneyIn = r.type == EntryType.INCOME || r.type == EntryType.REFUND
    val account = r.accountNames?.let { stringResource(if (r.type == EntryType.EXPENSE || r.type == EntryType.SHARED_EXPENSE) R.string.from_account_name else if (moneyIn) R.string.into_account else R.string.plain_name, it) }
    val plainType = r.type == EntryType.EXPENSE || r.type == EntryType.INCOME || type == title
    Column(Modifier.padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onToggle).semantics { if (open) collapse { onToggle(); true } else expand { onToggle(); true } }.heightIn(min = 60.dp).padding(vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, lineHeight = 22.sp)
                Text(listOfNotNull(shortDay(r.epochDay), type.takeIf { !plainType }, r.people, account).joinToString(", "), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, lineHeight = 20.sp)
            }
            val sign = if (counts == null) signOf(r) else if ((counts > 0) == (r.type == EntryType.INCOME)) "+" else "−"
            Text(sign + money(Math.abs(counts ?: r.amountMinor)).removePrefix("Rs. "), color = if (moneyIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = LocalTextStyle.current.merge(Tabular))
        }
        if (open) {
            // Only plain entries have just an amount to change, and one that was checked against a statement opens with its warning instead.
            val edit by produceState<EditableEntry?>(null, r.id) { value = vm.editable(r.id)?.takeIf { (r.type == EntryType.EXPENSE || r.type == EntryType.INCOME) && !vm.touchesReconciled(r.id) } }
            // Near the bottom these would open behind the bar or the message above it, so the list moves up to show them.
            val view = remember { BringIntoViewRequester() }
            val reach = with(LocalDensity.current) { (bottom + 136.dp).toPx() }
            LaunchedEffect(Unit) { view.bringIntoView(Rect(0f, 0f, 1f, reach)) }
            FlowRow(Modifier.bringIntoViewRequester(view).padding(bottom = 12.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                @Composable fun action(label: Int, onClick: () -> Unit) = Box(Modifier.clip(RoundedCornerShape(12.dp)).background(a.tint).clickableRow(onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp), Alignment.Center) { Text(stringResource(label), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                edit?.let { e -> action(R.string.edit_amount) { act.editAmount(e, title) } }
                action(R.string.reverse) { act.reverse(r) }
                action(R.string.details) { act.open(r) }
            }
        }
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
private fun Scale(scale: Tarazu, weights: Pair<com.example.hisaabkitaab.core.time.Period, List<EntryWeight>>?, draft: Draft?, hidden: Boolean, says: String, onSide: (Side) -> Unit) {
    val a = LocalAccents.current
    val resolver = LocalContext.current.contentResolver
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(weights, draft, hidden) {
        val (period, all) = weights ?: return@LaunchedEffect
        scale.load(period, all.flatMap { w -> listOfNotNull(w.income.takeIf { it != 0L }?.let { Weight(w.id, Side.INCOME, it) }, w.spending.takeIf { it != 0L }?.let { Weight(w.id, Side.SPENDING, it) }) }, draft, hidden)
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
                Side.entries.forEach { s -> val c = hang(scale.angle, s); withTransform({ translate(c.x, c.y); rotate(scale.swing(s), Offset.Zero) }) { pan(scale.layers(s), s, a, pans) } }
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

private fun DrawScope.pan(layers: List<Layer>, side: Side, a: AccentColors, bowl: Path) {
    listOf(-51f, 0f, 51f).forEach { drawLine(a.thread, Offset.Zero, Offset(it, 97f), 1.6f) }
    var y = 96f
    layers.forEachIndexed { n, l ->
        val gap = if (l.height > 5) 1.5f else .7f
        val top = y - l.height - l.lift
        if (!l.leaving) y -= l.height
        val h = l.height - gap
        if (l.height >= .3f && h > 0) {
            val at = Offset(-41f, top + gap); val size = Size(82f, h); val round = CornerRadius(minOf(5f, h / 2))
            val (one, two) = if (side == Side.INCOME) a.income to a.incomeAlt else a.spending to a.spendingAlt
            val alpha = l.alpha.coerceIn(0f, 1f)
            if (l.ghost) { drawRoundRect(a.air, at, size, round); drawRoundRect(one, at, size, round, Stroke(1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f)))) }
            else drawRoundRect(if (n % 2 == 0) one else two, at, size, round, alpha = alpha)
        }
    }
    drawPath(bowl, a.iron)
    drawRoundRect(a.iron, Offset(-56f, 96f), Size(112f, 5f), CornerRadius(2.5f))
    drawCircle(a.iron, 5f, Offset.Zero, style = Stroke(3f))
}
