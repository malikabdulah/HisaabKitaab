package com.example.hisaabkitaab.feature

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.core.ui.*
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.AddType
import com.example.hisaabkitaab.domain.ledger.AccountKind
import com.example.hisaabkitaab.domain.ledger.EntryType
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Where Home can take the user. */
class HomeActions(
    val settings: () -> Unit, val hide: () -> Unit, val add: (AddType) -> Unit, val more: (MoreKind) -> Unit, val account: (String) -> Unit, val addAccount: () -> Unit,
    val plan: () -> Unit, val inbox: () -> Unit, val month: () -> Unit, val bills: () -> Unit, val people: () -> Unit, val seeAll: (Period) -> Unit, val open: (ActivityRow) -> Unit,
)

private val Side = 26.dp

/** A figure without "Rs.", which every figure here shares. Screen readers still hear it. */
@Composable
private fun Figure(minor: Long, sign: String = "", modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    val said = sign + money(minor); val hidden = LocalHideAmounts.current
    Text(sign + if (hidden) "••••" else com.example.hisaabkitaab.core.money.formatPkr(minor).replace("Rs. ", ""), modifier.semantics { contentDescription = said },
        color = color, style = MaterialTheme.typography.bodyLarge.merge(Tabular), fontWeight = FontWeight.Bold, textAlign = TextAlign.End, maxLines = 1)
}

@Composable
fun HomeScreen(vm: LedgerViewModel, o: Overview?, toReview: Period?, budgets: List<BudgetProgress>, pending: Int, plan: PlanView?, due: List<DueItem>, people: List<PersonBalance>, act: HomeActions) {
    if (o == null) return Loading()
    val today = LocalDate.now()
    val all by vm.months.collectAsStateWithLifecycle()
    val current = remember(all) { all.firstOrNull { LocalDate.now() in it } }
    val months = all.filter { current == null || it.start >= current.start.minusMonths(12) } // Home looks back one year; Insights has the rest.
    LaunchedEffect(o.period, months) { if (current != null && o.period.start < months.first().start) vm.period.value = current }
    val now = today in o.period
    // These are about today, so they would be misleading beside another month.
    val soon = if (now) due.filter { it.dueDay <= today.toEpochDay() + 14 } else emptyList()
    val owedToMe = people.sumOf { it.owesMe }; val iOwe = people.sumOf { it.iOwe }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = Side - 8.dp, end = Side - 12.dp), verticalAlignment = Alignment.CenterVertically) {
            MonthMenu(o.period, months) { vm.period.value = it }
            Spacer(Modifier.weight(1f))
            IconButton(act.settings) { Icon(Icons.Outlined.Tune, stringResource(R.string.settings)) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item("island") { BalanceIsland(o, now, plan, act) }
            item("stones") { Stones(pending, toReview.takeIf { now }, soon.count { it.dueDay <= today.toEpochDay() }, act) }
            item("recent") { Heading(if (now) stringResource(R.string.recent) else stringResource(R.string.activity_in, o.period.start.format(DateTimeFormatter.ofPattern("MMMM"))), if (o.recent.isEmpty()) null else ({ act.seeAll(o.period) })) }
            if (o.accounts.none { !it.archived }) item("none") { Empty(stringResource(R.string.no_accounts), stringResource(R.string.add_account), act.addAccount) }
            else if (o.recent.isEmpty()) item("none") { Empty(stringResource(R.string.no_activity), stringResource(R.string.add_transaction)) { act.add(AddType.EXPENSE) } }
            items(o.recent, key = { it.id }) { HomeEntry(it, act.open) }
            if (soon.isNotEmpty()) {
                item("soon") { Heading(stringResource(R.string.coming_up)) }
                items(soon.take(3), key = { "u${it.item.id}${it.dueDay}" }) { Box(Modifier.padding(horizontal = Side)) { DueRow(it, act.bills) } }
                if (soon.size > 3) item("more") { TextButton(act.bills, Modifier.padding(horizontal = Side - 12.dp)) { Text(pluralStringResource(R.plurals.more_due, soon.size - 3, soon.size - 3)) } }
            }
            if (now && (owedToMe > 0 || iOwe > 0)) {
                item("people") { Heading(stringResource(R.string.people)) }
                if (owedToMe > 0) item("owed") { PlainRow(stringResource(R.string.owed_to_you), people.filter { it.owesMe > 0 }.joinToString { it.name }, owedToMe, act.people) }
                if (iOwe > 0) item("owe") { PlainRow(stringResource(R.string.you_owe_total), people.filter { it.iOwe > 0 }.joinToString { it.name }, iOwe, act.people) }
            }
            if (budgets.isNotEmpty()) {
                item("budgets") { Heading(stringResource(R.string.budgets)) }
                items(budgets.take(3), key = { "b" + it.scope }) { Box(Modifier.padding(horizontal = Side)) { BudgetRow(it) {} } }
            }
            item("totals") {
                Heading(stringResource(if (now) R.string.this_month_totals else R.string.month_totals, o.period.start.format(DateTimeFormatter.ofPattern("MMMM"))))
                Column(Modifier.padding(horizontal = Side), Arrangement.spacedBy(6.dp)) {
                    LabelledAmount(stringResource(R.string.income), money(o.totals.income)); LabelledAmount(stringResource(R.string.personal_spending), money(o.totals.spending))
                    Text(stringResource(R.string.balance_note), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun MonthMenu(p: Period, months: List<Period>, onPick: (Period) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val many = months.size > 1; val said = stringResource(R.string.choose_month)
    Box {
        Row(Modifier.clip(CircleShape).then(if (many) Modifier.clickable(onClickLabel = said, role = Role.Button) { open = true } else Modifier).heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(monthTitle(p), style = MaterialTheme.typography.titleLarge); if (many) Icon(Icons.Outlined.ExpandMore, null)
        }
        DropdownMenu(open, { open = false }) { months.asReversed().forEach { m -> DropdownMenuItem({ Text(monthTitle(m), fontWeight = if (m == p) FontWeight.Bold else null) }, { open = false; onPick(m) }) } }
    }
}

@Composable
private fun monthTitle(p: Period): String {
    val year = if (p.start.year == LocalDate.now().year) "" else " yyyy"
    return if (p.start.dayOfMonth == 1) p.start.format(DateTimeFormatter.ofPattern("MMMM$year"))
    else "${p.start.format(DateTimeFormatter.ofPattern("d MMM"))} – ${p.endExclusive.minusDays(1).format(DateTimeFormatter.ofPattern("d MMM$year"))}"
}

@Composable
private fun BalanceIsland(o: Overview, now: Boolean, plan: PlanView?, act: HomeActions) {
    val c = LocalIsland.current; val accounts = o.accounts.filter { !it.archived }
    var open by rememberSaveable { mutableStateOf(false) }
    val days = (o.period.endExclusive.toEpochDay() - o.period.start.toEpochDay()).toInt(); val day = (LocalDate.now().toEpochDay() - o.period.start.toEpochDay()).toInt() + 1
    val part = if (now) (day - .5f) / days else if (day > days) 1f else 0f
    var shown by rememberSaveable { mutableFloatStateOf(0f) }; LaunchedEffect(part) { shown = part }
    val progress by animateFloatAsState(shown, tween(700), label = "month")
    CompositionLocalProvider(LocalContentColor provides c.onLand) {
        Column(Modifier.fillMaxWidth().background(c.land, IslandShape).padding(start = Side, end = Side, top = 20.dp, bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (now) R.string.balance else R.string.balance_now), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                val hidden = LocalHideAmounts.current
                IconButton(act.hide, Modifier.offset(x = 11.dp)) { Icon(if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, stringResource(if (hidden) R.string.show_amounts else R.string.hide_amounts)) }
            }
            BasicText(money(o.liquid), Modifier.fillMaxWidth().offset(y = (-6).dp), style = MaterialTheme.typography.displayMedium.merge(Tabular).copy(color = c.onLand, fontWeight = FontWeight.Bold, letterSpacing = (-.04).em, lineHeight = 1.05.em),
                maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(22.sp, 54.sp, 1.sp))
            MonthPath(progress, c, Modifier.padding(top = 2.dp))
            if (now) FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.day_of, day, days), Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                if (plan != null) Box(Modifier.clip(MaterialTheme.shapes.small).clickableRow(act.plan).heightIn(min = 48.dp), Alignment.CenterEnd) {
                    val short = plan.plan.shortfall > 0
                    Text(if (short) stringResource(R.string.short_by, money(plan.plan.shortfall)) else stringResource(R.string.a_day_left, money(plan.plan.daily.let { if (it >= 10_000) it - it % 100 else it })) /* Whole rupees, never rounded up; the full sum is one tap away. */, style = MaterialTheme.typography.bodyMedium, fontWeight = if (short) FontWeight.Bold else FontWeight.Medium)
                }
            } else FlowRow(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.SpaceBetween) {
                Text(stringResource(R.string.earned_x, money(o.totals.income)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium); Text(stringResource(R.string.spent_x, money(o.totals.spending)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
            val big = LocalDensity.current.fontScale > 1.3f
            val expense = @Composable { m: Modifier -> Pill(stringResource(R.string.expense), Icons.Outlined.Add, c.yellow, m) { act.add(AddType.EXPENSE) } }
            val income = @Composable { m: Modifier -> Pill(stringResource(R.string.income), Icons.Outlined.South, c.white, m) { act.add(AddType.INCOME) } }
            if (big) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { expense(Modifier.fillMaxWidth()); income(Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { expense(Modifier.weight(1f)); income(Modifier.weight(1f)) }
            if (accounts.isNotEmpty()) {
                val turn by animateFloatAsState(if (open) 180f else 0f, label = "arrow")
                val state = stringResource(if (open) R.string.shown else R.string.not_shown)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(MaterialTheme.shapes.medium).clickableRow { open = !open }.heightIn(min = 48.dp).semantics { stateDescription = state }, verticalAlignment = Alignment.CenterVertically) {
                    if (!open) { Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) { accounts.take(4).forEach { Stone(accountColor(it.kind, c), accountIcon(it.kind), 34.dp, c.ink) } }; Spacer(Modifier.width(12.dp)) }
                    Text(pluralStringResource(R.plurals.accounts, accounts.size, accounts.size), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                    Icon(Icons.Outlined.ExpandMore, null, Modifier.rotate(turn))
                }
                AnimatedVisibility(open, enter = expandVertically(tween(260)) + fadeIn(tween(260)), exit = shrinkVertically(tween(220)) + fadeOut(tween(160))) {
                    Column {
                        accounts.forEach { a ->
                            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickableRow { act.account(a.id) }.heightIn(min = 52.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                Stone(accountColor(a.kind, c), accountIcon(a.kind), 38.dp, c.ink)
                                Column(Modifier.weight(1f)) {
                                    Text(a.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                                    if (a.kind == AccountKind.CREDIT_CARD) Text(stringResource(if (a.balanceMinor > 0) R.string.prepaid else R.string.you_owe_total), style = MaterialTheme.typography.bodyMedium)
                                }
                                Figure(if (a.kind == AccountKind.CREDIT_CARD) Math.abs(a.balanceMinor) else a.balanceMinor)
                            }
                        }
                        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickableRow(act.addAccount).heightIn(min = 52.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            Stone(c.pathAhead, Icons.Outlined.Add, 38.dp, c.ink); Text(stringResource(R.string.add_account), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun accountIcon(k: AccountKind) = when (k) { AccountKind.CASH -> Icons.Outlined.Payments; AccountKind.BANK -> Icons.Outlined.AccountBalance; AccountKind.DIGITAL_WALLET -> Icons.Outlined.PhoneAndroid; else -> Icons.Outlined.CreditCard }
private fun accountColor(k: AccountKind, c: IslandColors) = when (k) { AccountKind.CASH -> c.yellow; AccountKind.BANK -> c.white; AccountKind.DIGITAL_WALLET -> c.lilac; else -> c.peach }

@Composable
private fun Pill(text: String, icon: ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalIsland.current
    Row(modifier.clip(CircleShape).background(color).clickableRow(onClick).heightIn(min = 52.dp).padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), color = c.ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        Box(Modifier.size(40.dp).background(c.ink, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(21.dp), Color.White) }
    }
}

@Composable
private fun Stones(pending: Int, toReview: Period?, billsDue: Int, act: HomeActions) {
    val c = LocalIsland.current
    val ready = toReview?.let { stringResource(R.string.review_last_month, it.start.format(DateTimeFormatter.ofPattern("MMMM"))) }
    FlowRow(Modifier.fillMaxWidth().padding(start = Side - 6.dp, end = Side - 6.dp, top = 20.dp), Arrangement.SpaceBetween, Arrangement.spacedBy(8.dp)) {
        StoneButton(R.string.review, c.coral, Icons.Outlined.Inbox, if (pending > 0) "$pending" else null, stringResource(R.string.review_inbox), if (pending > 0) pluralStringResource(R.plurals.pending_review, pending, pending) else null, act.inbox)
        StoneButton(R.string.month_short, c.blue, Icons.Outlined.EventAvailable, if (ready != null) "!" else null, stringResource(R.string.monthly_review), ready, act.month)
        StoneButton(R.string.split_short, c.yellow, Icons.AutoMirrored.Outlined.CallSplit, null, stringResource(R.string.split_bill), null) { act.more(MoreKind.SPLIT) }
        StoneButton(R.string.lend_short, c.lilac, Icons.Outlined.PersonAddAlt, null, stringResource(R.string.lend_short), null) { act.more(MoreKind.LEND) }
        StoneButton(R.string.bills_short, c.white, Icons.AutoMirrored.Outlined.ReceiptLong, if (billsDue > 0) "$billsDue" else null, stringResource(R.string.regular), if (billsDue > 0) pluralStringResource(R.plurals.bills_open, billsDue, billsDue) else null, act.bills)
    }
}

/** [said] is the full name for screen readers, and [state] what the badge means. */
@Composable
private fun StoneButton(label: Int, color: Color, icon: ImageVector, badge: String?, said: String, state: String?, onClick: () -> Unit) {
    val c = LocalIsland.current
    Column(Modifier.widthIn(min = 68.dp).clip(MaterialTheme.shapes.medium).clickableRow(onClick).padding(vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = said; if (state != null) stateDescription = state }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Stone(color, icon, 60.dp, c.ink)
            if (badge != null) Box(Modifier.align(Alignment.TopEnd).offset(6.dp, (-5).dp).background(MaterialTheme.colorScheme.background, CircleShape).padding(2.5.dp).background(c.badge, CircleShape).defaultMinSize(24.dp, 24.dp).clearAndSetSemantics { }, Alignment.Center) {
                Text(badge, Modifier.padding(horizontal = 6.dp), color = c.onBadge, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
        Text(stringResource(label), Modifier.padding(top = 4.dp).clearAndSetSemantics { }, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Heading(text: String, onAll: (() -> Unit)? = null) = Row(Modifier.fillMaxWidth().padding(start = Side, end = Side, top = 16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    if (onAll != null) TextButton(onAll, Modifier.offset(x = 12.dp)) { Text(stringResource(R.string.see_all), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) }
}

@Composable
private fun PlainRow(title: String, detail: String, minor: Long, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickableRow(onClick).padding(horizontal = Side, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold); Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
    Figure(minor)
}

@Composable
private fun HomeEntry(r: ActivityRow, onOpen: (ActivityRow) -> Unit) {
    val c = LocalIsland.current; val type = typeLabel(r.type); val title = r.title.ifBlank { r.categoryName ?: type }
    val moneyIn = r.type == EntryType.INCOME || r.type == EntryType.REFUND
    val (color, icon) = when (r.type) {
        EntryType.EXPENSE -> c.yellow to Icons.AutoMirrored.Outlined.ReceiptLong
        EntryType.INCOME -> c.land to Icons.Outlined.Payments
        EntryType.REFUND -> c.land to Icons.Outlined.Replay
        EntryType.TRANSFER -> c.lilac to Icons.Outlined.SwapHoriz
        EntryType.CARD_PAYMENT -> c.peach to Icons.Outlined.CreditCard
        EntryType.OPENING, EntryType.ADJUSTMENT -> c.white to Icons.Outlined.Tune
        else -> c.blue to Icons.Outlined.Group
    }
    val now = LocalDate.now().toEpochDay()
    val day = when (r.epochDay) { now -> stringResource(R.string.today); now - 1 -> stringResource(R.string.yesterday); now + 1 -> stringResource(R.string.tomorrow); else -> LocalDate.ofEpochDay(r.epochDay).format(DateTimeFormatter.ofPattern("d MMM")) }
    val sign = signOf(r)
    val route = r.accountNames?.split(" → ")?.takeIf { it.size == 2 }
    val via = when {
        route != null -> stringResource(R.string.a_to_b, route[0], route[1])
        r.type == EntryType.PAID_FOR_USER && r.people != null -> stringResource(R.string.paid_by_x, r.people)
        else -> listOfNotNull(type.takeIf { it != title && r.type != EntryType.EXPENSE }, r.people, r.accountNames).joinToString(", ").ifEmpty { null }
    }
    Row(Modifier.fillMaxWidth().clickableRow { onOpen(r) }.heightIn(min = 62.dp).padding(horizontal = Side, vertical = 7.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Stone(color, icon, 46.dp, if (color == c.land) c.onLand else c.ink)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(day, via).joinToString(", "), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Figure(r.amountMinor, if (moneyIn) "+" else if (sign == "+") "+" else "", color = if (moneyIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    }
}
