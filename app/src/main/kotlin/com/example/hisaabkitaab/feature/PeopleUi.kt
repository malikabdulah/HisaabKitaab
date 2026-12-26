package com.example.hisaabkitaab.feature

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.domain.ledger.EntryType
import com.example.hisaabkitaab.domain.ledger.SplitCalculator
import com.example.hisaabkitaab.domain.ledger.SplitMode
import java.time.LocalDate
import java.util.UUID

enum class MoreKind(val label: Int, val help: Int) {
    SPLIT(R.string.split_bill, R.string.split_help), REFUND(R.string.type_refund, R.string.refund_help),
    LEND(R.string.lent, R.string.lent_help), GOT_BACK(R.string.got_back, R.string.got_back_help),
    BORROW(R.string.borrowed, R.string.borrowed_help), PAID_BACK(R.string.paid_back, R.string.paid_back_help),
    PAID_FOR_ME(R.string.paid_for_me, R.string.paid_for_me_help);
    val moneyIn get() = this == REFUND || this == GOT_BACK || this == BORROW
}

/** What to open the sheet with. Every field is only a starting value the user can change. */
data class MoreStart(val kind: MoreKind, val person: PersonBalance? = null, val refund: RefundTarget? = null, val draft: CaptureDraftEntity? = null, /** The loan a repayment is for, and what is due on it. */ val loanId: String? = null, val amountMinor: Long? = null)

data class MoreForm(
    val kind: MoreKind, val amountMinor: Long, val accountId: String?, val people: List<Pair<String, Long>>, val ownShare: Long,
    val categoryId: String?, val refundOfEvent: String?, val title: String, val notes: String, val date: LocalDate, val key: String, val draftId: String?, val fundId: String? = null, val eventId: String? = null, val loanId: String? = null,
)

private val NameList = listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<String>, String>({ it.toList() }, { it.toMutableStateList() })

@Composable
private fun PersonChips(people: List<PersonBalance>, taken: List<String>, onPick: (String) -> Unit) {
    val free = people.filter { p -> !p.archived && taken.none { it.equals(p.name, true) } }
    if (free.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { free.forEach { p -> SuggestionChip({ onPick(p.name) }, { Text(p.name) }) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreSheet(vm: LedgerViewModel, start: MoreStart, accounts: List<AccountBalance>, categories: List<CategoryEntity>, people: List<PersonBalance>, funds: List<FundBalance>, events: List<EventTotal>, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    val kind = start.kind
    val limit = when (kind) { MoreKind.GOT_BACK -> start.person?.owesMe; MoreKind.PAID_BACK -> start.person?.iOwe; else -> null }
    var amount by rememberSaveable { mutableStateOf((start.draft?.amountMinor ?: start.amountMinor ?: limit ?: start.refund?.remaining)?.let(Money::toInput).orEmpty()) }
    val usable = accounts.filter { kind != MoreKind.BORROW || it.kind.isLiquid }
    var account by rememberSaveable { mutableStateOf(usable.singleOrNull()?.id) }
    var person by rememberSaveable { mutableStateOf(start.person?.name.orEmpty()) }
    val names = rememberSaveable(saver = NameList) { mutableStateListOf() }
    val values = rememberSaveable(saver = NameList) { mutableStateListOf() }
    var mode by rememberSaveable { mutableStateOf(SplitMode.EQUAL) }
    var includeMe by rememberSaveable { mutableStateOf(true) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var unlinked by rememberSaveable { mutableStateOf(false) }
    var refund by remember { mutableStateOf(start.refund) }
    val fund = funds.find { it.id == refund?.fundId && !it.archived }
    var event by rememberSaveable { mutableStateOf<String?>(null) }
    var toFund by rememberSaveable { mutableStateOf(true) }
    var title by rememberSaveable { mutableStateOf(start.draft?.merchant.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableLongStateOf(start.draft?.epochDay ?: LocalDate.now().toEpochDay()) }
    val key = rememberSaveable { UUID.randomUUID().toString() }
    var tried by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    val parsed = Money.parse(amount)
    val minor = (parsed as? Money.ParseResult.Ok)?.minor
    val split = if (kind == MoreKind.SPLIT && minor != null) SplitCalculator.split(minor, names.size, mode, includeMe, values.toList()) else null
    val known = people.find { it.name.equals(person.trim(), true) }
    val owed = when (kind) { MoreKind.GOT_BACK -> known?.owesMe ?: 0; MoreKind.PAID_BACK -> known?.iOwe ?: 0; else -> null }
    val expense = categories.filter { it.direction == CategoryDirection.EXPENSE }
    val ask: @Composable (String, Boolean) -> Unit = { text, show -> if (show) Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

    val filled = listOf(amount, account.orEmpty(), person, names.joinToString(), values.joinToString(), category.orEmpty(), title, notes, "$day").joinToString("\u001f")
    val initially = rememberSaveable { filled }
    FormSheet(filled != initially && !saving, onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).imePadding()) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Text(stringResource(kind.label), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(kind.help), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (kind == MoreKind.REFUND) {
                    refund?.let { r ->
                        Text(stringResource(R.string.refund_of, r.title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.refund_remaining, money(r.remaining)))
                        if (start.refund == null) TextButton({ refund = null }) { Text(stringResource(R.string.refund_change)) }
                    } ?: RefundChoice(vm, unlinked, { unlinked = it }) { refund = it; if (start.draft == null) amount = Money.toInput(it.remaining) }
                    ask(stringResource(R.string.err_refund_choose), tried && refund == null && !unlinked)
                }
                val bad = (parsed as? Money.ParseResult.Invalid)?.takeIf { tried }
                OutlinedTextField(amount, { amount = it.take(24) }, Modifier.fillMaxWidth(), label = { Text(stringResource(if (kind == MoreKind.SPLIT) R.string.total_bill else R.string.amount)) }, prefix = { Text("Rs. ") },
                    singleLine = true, isError = bad != null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), supportingText = bad?.let { { Text(stringResource(amountError(it.reason))) } })
                if (kind != MoreKind.PAID_FOR_ME) Picker(stringResource(if (kind.moneyIn) R.string.received_in else R.string.paid_from), usable, usable.find { it.id == account }, { it.name }, tried && account == null) { account = it.id }

                if (kind == MoreKind.SPLIT) {
                    var fresh by rememberSaveable { mutableStateOf("") }
                    fun addName(n: String) { val c = n.trim(); if (c.isNotEmpty() && names.none { it.equals(c, true) }) { names += c; values += "" }; fresh = "" }
                    Text(stringResource(R.string.split_with), style = MaterialTheme.typography.titleMedium)
                    names.forEachIndexed { i, n ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(n, Modifier.weight(1f))
                            if (mode == SplitMode.EQUAL) split?.let { Text(formatPkr(it.others[i]), style = MaterialTheme.typography.bodyLarge.merge(Tabular)) }
                            else OutlinedTextField(values[i], { values[i] = it.take(16) }, Modifier.width(140.dp), singleLine = true, label = { Text(stringResource(if (mode == SplitMode.PERCENT) R.string.percent else R.string.amount)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                            IconButton({ names.removeAt(i); values.removeAt(i) }) { Icon(Icons.Outlined.Close, stringResource(R.string.remove_person, n)) }
                        }
                    }
                    PersonChips(people, names) { addName(it) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(fresh, { fresh = it.take(60) }, Modifier.weight(1f), label = { Text(stringResource(R.string.person_name)) }, singleLine = true)
                        TextButton({ addName(fresh) }, enabled = fresh.isNotBlank()) { Text(stringResource(R.string.add_person)) }
                    }
                    ask(stringResource(R.string.err_split_people), tried && names.isEmpty())
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        SplitMode.entries.forEach { m -> FilterChip(mode == m, { mode = m }, { Text(stringResource(when (m) { SplitMode.EQUAL -> R.string.split_equal; SplitMode.AMOUNTS -> R.string.split_amounts; SplitMode.PERCENT -> R.string.split_percent })) }) }
                    }
                    if (mode == SplitMode.EQUAL) Row(Modifier.fillMaxWidth().clickableRow { includeMe = !includeMe }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(includeMe, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.include_me)) }
                    if (split != null) Text(stringResource(R.string.split_summary, formatPkr(split.own), formatPkr(split.others.sum())), style = MaterialTheme.typography.titleMedium)
                    ask(stringResource(R.string.err_split), tried && names.isNotEmpty() && minor != null && split == null)
                } else if (kind != MoreKind.REFUND) {
                    if (start.person == null) {
                        OutlinedTextField(person, { person = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.person_name)) }, singleLine = true, isError = tried && person.isBlank(),
                            supportingText = if (tried && person.isBlank()) ({ Text(stringResource(R.string.err_name)) }) else null)
                        PersonChips(people.filter { when (kind) { MoreKind.GOT_BACK -> it.owesMe > 0; MoreKind.PAID_BACK -> it.iOwe > 0; else -> true } }, listOf(person.trim())) { person = it }
                    } else Text(start.person.name, style = MaterialTheme.typography.titleMedium)
                    if (owed != null && person.isNotBlank()) {
                        val text = stringResource(if (kind == MoreKind.GOT_BACK) R.string.owes_you else R.string.you_owe, money(owed))
                        Text(text, color = if (minor != null && minor > owed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (kind == MoreKind.REFUND && fund != null) Row(Modifier.fillMaxWidth().clickableRow { toFund = !toFund }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(toFund, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.refund_to_fund, fund.name)) }
                if (kind == MoreKind.SPLIT || kind == MoreKind.PAID_FOR_ME || kind == MoreKind.REFUND && refund == null && unlinked)
                    Picker(stringResource(R.string.category), expense, expense.find { it.id == category }, { it.name }, tried && category == null) { category = it.id }
                if (kind == MoreKind.SPLIT || kind == MoreKind.PAID_FOR_ME) EventPick(events, event) { event = it }
                OutlinedTextField(title, { title = it.take(120) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.title_optional)) }, singleLine = true)
                OutlinedTextField(notes, { notes = it.take(2000) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.notes_optional)) }, maxLines = 4)
                EntryNotes(usable.find { it.id == account }.takeIf { kind != MoreKind.PAID_FOR_ME }, if (kind.moneyIn) null else minor, day)
                // Money cannot come back before it was spent.
                LaunchedEffect(refund) { refund?.let { if (day < it.epochDay) day = it.epochDay } }
                DateButton(stringResource(R.string.date_value, shortDate(day)), day, min = refund?.epochDay) { day = it }
            }
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Button({
                tried = true; error = null
                val needsCategory = kind == MoreKind.SPLIT || kind == MoreKind.PAID_FOR_ME || kind == MoreKind.REFUND && refund == null
                val ready = minor != null && (kind == MoreKind.PAID_FOR_ME || account != null) && (!needsCategory || category != null) && when (kind) {
                    MoreKind.SPLIT -> split != null; MoreKind.REFUND -> refund != null || unlinked; else -> person.isNotBlank() }
                if (ready && owed != null && minor!! > owed) error = R.string.err_over_owed
                else if (ready) {
                    saving = true
                    val who = if (kind == MoreKind.SPLIT) names.zip(split!!.others) else if (kind == MoreKind.REFUND) emptyList() else listOf(person.trim() to minor!!)
                    vm.saveMore(MoreForm(kind, minor!!, account, who, split?.own ?: 0, refund?.categoryId ?: category, refund?.eventId, title, notes, LocalDate.ofEpochDay(day), key, start.draft?.id, fund?.id.takeIf { toFund && kind == MoreKind.REFUND }, event, loanId = start.loanId)) { r ->
                        saving = false; if (r is CommandResult.Success) onSaved(r.entryId) else error = failure(r) }
                }
            }, Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 48.dp), enabled = !saving) { Text(stringResource(R.string.save)) }
        }
    }
}

/** A refund is either tied to an expense or explicitly marked as not being in the app. */
@Composable
private fun RefundChoice(vm: LedgerViewModel, unlinked: Boolean, onUnlinked: (Boolean) -> Unit, onPick: (RefundTarget) -> Unit) {
    val recent by remember { vm.refundable() }.collectAsStateWithLifecycle(emptyList())
    var pickedId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pickedId) { pickedId?.let { id -> vm.refundTarget(id)?.let(onPick) } }
    if (!unlinked) Picker(stringResource(R.string.refund_for), recent, null, { "${it.title.ifBlank { it.categoryName.orEmpty() }} · ${money(it.amountMinor)} · ${shortDate(it.epochDay)}" }, false) { pickedId = it.id }
    Row(Modifier.fillMaxWidth().clickableRow { onUnlinked(!unlinked) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(unlinked, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.refund_unlinked)) }
}

@Composable
fun PersonRow(p: PersonBalance, onClick: () -> Unit) = FlatRow(onClick, { Text(p.name) },
    supporting = { Column {
        if (p.owesMe > 0) Text(stringResource(R.string.owes_you, money(p.owesMe)), color = MaterialTheme.colorScheme.primary)
        if (p.iOwe > 0) Text(stringResource(R.string.you_owe, money(p.iOwe)))
        if (p.owesMe == 0L && p.iOwe == 0L) Text(stringResource(if (p.archived) R.string.archived else R.string.settled))
    } })

@Composable
fun PersonScreen(vm: LedgerViewModel, p: PersonBalance, snack: SnackbarHostState, back: () -> Unit, onOpen: (ActivityRow) -> Unit, onSaved: (String) -> Unit, onMore: (MoreStart) -> Unit) {
    val debts by remember(p.id) { vm.debtRows(p.id) }.collectAsStateWithLifecycle(emptyList()); val terms by vm.debtTerms.collectAsStateWithLifecycle(); val tied by vm.debtPayments.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val rows by remember(p.id) { vm.personActivity(p) }.collectAsStateWithLifecycle(null)
    var renaming by remember { mutableStateOf(false) }
    val people by vm.people.collectAsStateWithLifecycle()
    SubScreen(p.name, back, snack) { inner ->
        LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                val big = MaterialTheme.typography.titleLarge.merge(Tabular)
                if (p.owesMe > 0) Text(stringResource(R.string.owes_you, money(p.owesMe)), style = big)
                if (p.iOwe > 0) Text(stringResource(R.string.you_owe, money(p.iOwe)), style = big)
                if (p.owesMe == 0L && p.iOwe == 0L) Text(stringResource(R.string.settled), style = big)
                if (p.owesMe > 0 && p.iOwe > 0) Text(stringResource(R.string.not_netted), style = MaterialTheme.typography.bodySmall)
            }
            listOf(true, false).forEach { mine -> val open = loansOf(debts, mine, terms, tied).filter { it.left > 0 }
                if (open.size > 1 || open.any { it.terms.due != null }) item { SectionTitle(stringResource(if (mine) R.string.loans_mine else R.string.loans_theirs)) }
                items(open, key = { (if (mine) "m" else "t") + it.id }) { l -> LoanCard(vm, p, l, mine, { onMore(MoreStart(if (mine) MoreKind.GOT_BACK else MoreKind.PAID_BACK, p, loanId = l.id, amountMinor = l.nextAmount ?: l.left)) }, onSaved) } }
            if (p.owesMe > 0) item { Button({ onMore(MoreStart(MoreKind.GOT_BACK, p)) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.got_back)) } }
            if (p.iOwe > 0) item { Button({ onMore(MoreStart(MoreKind.PAID_BACK, p)) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.paid_back)) } }
            item { Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                listOf(MoreKind.LEND, MoreKind.BORROW, MoreKind.PAID_FOR_ME).forEach { k -> OutlinedButton({ onMore(MoreStart(k, p)) }) { Text(stringResource(k.label)) } }
                TextButton({ renaming = true }) { Text(stringResource(R.string.rename)) }
                if (debts.isNotEmpty()) TextButton({ shareStatement(context, p.name, debts, p) }) { Text(stringResource(R.string.share_statement)) }
                if (p.archived || p.owesMe == 0L && p.iOwe == 0L) TextButton({ vm.setPersonArchived(p.id, !p.archived) }) { Text(stringResource(if (p.archived) R.string.unarchive else R.string.archive)) }
            } }
            item { SectionTitle(stringResource(R.string.activity)) }
            if (rows?.isEmpty() == true) item { Empty(stringResource(R.string.no_activity)) }
            items(rows.orEmpty(), key = { it.id }) { EntryRow(it, onOpen) }
        }
    }
    if (renaming) NameDialog(R.string.rename, p.name, { renaming = false }, { n -> people.any { it.id != p.id && it.name.equals(n.trim(), true) } }) { vm.renamePerson(p.id, it) }
}
