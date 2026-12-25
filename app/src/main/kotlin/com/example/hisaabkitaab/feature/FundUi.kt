package com.example.hisaabkitaab.feature

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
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
import com.example.hisaabkitaab.data.repository.FundResult
import com.example.hisaabkitaab.domain.budget.PlanInputs
import com.example.hisaabkitaab.domain.budget.SpendingPlan
import java.time.LocalDate
import java.util.UUID

data class PlanView(val inputs: PlanInputs, val plan: SpendingPlan, val lastDay: Long, val setting: PlanSettingEntity, val dateExpired: Boolean, val payables: Long)
data class AddPreset(val type: AddType, val fundId: String?, val due: DueItem? = null)
private enum class FundAction { ADD, TAKE, MOVE }

private fun fundError(r: FundResult) = when (r) {
    FundResult.NOT_ENOUGH_FREE -> R.string.err_not_free; FundResult.NOT_ENOUGH_IN_FUND -> R.string.err_exceeds_fund; else -> R.string.err_save }

@Composable
private fun AmountField(value: String, label: Int, error: Boolean, onChange: (String) -> Unit) = OutlinedTextField(value, { onChange(it.take(24)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(label)) },
    prefix = { Text("Rs. ") }, singleLine = true, isError = error, supportingText = if (error) ({ Text(amountProblem(value) ?: stringResource(R.string.err_amount_invalid)) }) else null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))

@Composable
fun FundRow(f: FundBalance, onClick: () -> Unit) = Column(Modifier.fillMaxWidth().clickableRow(onClick).padding(vertical = 10.dp), Arrangement.spacedBy(6.dp)) {
    LabelledAmount(f.name, money(f.balanceMinor))
    if (f.archived) Text(stringResource(R.string.archived), style = MaterialTheme.typography.bodyMedium)
    else if (f.kind == FundKind.HELD) Text(stringResource(R.string.held_label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    f.targetMinor?.let { t ->
        LinearProgressIndicator({ (f.balanceMinor.toFloat() / t).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(6.dp), drawStopIndicator = {})
        Text(stringResource(R.string.fund_target, money(t)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun FundEditor(vm: LedgerViewModel, f: FundBalance?, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(f?.name.orEmpty()) }
    var kind by rememberSaveable { mutableStateOf(f?.kind ?: FundKind.PERSONAL) }
    var target by rememberSaveable { mutableStateOf(f?.targetMinor?.let(Money::toInput).orEmpty()) }
    val minor = (Money.parse(target) as? Money.ParseResult.Ok)?.minor
    val others by vm.funds.collectAsStateWithLifecycle()
    val taken = others.any { it.id != f?.id && it.name.equals(name.trim(), true) }
    val valid = name.isNotBlank() && !taken && (target.isBlank() || minor != null)
    AlertDialog(close, { TextButton({ if (f == null) vm.createFund(name, kind, minor) else vm.editFund(f.id, name, minor); close() }, enabled = valid) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(if (f == null) R.string.add_fund else R.string.edit_fund)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, label = { Text(stringResource(R.string.account_name)) }, singleLine = true, isError = taken, supportingText = if (taken) ({ Text(stringResource(R.string.name_taken)) }) else null)
                if (f == null) FundKind.entries.forEach { k ->
                    Row(Modifier.fillMaxWidth().clickableRow { kind = k }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(kind == k, null); Spacer(Modifier.width(12.dp))
                        Column { Text(stringResource(if (k == FundKind.PERSONAL) R.string.fund_mine else R.string.fund_held)); Text(stringResource(if (k == FundKind.PERSONAL) R.string.fund_mine_help else R.string.fund_held_help), style = MaterialTheme.typography.bodySmall) }
                    }
                }
                AmountField(target, R.string.target_optional, target.isNotBlank() && minor == null) { target = it }
            }
        })
}

@Composable
fun FundScreen(vm: LedgerViewModel, f: FundBalance, all: List<FundBalance>, free: Long, snack: SnackbarHostState, back: () -> Unit, onOpen: (ActivityRow) -> Unit, onAdd: (AddPreset) -> Unit) {
    val rows by remember(f.id) { vm.fundActivity(f) }.collectAsStateWithLifecycle(emptyList())
    val allocations by remember(f.id) { vm.fundAllocations(f.id) }.collectAsStateWithLifecycle(emptyList())
    var action by rememberSaveable { mutableStateOf<FundAction?>(null) }
    var editing by remember { mutableStateOf(false) }
    val others = all.filter { it.id != f.id && it.kind == FundKind.PERSONAL && !it.archived }
    SubScreen(f.name, back, snack) { inner ->
        LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(money(f.balanceMinor), style = MaterialTheme.typography.headlineMedium.merge(Tabular))
                Text(stringResource(if (f.kind == FundKind.HELD) R.string.fund_held_help else R.string.funds_note), style = MaterialTheme.typography.bodyMedium)
                f.targetMinor?.let { Text(stringResource(R.string.fund_target, money(it)), style = MaterialTheme.typography.bodyMedium) }
            }
            if (!f.archived) item {
                if (f.kind == FundKind.PERSONAL) {
                    Button({ action = FundAction.ADD }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_aside)) }
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ onAdd(AddPreset(AddType.EXPENSE, f.id)) }, enabled = f.balanceMinor > 0) { Text(stringResource(R.string.spend_from)) }
                        OutlinedButton({ action = FundAction.TAKE }, enabled = f.balanceMinor > 0) { Text(stringResource(R.string.take_out)) }
                        if (others.isNotEmpty()) OutlinedButton({ action = FundAction.MOVE }, enabled = f.balanceMinor > 0) { Text(stringResource(R.string.move)) }
                    }
                } else Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    Button({ onAdd(AddPreset(AddType.INCOME, f.id)) }) { Text(stringResource(R.string.held_received)) }
                    OutlinedButton({ onAdd(AddPreset(AddType.EXPENSE, f.id)) }, enabled = f.balanceMinor > 0) { Text(stringResource(R.string.held_spent)) }
                }
            }
            item { Row {
                TextButton({ editing = true }) { Text(stringResource(R.string.edit)) }
                if (f.archived || f.balanceMinor == 0L) TextButton({ vm.archiveFund(f.id, !f.archived) }) { Text(stringResource(if (f.archived) R.string.unarchive else R.string.archive)) }
            } }
            if (allocations.isNotEmpty()) item { SectionTitle(stringResource(R.string.set_aside_history)) }
            items(allocations, key = { it.id }) { a ->
                Row(Modifier.padding(vertical = 6.dp)) {
                    Column(Modifier.weight(1f)) { Text(stringResource(if (a.moveId != null) R.string.moved else if (a.amountMinor > 0) R.string.was_set_aside else R.string.was_taken_out)); Text(shortDate(a.epochDay), style = MaterialTheme.typography.bodySmall) }
                    Text((if (a.amountMinor < 0) "−" else "+") + money(Math.abs(a.amountMinor)), style = MaterialTheme.typography.bodyLarge.merge(Tabular))
                }
            }
            if (rows.isNotEmpty()) item { SectionTitle(stringResource(R.string.activity)) }
            items(rows, key = { it.id }) { EntryRow(it, onOpen) }
            if (rows.isEmpty() && allocations.isEmpty()) item { Empty(stringResource(R.string.no_activity)) }
        }
    }
    if (editing) FundEditor(vm, f) { editing = false }
    action?.let { act -> FundAmountDialog(vm, f, act, others, free) { action = null } }
}

@Composable
private fun FundAmountDialog(vm: LedgerViewModel, f: FundBalance, act: FundAction, others: List<FundBalance>, free: Long, close: () -> Unit) {
    var amount by rememberSaveable { mutableStateOf("") }
    var to by rememberSaveable { mutableStateOf<String?>(null) }
    var tried by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val key = rememberSaveable { UUID.randomUUID().toString() }
    val minor = (Money.parse(amount) as? Money.ParseResult.Ok)?.minor
    AlertDialog(close, { TextButton({
        tried = true; error = null
        if (minor != null && (act != FundAction.MOVE || to != null)) {
            saving = true
            val done = { r: FundResult -> saving = false; if (r == FundResult.OK) close() else error = fundError(r) }
            if (act == FundAction.MOVE) vm.moveFund(f.id, to!!, minor, key, done) else vm.allocateFund(f.id, if (act == FundAction.TAKE) -minor else minor, key, done)
        }
    }, enabled = !saving) { Text(stringResource(R.string.save)) } }, dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(when (act) { FundAction.ADD -> R.string.set_aside; FundAction.TAKE -> R.string.take_out; FundAction.MOVE -> R.string.move })) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (act == FundAction.ADD) stringResource(R.string.free_to_set_aside, money(maxOf(0, free))) else stringResource(R.string.in_this_fund, money(f.balanceMinor)))
                AmountField(amount, R.string.amount, tried && minor == null) { amount = it }
                if (act == FundAction.MOVE) Picker(stringResource(R.string.to_account), others, others.find { it.id == to }, { it.name }, tried && to == null) { to = it.id }
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        })
}

@Composable
fun PlanCard(p: PlanView, onClick: () -> Unit) = Card(onClick, Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest), border = CardDefaults.outlinedCardBorder()) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) {
        Row {
            Column(Modifier.weight(1f)) { Text(stringResource(R.string.available_to_spend), color = MaterialTheme.colorScheme.onSurfaceVariant); Text(money(p.plan.available), style = MaterialTheme.typography.titleMedium.merge(Tabular)) }
            Column(Modifier.weight(1f)) { Text(stringResource(R.string.per_day), color = MaterialTheme.colorScheme.onSurfaceVariant); Text(money(p.plan.daily), style = MaterialTheme.typography.titleMedium.merge(Tabular)) }
        }
        if (p.plan.shortfall > 0) Text(stringResource(R.string.shortfall, money(p.plan.shortfall)), color = MaterialTheme.colorScheme.error)
        if (p.plan.limitedByBudget) Text(stringResource(R.string.per_day_budget), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(pluralStringResource(R.plurals.days_left, p.plan.days, p.plan.days, shortDate(p.lastDay)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.see_calculation), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun PlanScreen(vm: LedgerViewModel, p: PlanView, onRegular: () -> Unit, back: () -> Unit) {
    var extra by rememberSaveable { mutableStateOf(p.setting.extraReserveMinor.takeIf { it > 0 }?.let(Money::toInput).orEmpty()) }
    val parsed = if (extra.isBlank()) 0L else (Money.parse(extra) as? Money.ParseResult.Ok)?.minor
    @Composable fun line(label: Int, v: Long, minus: Boolean = true) = LabelledAmount(stringResource(label), (if (minus) "− " else "") + money(v))
    SubScreen(stringResource(R.string.available_to_spend), back) { inner ->
        Column(Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
            line(R.string.recorded_balance, p.inputs.liquid, false)
            line(R.string.plan_funds, p.inputs.personalFunds); line(R.string.plan_held, p.inputs.heldForOthers); line(R.string.plan_cards, p.inputs.cardOwed)
            if (p.setting.includeOwed) line(R.string.plan_owed, p.inputs.owedToPeople)
            if (p.inputs.bills > 0) line(R.string.plan_bills, p.inputs.bills)
            if (p.inputs.extraReserve > 0) line(R.string.plan_extra, p.inputs.extraReserve)
            HorizontalDivider()
            Row { Text(stringResource(R.string.available_to_spend), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(money(p.plan.available), style = MaterialTheme.typography.titleMedium.merge(Tabular)) }
            if (p.plan.shortfall > 0) Text(stringResource(R.string.shortfall, money(p.plan.shortfall)), color = MaterialTheme.colorScheme.error)
            if (p.plan.limitedByBudget) Text(stringResource(R.string.limited_by_budget, money(maxOf(0, p.inputs.budgetRemaining ?: 0))))
            Row { Text(stringResource(R.string.per_day), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(money(p.plan.daily), style = MaterialTheme.typography.titleMedium.merge(Tabular)) }
            Text(pluralStringResource(R.plurals.days_left, p.plan.days, p.plan.days, shortDate(p.lastDay)))
            if (p.dateExpired) Text(stringResource(R.string.date_expired), color = MaterialTheme.colorScheme.error)
            Text(stringResource(R.string.plan_note), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            SectionTitle(stringResource(R.string.plan_choices))
            Row(verticalAlignment = Alignment.CenterVertically) {
                DateButton(stringResource(R.string.make_it_last, shortDate(p.lastDay)), p.lastDay, max = DayLimits.planMax(), min = LocalDate.now().toEpochDay()) { vm.savePlan(p.setting.copy(lastDay = it)) }
                if (p.setting.lastDay != null) TextButton({ vm.savePlan(p.setting.copy(lastDay = null)) }) { Text(stringResource(R.string.use_month_end)) }
            }
            Row(Modifier.fillMaxWidth().clickableRow { vm.savePlan(p.setting.copy(includeOwed = !p.setting.includeOwed)) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(p.setting.includeOwed, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.include_owed, money(p.payables))) }
            TextButton(onRegular) { Text(stringResource(R.string.regular)) }
            AmountField(extra, R.string.extra_reserve, parsed == null) { extra = it }
            Button({ parsed?.let { vm.savePlan(p.setting.copy(extraReserveMinor = it)) } }, enabled = parsed != null && parsed != p.setting.extraReserveMinor) { Text(stringResource(R.string.save)) }
        }
    }
}
