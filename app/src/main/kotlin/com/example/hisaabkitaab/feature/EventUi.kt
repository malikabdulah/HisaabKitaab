package com.example.hisaabkitaab.feature

import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.Icons
import com.example.hisaabkitaab.core.ui.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.data.local.*
import java.time.LocalDate
import java.util.UUID

@Composable private fun Line(label: String, value: String, bold: Boolean = false) = Row(Modifier.fillMaxWidth()) {
    Text(label, Modifier.weight(1f), fontWeight = if (bold) FontWeight.Bold else null); Text(value, style = MaterialTheme.typography.bodyLarge.merge(Tabular), fontWeight = if (bold) FontWeight.Bold else null) }

@Composable fun eventDates(e: EventTotal): String? = when {
    e.startDay != null && e.endDay != null -> "${shortDate(e.startDay)} – ${shortDate(e.endDay)}"; e.startDay != null -> shortDate(e.startDay); else -> null }

@Composable
fun EventRow(e: EventTotal, onClick: () -> Unit) = StoneRow({ Stone(LocalIsland.current.lilac, Icons.Outlined.Celebration, 46.dp, LocalIsland.current.ink) }, e.name,
    listOfNotNull(if (e.archived) stringResource(R.string.archived) else null, eventDates(e), pluralStringResource(R.plurals.event_entries, e.entries, e.entries)).joinToString(", "), onClick) { Figure(e.personal) }

@Composable
fun EventEditor(vm: LedgerViewModel, e: EventTotal?, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(e?.name.orEmpty()) }
    var start by rememberSaveable { mutableStateOf(e?.startDay) }
    var end by rememberSaveable { mutableStateOf(e?.endDay) }
    val any = stringResource(R.string.not_set)
    val s = start; val f = end
    val others by vm.events.collectAsStateWithLifecycle()
    val taken = others.any { it.id != e?.id && it.name.equals(name.trim(), true) }
    val valid = name.isNotBlank() && !taken && (s == null || f == null || s <= f)
    AlertDialog(close, { TextButton({ vm.saveEvent(e?.id ?: UUID.randomUUID().toString(), name, start, end, e); close() }, enabled = valid) { Text(stringResource(R.string.save)) } }, dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(if (e == null) R.string.add_event else R.string.edit_event)) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, label = { Text(stringResource(R.string.account_name)) }, singleLine = true, isError = taken, supportingText = if (taken) ({ Text(stringResource(R.string.name_taken)) }) else null)
                DateButton(stringResource(R.string.from_date, s?.let { shortDate(it) } ?: any), s, max = DayLimits.planMax()) { start = it }
                DateButton(stringResource(R.string.to_date, f?.let { shortDate(it) } ?: any), f ?: s, max = DayLimits.planMax(), min = s) { end = it }
                if (s != null && f != null && s > f) Text(stringResource(R.string.err_dates), color = MaterialTheme.colorScheme.error)
            }
        })
}

@Composable
fun EventScreen(vm: LedgerViewModel, e: EventTotal, snack: SnackbarHostState, back: () -> Unit, onOpen: (ActivityRow) -> Unit) {
    val categories by remember(e.id) { vm.eventCategories(e.id) }.collectAsStateWithLifecycle(emptyList())
    val rows by remember(e.id) { vm.eventActivity(e.id) }.collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    if (choosing) return EventPicker(vm, e) { choosing = false }
    SubScreen(e.name, back, snack) { inner ->
        LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(horizontal = PageSide, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            eventDatesItem(e)
            item { PageIsland(LocalIsland.current.lilac) {
                Text(stringResource(R.string.event_personal), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium); BigFigure(money(e.personal)); Line(stringResource(R.string.event_paid), money(e.paid))
                if (e.shared != 0L) Line(stringResource(R.string.event_shared), money(e.shared))
                Text(stringResource(R.string.event_note), style = MaterialTheme.typography.bodyMedium)
            } }
            if (!e.archived) item { MainButton(stringResource(R.string.choose_transactions)) { choosing = true } }
            item { ActionGrid(listOf(Act(stringResource(R.string.edit)) { editing = true }, Act(stringResource(if (e.archived) R.string.unarchive else R.string.archive)) { vm.archiveEvent(e.id, !e.archived) }, Act(stringResource(R.string.delete)) { deleting = true })) }
            if (categories.isNotEmpty()) item { SectionTitle(stringResource(R.string.spending_by_category)) }
            items(categories, key = { "c" + it.categoryId }) { Line(it.name, money(it.totalMinor)) }
            if (rows.isNotEmpty()) item { SectionTitle(stringResource(R.string.activity)) }
            items(rows, key = { it.id }) { EntryRow(it, onOpen) }
            if (rows.isEmpty()) item { Empty(stringResource(R.string.event_empty)) }
        }
    }
    if (editing) EventEditor(vm, e) { editing = false }
    if (deleting) AlertDialog({ deleting = false }, { TextButton({ vm.deleteEvent(e.id); back() }) { Text(stringResource(R.string.delete)) } }, dismissButton = { TextButton({ deleting = false }) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.delete_regular, e.name)) }, text = { Text(stringResource(R.string.delete_event_help)) })
}

private fun androidx.compose.foundation.lazy.LazyListScope.eventDatesItem(e: EventTotal) { if (e.startDay != null) item { Text(eventDates(e).orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant) } }

/** Ticking moves an entry here from any other event, since each belongs to one at most. */
@Composable
private fun EventPicker(vm: LedgerViewModel, e: EventTotal, back: () -> Unit) {
    val rows by remember(e) { vm.eventCandidates(e) }.collectAsStateWithLifecycle(null)
    val links by vm.eventLinks.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    SubScreen(stringResource(R.string.choose_transactions), back) { inner ->
        LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
            if (rows?.isEmpty() == true) item { Empty(stringResource(R.string.no_match)) }
            items(rows.orEmpty(), key = { it.id }) { r ->
                val current = links[r.logicalEventId]
                val on = current == e.id
                Row(Modifier.fillMaxWidth().clickableRow { vm.setEvent(r.logicalEventId, if (on) null else e.id) }.heightIn(min = 62.dp).padding(horizontal = PageSide, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, null); Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title.ifBlank { r.categoryName.orEmpty() }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                        Text(listOfNotNull(shortDate(r.epochDay), r.categoryName, events.find { it.id == current && !on }?.name).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Figure(r.amountMinor)
                }
            }
        }
    }
}

@Composable
fun EventPick(events: List<EventTotal>, selected: String?, onPick: (String?) -> Unit) {
    val shown = events.filter { !it.archived || it.id == selected }
    if (shown.isEmpty()) return
    val none = stringResource(R.string.no_event)
    Picker(stringResource(R.string.event), listOf<EventTotal?>(null) + shown, shown.find { it.id == selected }, { it?.name ?: none }, false, LocalIsland.current.lilac to Icons.Outlined.Celebration) { onPick(it?.id) }
}

data class MonthReview(
    val period: Period, val totals: PeriodTotals, val previous: PeriodTotals, val hasPrevious: Boolean, val budgetsOver: List<BudgetProgress>, val uncheckedAccounts: List<AccountBalance>,
    val pendingDrafts: Int, val unpaidBills: Int, val entryCount: Int, val lastClose: PeriodCloseEntity?,
) {
    val ended get() = period.endExclusive <= LocalDate.now()
    /** History is append-only, so any change to the period changes its entry count. */
    val changedSinceClose get() = lastClose != null && lastClose.entryCount != entryCount
}

@Composable
private fun Compare(label: Int, now: Long, before: Long, show: Boolean) = Column {
    Line(stringResource(label), money(now), true)
    if (show) Text(when { now == before -> stringResource(R.string.same_as_before); now > before -> stringResource(R.string.more_than_before, money(now - before)); else -> stringResource(R.string.less_than_before, money(before - now)) },
        style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun MonthReviewScreen(vm: LedgerViewModel, r: MonthReview, back: () -> Unit, onReviewInbox: () -> Unit, onAccount: (String) -> Unit, onRegular: () -> Unit) {
    SubScreen(stringResource(R.string.monthly_review), back) { inner ->
        LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(horizontal = PageSide, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { val months by vm.months.collectAsStateWithLifecycle(); PeriodPicker(r.period, months.filter { it.start <= LocalDate.now() }) { vm.period.value = it } }
            item { PageIsland(LocalIsland.current.blue) {
                Compare(R.string.personal_spending, r.totals.spending, r.previous.spending, r.hasPrevious); Compare(R.string.income, r.totals.income, r.previous.income, r.hasPrevious)
                Spacer(Modifier.height(4.dp)); Line(stringResource(R.string.cash_in), money(r.totals.inflow)); Line(stringResource(R.string.cash_out), money(r.totals.outflow))
            } }
            items(r.budgetsOver, key = { "b" + it.scope }) { b -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), androidx.compose.ui.Alignment.CenterVertically) { val c = LocalIsland.current
                Stone(c.coral, Icons.Outlined.PriorityHigh, 46.dp, c.ink); Text(stringResource(R.string.review_over, b.name ?: stringResource(R.string.overall_spending), money(b.spentMinor - b.limitMinor)), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold) } }
            item { SectionTitle(stringResource(R.string.before_closing)) }
            if (r.pendingDrafts == 0 && r.uncheckedAccounts.isEmpty() && r.unpaidBills == 0) item { Text(stringResource(R.string.nothing_left), color = MaterialTheme.colorScheme.primary) }
            if (r.pendingDrafts > 0) item { StoneRow({ Stone(LocalIsland.current.coral, Icons.Outlined.Inbox, 46.dp, LocalIsland.current.ink) }, pluralStringResource(R.plurals.pending_review, r.pendingDrafts, r.pendingDrafts), null, onReviewInbox) }
            if (r.unpaidBills > 0) item { StoneRow({ Stone(LocalIsland.current.white, Icons.AutoMirrored.Outlined.ReceiptLong, 46.dp, LocalIsland.current.ink) }, pluralStringResource(R.plurals.bills_open, r.unpaidBills, r.unpaidBills), null, onRegular) }
            items(r.uncheckedAccounts, key = { "a" + it.id }) { a -> val c = LocalIsland.current; StoneRow({ Stone(accountColor(a.kind, c), accountIcon(a.kind), 46.dp, c.ink) }, stringResource(R.string.check_account, a.name), null, { onAccount(a.id) }) }
            item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                r.lastClose?.let { c ->
                    Text(stringResource(R.string.closed_on, shortDate(java.time.Instant.ofEpochMilli(c.closedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay())), style = MaterialTheme.typography.titleMedium)
                    if (r.changedSinceClose) Text(stringResource(R.string.changed_since, money(c.income), money(c.spending)), color = MaterialTheme.colorScheme.error)
                }
                if (!r.ended) Text(stringResource(R.string.not_ended, shortDate(r.period.endExclusive.toEpochDay() - 1)))
                else if (r.lastClose == null || r.changedSinceClose) MainButton(stringResource(if (r.lastClose == null) R.string.close_month else R.string.close_again)) { vm.closeMonth(r.period) }
                Text(stringResource(R.string.close_help), style = MaterialTheme.typography.bodySmall)
            } }
        }
    }
}
