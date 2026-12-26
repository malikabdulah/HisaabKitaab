package com.example.hisaabkitaab.feature

import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.Icons
import com.example.hisaabkitaab.core.ui.*
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.AddType
import com.example.hisaabkitaab.domain.recurring.Cadence
import com.example.hisaabkitaab.domain.recurring.Suggestion
import java.time.LocalDate
import java.util.UUID

private const val AHEAD = 45L

@Composable private fun cadenceText(c: Cadence, every: Int) = pluralStringResource(when (c) { Cadence.WEEKLY -> R.plurals.every_week; Cadence.MONTHLY -> R.plurals.every_month; Cadence.YEARLY -> R.plurals.every_year }, every, every)

@Composable
fun DueRow(d: DueItem, onClick: () -> Unit) {
    val days = (d.dueDay - LocalDate.now().toEpochDay()).toInt(); val c = LocalIsland.current
    val on = java.time.LocalDate.ofEpochDay(d.dueDay).format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMM"))
    // Late bills are coral and say so in words.
    StoneRow({ Stone(if (days < 0) c.coral else if (d.item.income) c.land else c.white, Icons.Outlined.EventRepeat, 46.dp, c.ink) }, d.item.title,
        when { days < 0 -> stringResource(R.string.overdue_since, on); days == 0 -> stringResource(R.string.due_today); else -> stringResource(R.string.due_on, on) }, onClick) { Figure(d.item.amountMinor, if (d.item.income) "+" else "") }
}

@Composable
fun RecurringScreen(vm: LedgerViewModel, accounts: List<AccountBalance>, categories: List<CategoryEntity>, funds: List<FundBalance>, snack: SnackbarHostState, back: () -> Unit, onPay: (DueItem) -> Unit) {
    val all by vm.recurring.collectAsStateWithLifecycle()
    val due by vm.due.collectAsStateWithLifecycle()
    val suggestions by vm.suggestions.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Pair<RecurringEntity?, Suggestion?>?>(null) }
    var acting by remember { mutableStateOf<DueItem?>(null) }
    val shown = due.filter { it.dueDay <= LocalDate.now().toEpochDay() + AHEAD }
    val items = all.filter { it.status != RecurringStatus.IGNORED }
    SubScreen(stringResource(R.string.regular), back, snack) { inner ->
        LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(horizontal = PageSide, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { PageIsland(LocalIsland.current.yellow) {
                BigFigure(pluralStringResource(R.plurals.regular_count, items.size, items.size))
                Text(stringResource(R.string.regular_help), style = MaterialTheme.typography.bodyMedium)
            } }
            item { MainButton(stringResource(R.string.add_regular)) { editing = null to null } }
            if (shown.isNotEmpty()) item { SectionTitle(stringResource(R.string.coming_up)) }
            items(shown, key = { "${it.item.id}${it.dueDay}" }) { d -> DueRow(d) { acting = d } }
            if (suggestions.isNotEmpty()) item { SectionTitle(stringResource(R.string.looks_regular)) }
            items(suggestions, key = { "s" + it.latest.title + it.latest.income }) { s ->
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest), shape = MaterialTheme.shapes.large) { Column(Modifier.padding(18.dp), Arrangement.spacedBy(8.dp)) {
                    Text(s.latest.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.pattern_why, s.times, cadenceText(s.cadence, 1), money(s.latest.amountMinor)))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilledTonalButton({ editing = null to s }) { Text(stringResource(R.string.add)) }; TextButton({ vm.dismissSuggestion(s) }) { Text(stringResource(R.string.not_regular)) } }
                } }
            }
            if (items.isNotEmpty()) item { SectionTitle(stringResource(R.string.all_regular)) }
            items(items, key = { it.id }) { r ->
                val c = LocalIsland.current
                StoneRow({ Stone(if (r.income) c.land else c.yellow, if (r.income) Icons.Outlined.Payments else Icons.AutoMirrored.Outlined.ReceiptLong, 46.dp, c.ink) }, r.title, if (r.status == RecurringStatus.PAUSED) stringResource(R.string.paused) else cadenceText(r.cadence, r.every), { editing = r to null }) { Figure(r.amountMinor, if (r.income) "+" else "") }
            }
        }
    }
    editing?.let { (r, s) -> RegularEditor(vm, r, s, due.filter { it.item.id == r?.id }.minOfOrNull { it.dueDay }, accounts, categories, funds) { editing = null } }
    acting?.let { d -> DueDialog(vm, d, { acting = null }) { acting = null; onPay(d) } }
}

@Composable
fun DueDialog(vm: LedgerViewModel, d: DueItem, close: () -> Unit, onPay: () -> Unit) {
    val matches by produceState(emptyList<ActivityRow>(), d) { value = vm.dueMatches(d) }
    val overdueEarlier = remember(d) { vm.due.value.any { it.item.id == d.item.id && it.dueDay < d.dueDay } }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(close, { TextButton(close) { Text(stringResource(R.string.close)) } }, title = { Text(d.item.title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.due_on, shortDate(d.dueDay))); Text(stringResource(R.string.about, money(d.item.amountMinor)))
            MainButton(stringResource(if (d.item.income) R.string.record_received else R.string.record_paid), onClick = onPay)
            if (matches.isNotEmpty()) {
                Text(stringResource(R.string.already_recorded), style = MaterialTheme.typography.titleSmall)
                matches.forEach { m -> SoftChip("${m.title.ifBlank { m.categoryName.orEmpty() }}, ${money(m.amountMinor)}, ${shortDate(m.epochDay)}") { vm.matchDue(d, m.id) { if (it) close() else failed = true } } }
            }
            Act(stringResource(R.string.skip_once)) { vm.skipDue(d, false); close() }.let { ActionGrid(listOf(it)) }
            if (overdueEarlier) ActionGrid(listOf(Act(stringResource(R.string.skip_earlier)) { vm.skipDue(d, true); close() }))
            if (failed) Text(stringResource(R.string.err_save), color = MaterialTheme.colorScheme.error)
        }
    })
}

@Composable
private fun RegularEditor(vm: LedgerViewModel, r: RecurringEntity?, s: Suggestion?, nextDue: Long?, accounts: List<AccountBalance>, categories: List<CategoryEntity>, funds: List<FundBalance>, close: () -> Unit) {
    val p = s?.latest
    val today = LocalDate.now().toEpochDay()
    var income by rememberSaveable { mutableStateOf(r?.income ?: p?.income ?: false) }
    var title by rememberSaveable { mutableStateOf(r?.title ?: p?.title.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf((r?.amountMinor ?: p?.amountMinor)?.let(Money::toInput).orEmpty()) }
    var category by rememberSaveable { mutableStateOf(r?.categoryId ?: p?.categoryId) }
    var account by rememberSaveable { mutableStateOf(r?.accountId ?: p?.accountId) }
    var fund by rememberSaveable { mutableStateOf(r?.fundId) }
    var cadence by rememberSaveable { mutableStateOf(r?.cadence ?: s?.cadence ?: Cadence.MONTHLY) }
    var every by rememberSaveable { mutableIntStateOf(r?.every ?: 1) }
    val initialNext = nextDue ?: s?.next?.toEpochDay() ?: r?.anchorDay ?: today
    var next by rememberSaveable { mutableLongStateOf(initialNext) }
    var remind by rememberSaveable { mutableStateOf(r?.remindDaysBefore) }
    var tried by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { close() }
    val minor = (Money.parse(amount) as? Money.ParseResult.Ok)?.minor
    val direction = if (income) CategoryDirection.INCOME else CategoryDirection.EXPENSE
    val options = categories.filter { it.direction == direction }
    val none = stringResource(R.string.decide_later); val noFund = stringResource(R.string.no_fund); val noReminder = stringResource(R.string.no_reminder); val onDay = stringResource(R.string.on_the_day)
    fun save(status: RecurringStatus) {
        // Changing the schedule or resuming restarts it from the chosen date; the amount alone does not.
        val restart = r == null || next != initialNext || cadence != r.cadence || every != r.every || r.status != RecurringStatus.ACTIVE && status == RecurringStatus.ACTIVE
        vm.saveRegular(RecurringEntity(r?.id ?: UUID.randomUUID().toString(), title.trim(), income, minor!!, category!!, account, fund.takeIf { !income }, cadence, every,
            if (restart) next else r.anchorDay, if (restart) next else r.activeFrom, remind, status, r?.createdAt ?: System.currentTimeMillis()))
        if (remind != null && status == RecurringStatus.ACTIVE && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else close()
    }
    val valid = title.isNotBlank() && minor != null && options.any { it.id == category }
    AlertDialog(close, { TextButton({ tried = true; if (valid) save(RecurringStatus.ACTIVE) }) { Text(stringResource(if (r?.status == RecurringStatus.PAUSED) R.string.resume else R.string.save)) } }, dismissButton = {
        if (r != null) TextButton({ deleting = true }) { Text(stringResource(R.string.delete)) }
        if (r?.status == RecurringStatus.ACTIVE) TextButton({ tried = true; if (valid) save(RecurringStatus.PAUSED) }) { Text(stringResource(R.string.pause)) }
    }, title = { Text(stringResource(if (r == null) R.string.add_regular else R.string.edit_regular)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(!income, { income = false; category = null }, { Text(stringResource(R.string.bill)) }); FilterChip(income, { income = true; category = null }, { Text(stringResource(R.string.income)) }) }
            OutlinedTextField(title, { title = it.take(60) }, label = { Text(stringResource(R.string.account_name)) }, singleLine = true, isError = tried && title.isBlank(), supportingText = if (tried && title.isBlank()) ({ Text(stringResource(R.string.err_name)) }) else null)
            OutlinedTextField(amount, { amount = it.take(24) }, label = { Text(stringResource(R.string.usual_amount)) }, prefix = { Text("Rs. ") }, singleLine = true, isError = tried && minor == null, supportingText = if (tried) amountProblem(amount)?.let { { Text(it) } } else null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Picker(stringResource(R.string.category), options, options.find { it.id == category }, { it.name }, tried && options.none { it.id == category }) { category = it.id }
            DateButton(stringResource(R.string.next_due, shortDate(next)), next, max = DayLimits.planMax(), min = today - 31) { next = it }
            Picker(stringResource(R.string.repeats), Cadence.entries, cadence, { stringResource(when (it) { Cadence.WEEKLY -> R.string.weeks; Cadence.MONTHLY -> R.string.months; Cadence.YEARLY -> R.string.years }) }, false) { cadence = it }
            Picker(stringResource(R.string.how_often), (1..12).toList(), every, { cadenceText(cadence, it) }, false) { every = it }
            Picker(stringResource(R.string.account), listOf<AccountBalance?>(null) + accounts.filter { !income || it.kind.isLiquid }, accounts.find { it.id == account }, { it?.name ?: none }, false) { account = it?.id }
            val own = funds.filter { it.kind == FundKind.PERSONAL && !it.archived }
            if (!income && own.isNotEmpty()) Picker(stringResource(R.string.pay_from_fund), listOf<FundBalance?>(null) + own, own.find { it.id == fund }, { it?.name ?: noFund }, false) { fund = it?.id }
            Picker(stringResource(R.string.reminder), listOf<Int?>(null, 0, 1, 3, 7), remind, { if (it == null) noReminder else if (it == 0) onDay else pluralStringResource(R.plurals.days_before, it, it) }, false) { remind = it }
            Text(stringResource(R.string.reminder_note), style = MaterialTheme.typography.bodySmall)
        }
    })
    if (deleting && r != null) AlertDialog({ deleting = false }, { TextButton({ vm.deleteRegular(r.id); close() }) { Text(stringResource(R.string.delete)) } }, dismissButton = { TextButton({ deleting = false }) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.delete_regular, r.title)) }, text = { Text(stringResource(R.string.delete_regular_help)) })
}

fun DueItem.toPreset() = AddPreset(if (item.income) AddType.INCOME else AddType.EXPENSE, item.fundId, this)
