package com.example.hisaabkitaab.feature

import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.Icons
import com.example.hisaabkitaab.core.ui.*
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
fun FundRow(f: FundBalance, onClick: () -> Unit) {
    val c = LocalIsland.current
    val detail = if (f.archived) stringResource(R.string.archived) else listOfNotNull(if (f.kind == FundKind.HELD) stringResource(R.string.held_label) else null, f.targetMinor?.let { stringResource(R.string.fund_target, money(it)) }).joinToString(", ")
    Column(Modifier.fillMaxWidth()) {
        StoneRow({ Stone(if (f.kind == FundKind.HELD) c.peach else c.land, Icons.Outlined.Savings, 46.dp, if (f.kind == FundKind.HELD) c.ink else c.onLand) }, f.name, detail, onClick) { Figure(f.balanceMinor) }
        f.targetMinor?.let { t -> Meter((f.balanceMinor.toFloat() / t), modifier = Modifier.padding(start = 60.dp, bottom = 8.dp)) }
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
        LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(horizontal = PageSide, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { PageIsland(if (f.kind == FundKind.HELD) LocalIsland.current.peach else LocalIsland.current.land) {
                BigFigure(money(f.balanceMinor))
                f.targetMinor?.let { Text(stringResource(R.string.fund_target, money(it)), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium) }
                Text(stringResource(if (f.kind == FundKind.HELD) R.string.fund_held_help else R.string.funds_note), style = MaterialTheme.typography.bodyMedium)
            } }
            if (!f.archived) item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { val some = f.balanceMinor > 0
                    if (f.kind == FundKind.PERSONAL) {
                        MainButton(stringResource(R.string.set_aside)) { action = FundAction.ADD }
                        ActionGrid(listOf(Act(stringResource(R.string.spend_from), some) { onAdd(AddPreset(AddType.EXPENSE, f.id)) }, Act(stringResource(R.string.take_out), some) { action = FundAction.TAKE }) +
                            (if (others.isNotEmpty()) listOf(Act(stringResource(R.string.move), some) { action = FundAction.MOVE }) else emptyList()))
                    } else {
                        MainButton(stringResource(R.string.held_received)) { onAdd(AddPreset(AddType.INCOME, f.id)) }
                        ActionGrid(listOf(Act(stringResource(R.string.held_spent), some) { onAdd(AddPreset(AddType.EXPENSE, f.id)) }))
                    }
                }
            }
            item { ActionGrid(listOf(Act(stringResource(R.string.edit)) { editing = true }) + (if (f.archived || f.balanceMinor == 0L) listOf(Act(stringResource(if (f.archived) R.string.unarchive else R.string.archive)) { vm.archiveFund(f.id, !f.archived) }) else emptyList())) }
            if (allocations.isNotEmpty()) item { SectionTitle(stringResource(R.string.set_aside_history)) }
            items(allocations, key = { it.id }) { a ->
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), Arrangement.spacedBy(14.dp), androidx.compose.ui.Alignment.CenterVertically) { val c = LocalIsland.current
                    Stone(if (a.amountMinor < 0) c.peach else c.land, Icons.Outlined.Savings, 46.dp, if (a.amountMinor < 0) c.ink else c.onLand)
                    Column(Modifier.weight(1f)) { Text(stringResource(if (a.moveId != null) R.string.moved else if (a.amountMinor > 0) R.string.was_set_aside else R.string.was_taken_out), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                        Text(shortDate(a.epochDay), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Figure(Math.abs(a.amountMinor), if (a.amountMinor < 0) "−" else "+")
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
fun PlanCard(p: PlanView, onClick: () -> Unit) = Card(onClick, Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest)) {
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
        Column(Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(horizontal = PageSide, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
            PageIsland(LocalIsland.current.land) {
                Text(stringResource(R.string.per_day), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium); BigFigure(money(p.plan.daily))
                Text(pluralStringResource(R.plurals.days_left, p.plan.days, p.plan.days, shortDate(p.lastDay)), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                if (p.plan.limitedByBudget) Text(stringResource(R.string.limited_by_budget, money(maxOf(0, p.inputs.budgetRemaining ?: 0))), style = MaterialTheme.typography.bodyMedium)
            }
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest), shape = MaterialTheme.shapes.large) { Column(Modifier.padding(18.dp), Arrangement.spacedBy(12.dp)) {
                line(R.string.recorded_balance, p.inputs.liquid, false)
                line(R.string.plan_funds, p.inputs.personalFunds); line(R.string.plan_held, p.inputs.heldForOthers); line(R.string.plan_cards, p.inputs.cardOwed)
                if (p.setting.includeOwed) line(R.string.plan_owed, p.inputs.owedToPeople)
                if (p.inputs.bills > 0) line(R.string.plan_bills, p.inputs.bills)
                if (p.inputs.extraReserve > 0) line(R.string.plan_extra, p.inputs.extraReserve)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LabelledAmount(stringResource(R.string.available_to_spend), money(p.plan.available), MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            } }
            if (p.plan.shortfall > 0) Text(stringResource(R.string.shortfall, money(p.plan.shortfall)), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
            if (p.dateExpired) Text(stringResource(R.string.date_expired), color = MaterialTheme.colorScheme.error)
            Text(stringResource(R.string.plan_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SectionTitle(stringResource(R.string.plan_choices))
            DateButton(stringResource(R.string.make_it_last, shortDate(p.lastDay)), p.lastDay, max = DayLimits.planMax(), min = LocalDate.now().toEpochDay()) { vm.savePlan(p.setting.copy(lastDay = it)) }
            if (p.setting.lastDay != null) ActionGrid(listOf(Act(stringResource(R.string.use_month_end)) { vm.savePlan(p.setting.copy(lastDay = null)) }))
            Row(Modifier.fillMaxWidth().clickableRow { vm.savePlan(p.setting.copy(includeOwed = !p.setting.includeOwed)) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(p.setting.includeOwed, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.include_owed, money(p.payables))) }
            AmountField(extra, R.string.extra_reserve, parsed == null) { extra = it }
            MainButton(stringResource(R.string.save), enabled = parsed != null && parsed != p.setting.extraReserveMinor) { parsed?.let { vm.savePlan(p.setting.copy(extraReserveMinor = it)) } }
            StoneRow({ Stone(LocalIsland.current.yellow, Icons.Outlined.EventRepeat, 46.dp, LocalIsland.current.ink) }, stringResource(R.string.regular), null, onRegular)
        }
    }
}
