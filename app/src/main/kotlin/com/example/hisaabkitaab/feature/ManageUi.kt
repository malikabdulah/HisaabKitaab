package com.example.hisaabkitaab.feature

import androidx.compose.material.icons.outlined.Event
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import com.example.hisaabkitaab.core.ui.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.domain.ledger.AccountKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

fun shortDate(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

/** A dated button. Only days between [min] and [max] can be chosen; a day already set stays available. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateButton(text: String, epochDay: Long?, max: Long = DayLimits.entryMax(), min: Long? = null, onPick: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).clickableRow { open = true }.heightIn(min = 56.dp).padding(end = 16.dp), Arrangement.spacedBy(10.dp), androidx.compose.ui.Alignment.CenterVertically) {
        FieldStone(LocalIsland.current.blue, Icons.Outlined.Event); Text(text, Modifier.weight(1f).padding(start = 2.dp), style = MaterialTheme.typography.bodyLarge)
    }
    if (open) DateDialog(epochDay, max, min, { open = false }, onPick)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateDialog(epochDay: Long?, max: Long = DayLimits.entryMax(), min: Long? = null, onClose: () -> Unit, onPick: (Long) -> Unit) {
    val last = maxOf(max, epochDay ?: max); val first = minOf(min ?: DayLimits.entryMin(), epochDay ?: last, last)
    val years = LocalDate.ofEpochDay(first).year..LocalDate.ofEpochDay(last).year
    val state = rememberDatePickerState((epochDay ?: LocalDate.now().toEpochDay()).coerceIn(first, last) * 86_400_000L, yearRange = years, selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = Math.floorDiv(utcTimeMillis, 86_400_000L) in first..last
        override fun isSelectableYear(year: Int) = year in years
    })
    DatePickerDialog(onClose, {
        TextButton({ state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()) }; onClose() }, enabled = state.selectedDateMillis != null) { Text(stringResource(R.string.ok)) }
    }) { DatePicker(state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubScreen(title: String, back: () -> Unit, snack: SnackbarHostState? = null, content: @Composable (PaddingValues) -> Unit) {
    BackHandler(onBack = back)
    // Keeps the box being typed in above the keyboard.
    Scaffold(Modifier.imePadding(), topBar = { TopAppBar({ Text(title, Modifier.semantics { heading() }) }, navigationIcon = {
        IconButton(back, Modifier.padding(start = 8.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } }) }, snackbarHost = { snack?.let { SnackbarHost(it) } }, content = content)
}

@Composable
internal fun NameDialog(title: Int, initial: String, close: () -> Unit, taken: (String) -> Boolean = { false }, save: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(close, { TextButton({ save(name); close() }, enabled = name.isNotBlank() && !taken(name)) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(title)) },
        text = { OutlinedTextField(name, { name = it.take(60) }, label = { Text(stringResource(R.string.account_name)) }, singleLine = true, isError = taken(name),
            supportingText = if (taken(name)) ({ Text(stringResource(R.string.name_taken)) }) else null) })
}

@Composable
fun reconciliationText(r: ReconciliationState?): String = when {
    r == null -> stringResource(R.string.never_checked)
    r.stale -> stringResource(R.string.check_stale, shortDate(r.epochDay))
    else -> stringResource(R.string.checked_on, shortDate(r.epochDay))
}

@Composable
fun AccountScreen(vm: LedgerViewModel, a: AccountBalance, pendingDrafts: Int, snack: SnackbarHostState, back: () -> Unit, onOpen: (ActivityRow) -> Unit) {
    val rows by remember(a.id) { vm.accountActivity(a.id) }.collectAsStateWithLifecycle(null)
    val checks by vm.reconciliations.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf(false) }
    var archiving by remember { mutableStateOf(false) }
    var checking by rememberSaveable { mutableStateOf(false) }
    val card = a.kind == AccountKind.CREDIT_CARD
    SubScreen(a.name, back, snack) { inner ->
        LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(horizontal = PageSide, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { PageIsland(accountColor(a.kind, LocalIsland.current)) {
                Text(stringResource(if (card) (if (a.balanceMinor > 0) R.string.prepaid else R.string.owed) else R.string.recorded_balance), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                BigFigure(money(if (card) Math.abs(a.balanceMinor) else a.balanceMinor))
                Text(reconciliationText(checks[a.id]), style = MaterialTheme.typography.bodyMedium)
                if (a.archived) Text(stringResource(R.string.archived_account), fontWeight = FontWeight.Bold)
            } }
            item {
                if (!a.archived) MainButton(stringResource(R.string.check_balance)) { checking = true }
                ActionGrid(listOf(Act(stringResource(R.string.rename)) { renaming = true }, Act(stringResource(if (a.archived) R.string.unarchive else R.string.archive)) { if (a.archived) vm.setArchived(a.id, false) else archiving = true }), Modifier.padding(top = 10.dp))
                SectionTitle(stringResource(R.string.activity))
            }
            if (rows?.isEmpty() == true) item { Empty(stringResource(R.string.no_activity)) }
            items(rows.orEmpty(), key = { it.id }) { EntryRow(it, onOpen, withinAccount = a.name) }
        }
    }
    val overview by vm.overview.collectAsStateWithLifecycle()
    if (renaming) NameDialog(R.string.rename, a.name, { renaming = false }, { n -> overview?.accounts.orEmpty().any { it.id != a.id && it.name.equals(n.trim(), true) } }) { vm.renameAccount(a.id, it) }
    if (archiving) AlertDialog({ archiving = false }, { TextButton({ vm.setArchived(a.id, true); archiving = false }) { Text(stringResource(R.string.archive)) } },
        dismissButton = { TextButton({ archiving = false }) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.archive)) },
        text = { Text(if (a.balanceMinor == 0L) stringResource(R.string.archive_help) else stringResource(R.string.archive_nonzero, money(Math.abs(a.balanceMinor)))) })
    if (checking) CheckBalanceDialog(vm, a, pendingDrafts) { checking = false }
}

@Composable
private fun CheckBalanceDialog(vm: LedgerViewModel, a: AccountBalance, pendingDrafts: Int, close: () -> Unit) {
    val today = LocalDate.now().toEpochDay()
    var day by rememberSaveable { mutableLongStateOf(today) }
    var actual by rememberSaveable { mutableStateOf("") }
    var adjust by rememberSaveable { mutableStateOf(false) }
    var reason by rememberSaveable { mutableStateOf("") }
    val key = rememberSaveable { "reconcile:" + UUID.randomUUID() }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val card = a.kind == AccountKind.CREDIT_CARD
    val recorded by produceState<Long?>(null, day, a.balanceMinor) { value = vm.balanceAsOf(a.id, LocalDate.ofEpochDay(day)) }
    val typed = (Money.parseSigned(actual) as? Money.ParseResult.Ok)?.minor
    val signed = typed?.let { if (card) -it else it }
    val difference = recorded?.let { r -> signed?.minus(r) }
    AlertDialog(close, {
        TextButton({
            saving = true; error = null
            vm.reconcile(a.id, LocalDate.ofEpochDay(day), signed!!, reason.trim().takeIf { adjust && difference != 0L }, key) { saving = false; if (it is CommandResult.Success) close() else error = failure(it) }
        }, enabled = !saving && difference != null && (difference == 0L || adjust && reason.isNotBlank())) { Text(stringResource(R.string.mark_checked)) }
    }, dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.check_balance)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            DateButton(stringResource(R.string.date_value, shortDate(day)), day, today) { day = it }
            recorded?.let { Text(stringResource(R.string.recorded_value, money(if (card) -it else it))) }
            OutlinedTextField(actual, { actual = it.take(24) }, label = { Text(stringResource(if (card) R.string.actual_owed else R.string.actual_balance)) }, prefix = { Text("Rs. ") }, singleLine = true,
                isError = actual.isNotBlank() && typed == null, supportingText = (Money.parseSigned(actual) as? Money.ParseResult.Invalid)?.takeIf { actual.isNotBlank() }?.let { { Text(stringResource(amountError(it.reason))) } }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            if (difference == 0L) Text(stringResource(R.string.balances_match), color = MaterialTheme.colorScheme.primary)
            if (difference != null && difference != 0L) {
                // Phrase in terms of what the user typed, which for a card is the amount owed.
                val shown = if (card) -difference else difference
                Text(stringResource(if (shown > 0) R.string.actual_higher else R.string.actual_lower, formatPkr(Math.abs(shown))), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.difference_help), style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth().clickableRow { adjust = !adjust }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(adjust, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.record_adjustment)) }
                if (adjust) OutlinedTextField(reason, { reason = it.take(200) }, label = { Text(stringResource(R.string.reason)) }, singleLine = true)
            }
            if (pendingDrafts > 0) Text(androidx.compose.ui.res.pluralStringResource(R.plurals.pending_review, pendingDrafts, pendingDrafts), style = MaterialTheme.typography.bodySmall)
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        }
    })
}

@Composable
fun CategoriesScreen(vm: LedgerViewModel, back: () -> Unit) {
    val all by vm.allCategories.collectAsStateWithLifecycle()
    var direction by rememberSaveable { mutableStateOf(CategoryDirection.EXPENSE) }
    var renaming by remember { mutableStateOf<CategoryEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    val list = all.filter { it.direction == direction }
    val ordered = list.filter { it.parentId == null }.flatMap { p -> listOf(p) + list.filter { it.parentId == p.id } }
    SubScreen(stringResource(R.string.categories), back) { inner ->
        LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(start = PageSide, end = PageSide, bottom = 24.dp)) {
            item { Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                CategoryDirection.entries.forEach { d -> FilterChip(direction == d, { direction = d }, { Text(stringResource(if (d == CategoryDirection.EXPENSE) R.string.import_expenses else R.string.import_income)) }) } } }
            item { AddRow(R.string.add_category) { adding = true } }
            items(ordered, key = { it.id }) { c ->
                val parentArchived = c.parentId != null && list.find { it.id == c.parentId }?.archived == true
                val isle = LocalIsland.current; val child = c.parentId != null
                Box(Modifier.padding(start = if (child) 30.dp else 0.dp)) {
                    StoneRow({ NameStone(c.name, if (c.archived) MaterialTheme.colorScheme.surfaceVariant else if (direction == CategoryDirection.EXPENSE) isle.coral else isle.land, if (child) 36.dp else 46.dp) }, c.name, if (c.archived) stringResource(R.string.archived) else null, { renaming = c }) {
                        if (!parentArchived) TextButton({ vm.archiveCategory(c.id, !c.archived) }) { Text(stringResource(if (c.archived) R.string.unarchive else R.string.archive)) } }
                }
            }
        }
    }
    renaming?.let { c -> NameDialog(R.string.rename, c.name, { renaming = null }, { n -> all.any { it.id != c.id && it.direction == c.direction && it.parentId == c.parentId && it.name.equals(n.trim(), true) } }) { vm.renameCategory(c.id, it) } }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var parent by remember { mutableStateOf<CategoryEntity?>(null) }
        val none = stringResource(R.string.no_parent)
        val taken = list.any { it.name.equals(name.trim(), true) && it.parentId == parent?.id }
        AlertDialog({ adding = false }, { TextButton({ vm.addCategory(name, direction, parent?.id); adding = false }, enabled = name.isNotBlank() && !taken) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ adding = false }) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.add_category)) }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(name, { name = it.take(60) }, label = { Text(stringResource(R.string.account_name)) }, singleLine = true, isError = taken, supportingText = if (taken) ({ Text(stringResource(R.string.name_taken)) }) else null)
                    Picker(stringResource(R.string.parent_category), listOf<CategoryEntity?>(null) + list.filter { it.parentId == null && !it.archived }, parent, { it?.name ?: none }, false) { parent = it }
                }
            })
    }
}

@Composable
fun FilterDialog(f: ActivityFilter, accounts: List<AccountBalance>, categories: List<CategoryEntity>, close: () -> Unit, apply: (ActivityFilter) -> Unit) {
    var account by remember { mutableStateOf(f.accountId) }
    var category by remember { mutableStateOf(f.categoryId) }
    var from by remember { mutableStateOf(f.from) }
    var to by remember { mutableStateOf(f.to) }
    var min by remember { mutableStateOf(f.min?.let(Money::toInput).orEmpty()) }
    var max by remember { mutableStateOf(f.max?.let(Money::toInput).orEmpty()) }
    fun amount(s: String) = if (s.isBlank()) null else (Money.parse(s) as? Money.ParseResult.Ok)?.minor
    val low = amount(min); val high = amount(max)
    val amountsCrossed = low != null && high != null && low > high
    val datesCrossed = from.let { a -> to.let { b -> a != null && b != null && a > b } }
    val valid = (min.isBlank() || low != null) && (max.isBlank() || high != null) && !amountsCrossed && !datesCrossed
    val any = stringResource(R.string.any)
    val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(close, { TextButton({ apply(f.copy(accountId = account, categoryId = category, from = from, to = to, min = amount(min), max = amount(max))); close() }, enabled = valid) { Text(stringResource(R.string.apply)) } },
        dismissButton = { TextButton({ apply(ActivityFilter(f.query, f.type, people = f.people)); close() }) { Text(stringResource(R.string.clear)) } }, title = { Text(stringResource(R.string.filters)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                Picker(stringResource(R.string.account), listOf<String?>(null) + accounts.map { it.id }, account, { id -> accounts.find { it.id == id }?.name ?: any }, false) { account = it }
                Picker(stringResource(R.string.category), listOf<String?>(null) + categories.map { it.id }, category, { id -> categories.find { it.id == id }?.name ?: any }, false) { category = it }
                DateButton(stringResource(R.string.from_date, from?.let(::shortDate) ?: any), from) { from = it }
                DateButton(stringResource(R.string.to_date, to?.let(::shortDate) ?: any), to) { to = it }
                OutlinedTextField(min, { min = it.take(24) }, label = { Text(stringResource(R.string.min_amount)) }, singleLine = true, isError = optionalProblem(min) != null, supportingText = optionalProblem(min)?.let { { Text(it) } }, keyboardOptions = number)
                OutlinedTextField(max, { max = it.take(24) }, label = { Text(stringResource(R.string.max_amount)) }, singleLine = true, isError = optionalProblem(max) != null || amountsCrossed,
                    supportingText = (optionalProblem(max) ?: if (amountsCrossed) stringResource(R.string.err_range) else null)?.let { { Text(it) } }, keyboardOptions = number)
                if (datesCrossed) Text(stringResource(R.string.err_dates), color = MaterialTheme.colorScheme.error)
            }
        })
}
