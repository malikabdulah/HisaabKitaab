package com.example.hisaabkitaab.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.data.local.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetRow(b: BudgetProgress, onClick: () -> Unit) {
    val left = b.limitMinor - b.spentMinor; val c = MaterialTheme.colorScheme; val tone = if (left < 0) c.error else c.onSurfaceVariant
    Column(Modifier.fillMaxWidth().clickableRow(onClick).padding(vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
        Text(b.name ?: stringResource(R.string.overall_spending), style = MaterialTheme.typography.bodyLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        Meter(b.spentMinor.toFloat() / b.limitMinor, if (left < 0) c.error else chartColors().spending)
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(stringResource(R.string.budget_progress, money(b.spentMinor), money(b.limitMinor)), style = MaterialTheme.typography.bodyMedium.merge(Tabular), color = c.onSurfaceVariant)
            Text(stringResource(if (left < 0) R.string.budget_over else R.string.budget_left, money(Math.abs(left))), style = MaterialTheme.typography.bodyMedium.merge(Tabular), color = tone, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        }
    }
}

@Composable
fun BudgetDialog(vm: LedgerViewModel, categories: List<CategoryEntity>, current: BudgetProgress?, close: () -> Unit) {
    var scope by remember { mutableStateOf(current?.scope ?: BudgetEntity.OVERALL) }
    var limit by remember { mutableStateOf(current?.let { java.math.BigDecimal.valueOf(it.limitMinor, 2).stripTrailingZeros().toPlainString() }.orEmpty()) }
    var tried by remember { mutableStateOf(false) }
    val parsed = Money.parse(limit)
    val overall = stringResource(R.string.overall_spending)
    val options = listOf(BudgetEntity.OVERALL) + categories.filter { it.direction == CategoryDirection.EXPENSE }.map { it.id }
    AlertDialog(close, {
        TextButton({ tried = true; (parsed as? Money.ParseResult.Ok)?.let { vm.setBudget(scope, it.minor); close() } }) { Text(stringResource(R.string.save)) }
    }, dismissButton = {
        if (current != null) TextButton({ vm.removeBudget(current.scope); close() }) { Text(stringResource(R.string.remove)) }
        TextButton(close) { Text(stringResource(R.string.cancel)) }
    }, title = { Text(stringResource(R.string.set_budget)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (current == null) Picker(stringResource(R.string.budget_for), options, scope, { id -> categories.find { it.id == id }?.name ?: overall }, false) { scope = it }
            else Text(current.name ?: overall)
            val bad = (parsed as? Money.ParseResult.Invalid)?.takeIf { tried }
            OutlinedTextField(limit, { limit = it.take(24) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.monthly_limit)) }, prefix = { Text("Rs. ") }, singleLine = true,
                isError = bad != null, supportingText = bad?.let { { Text(stringResource(amountError(it.reason))) } }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Text(stringResource(R.string.budget_note), style = MaterialTheme.typography.bodySmall)
        }
    })
}
