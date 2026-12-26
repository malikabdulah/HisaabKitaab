package com.example.hisaabkitaab.feature

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.Icons
import com.example.hisaabkitaab.core.ui.*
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
import java.util.UUID

/** What applying a rule to past transactions would do, shown before anything changes. */
data class RulePreview(val rule: RuleEntity, val targets: List<RuleTarget>, val checkedAffected: Int)

@Composable
fun ruleName(r: RuleEntity): String = r.merchant?.let { if (r.prefix) stringResource(R.string.rule_starts, it) else "“$it”" } ?: stringResource(R.string.rule_account_hint, r.accountHint.orEmpty())

@Composable
fun RulesScreen(vm: LedgerViewModel, accounts: List<AccountBalance>, categories: List<CategoryEntity>, funds: List<FundBalance>, snack: SnackbarHostState, back: () -> Unit) {
    val rules by vm.rules.collectAsStateWithLifecycle()
    val preview by vm.rulePreview.collectAsStateWithLifecycle()
    val undo by vm.ruleUndo.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Pair<Boolean, RuleEntity?>>(false to null) }
    var nothing by remember { mutableStateOf(false) }
    SubScreen(stringResource(R.string.rules), back, snack) { inner ->
        LazyColumn(Modifier.padding(inner).fillMaxSize(), contentPadding = PaddingValues(horizontal = PageSide, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { PageIsland(LocalIsland.current.lilac) {
                BigFigure(pluralStringResource(R.plurals.rules_count, rules.size, rules.size)); Text(stringResource(R.string.rules_help), style = MaterialTheme.typography.bodyMedium)
            } }
            if (undo.isNotEmpty()) item { Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest), shape = MaterialTheme.shapes.large) { Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(pluralStringResource(R.plurals.rule_changed, undo.size, undo.size), Modifier.weight(1f)); TextButton({ vm.undoRule() }) { Text(stringResource(R.string.undo)) } } } }
            item { MainButton(stringResource(R.string.add_rule)) { editing = true to null } }
            if (rules.isEmpty()) item { Empty(stringResource(R.string.no_rules)) }
            items(rules, key = { it.id }) { r ->
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLowest), shape = MaterialTheme.shapes.large) {
                    Column(Modifier.clickableRow { editing = true to r }.padding(18.dp), Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Stone(LocalIsland.current.lilac, Icons.Outlined.AutoFixHigh, 46.dp, LocalIsland.current.ink)
                            Text(ruleName(r), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Switch(r.enabled, { vm.saveRule(r.copy(enabled = it)) })
                        }
                        Text(listOfNotNull(categories.find { it.id == r.categoryId }?.name, accounts.find { it.id == r.accountId }?.name, funds.find { it.id == r.fundId }?.name, r.title).joinToString(" · "))
                        if (r.enabled && r.categoryId != null && r.merchant != null) TextButton({ vm.previewRule(r) { nothing = true } }) { Text(stringResource(R.string.apply_past)) }
                    }
                }
            }
        }
    }
    if (editing.first) RuleEditor(vm, editing.second, accounts, categories, funds) { editing = false to null }
    if (nothing) AlertDialog({ nothing = false }, { TextButton({ nothing = false }) { Text(stringResource(R.string.ok)) } }, text = { Text(stringResource(R.string.rule_nothing)) })
    preview?.let { p ->
        AlertDialog({ vm.rulePreview.value = null }, { TextButton({ vm.applyRule(p) }) { Text(stringResource(R.string.apply)) } }, dismissButton = { TextButton({ vm.rulePreview.value = null }) { Text(stringResource(R.string.cancel)) } },
            title = { Text(pluralStringResource(R.plurals.rule_preview, p.targets.size, p.targets.size, categories.find { it.id == p.rule.categoryId }?.name.orEmpty())) }, text = {
                Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                    p.targets.take(8).forEach { t -> Text(stringResource(R.string.rule_preview_row, t.title, money(t.amountMinor), shortDate(t.epochDay), t.categoryName), style = MaterialTheme.typography.bodyMedium) }
                    if (p.targets.size > 8) Text(pluralStringResource(R.plurals.more_due, p.targets.size - 8, p.targets.size - 8))
                    if (p.checkedAffected > 0) Text(pluralStringResource(R.plurals.rule_recheck, p.checkedAffected, p.checkedAffected), color = MaterialTheme.colorScheme.error)
                    Text(stringResource(R.string.rule_history), style = MaterialTheme.typography.bodySmall)
                }
            })
    }
}

@Composable
private fun RuleEditor(vm: LedgerViewModel, r: RuleEntity?, accounts: List<AccountBalance>, categories: List<CategoryEntity>, funds: List<FundBalance>, close: () -> Unit) {
    var merchant by rememberSaveable { mutableStateOf(r?.merchant.orEmpty()) }
    var prefix by rememberSaveable { mutableStateOf(r?.prefix ?: false) }
    var income by rememberSaveable { mutableStateOf(r?.income ?: false) }
    var category by rememberSaveable { mutableStateOf(r?.categoryId) }
    var account by rememberSaveable { mutableStateOf(r?.accountId) }
    var fund by rememberSaveable { mutableStateOf(r?.fundId) }
    var title by rememberSaveable { mutableStateOf(r?.title.orEmpty()) }
    var min by rememberSaveable { mutableStateOf(r?.minMinor?.let(Money::toInput).orEmpty()) }
    var max by rememberSaveable { mutableStateOf(r?.maxMinor?.let(Money::toInput).orEmpty()) }
    fun minor(s: String) = (Money.parse(s) as? Money.ParseResult.Ok)?.minor
    val hintOnly = r != null && r.merchant == null
    val lo = minor(min); val hi = minor(max)
    val rangeOk = (min.isBlank() || lo != null) && (max.isBlank() || hi != null) && (lo == null || hi == null || lo <= hi)
    val built = RuleEntity(r?.id ?: UUID.randomUUID().toString(), if (hintOnly) null else RuleEngine.normalize(merchant).ifEmpty { null }, prefix, if (hintOnly) r?.income else income, lo, hi, r?.accountHint, r?.source,
        category, account, fund.takeIf { !income }, title.trim().ifEmpty { null }, r?.enabled ?: true, r?.createdAt ?: System.currentTimeMillis())
    val none = stringResource(R.string.no_change)
    val options = categories.filter { it.direction == if (income) CategoryDirection.INCOME else CategoryDirection.EXPENSE }
    val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(close, { TextButton({ vm.saveRule(built); close() }, enabled = built.isUsable && rangeOk) { Text(stringResource(R.string.save)) } }, dismissButton = {
        if (r != null) TextButton({ vm.deleteRule(r.id); close() }) { Text(stringResource(R.string.delete)) }
        TextButton(close) { Text(stringResource(R.string.cancel)) }
    }, title = { Text(stringResource(if (r == null) R.string.add_rule else R.string.edit_rule)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            if (hintOnly) Text(ruleName(r!!)) else {
                Text(stringResource(R.string.rule_when), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(!income, { income = false; category = null }, { Text(stringResource(R.string.expense)) }); FilterChip(income, { income = true; category = null; fund = null }, { Text(stringResource(R.string.income)) }) }
                OutlinedTextField(merchant, { merchant = it.take(60) }, label = { Text(stringResource(R.string.rule_merchant)) }, singleLine = true)
                Row(Modifier.fillMaxWidth().clickableRow { prefix = !prefix }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(prefix, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.rule_prefix)) }
                OutlinedTextField(min, { min = it.take(24) }, label = { Text(stringResource(R.string.min_amount)) }, singleLine = true, isError = !rangeOk, keyboardOptions = number)
                (optionalProblem(min) ?: optionalProblem(max) ?: if (!rangeOk) stringResource(R.string.err_range) else null)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(max, { max = it.take(24) }, label = { Text(stringResource(R.string.max_amount)) }, singleLine = true, isError = !rangeOk, keyboardOptions = number)
            }
            Text(stringResource(R.string.rule_then), style = MaterialTheme.typography.titleSmall)
            if (!hintOnly) Picker(stringResource(R.string.category), listOf<CategoryEntity?>(null) + options, options.find { it.id == category }, { it?.name ?: none }, false) { category = it?.id }
            Picker(stringResource(R.string.account), listOf<AccountBalance?>(null) + accounts, accounts.find { it.id == account }, { it?.name ?: none }, false) { account = it?.id }
            val own = funds.filter { it.kind == FundKind.PERSONAL && !it.archived }
            if (!hintOnly && !income && own.isNotEmpty()) Picker(stringResource(R.string.pay_from_fund), listOf<FundBalance?>(null) + own, own.find { it.id == fund }, { it?.name ?: none }, false) { fund = it?.id }
            if (!hintOnly) OutlinedTextField(title, { title = it.take(120) }, label = { Text(stringResource(R.string.rule_title)) }, singleLine = true)
        }
    })
}

/** Says where a filled-in value came from, or why nothing was filled in. */
@Composable
fun WhySuggested(s: RuleSuggestion, fields: Set<RuleField>) {
    val names = fields.mapNotNull { s.by[it] }.distinct().map { ruleName(it) }
    if (names.isNotEmpty()) Text(stringResource(R.string.why_rule, names.joinToString()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    if (s.conflicts.isNotEmpty()) Text(stringResource(R.string.rule_conflict), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}
