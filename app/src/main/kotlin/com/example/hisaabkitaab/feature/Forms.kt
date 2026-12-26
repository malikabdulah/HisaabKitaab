package com.example.hisaabkitaab.feature

import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.Icons
import com.example.hisaabkitaab.core.ui.LocalIsland
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.data.local.AccountBalance
import com.example.hisaabkitaab.data.local.CaptureDraftEntity
import com.example.hisaabkitaab.data.local.CategoryDirection
import com.example.hisaabkitaab.domain.capture.Direction
import com.example.hisaabkitaab.data.local.CategoryEntity
import com.example.hisaabkitaab.data.local.FundBalance
import com.example.hisaabkitaab.data.local.FundKind
import com.example.hisaabkitaab.data.local.RuleEngine
import com.example.hisaabkitaab.data.local.RuleEntity
import com.example.hisaabkitaab.data.local.RuleField
import com.example.hisaabkitaab.data.local.RuleInput
import com.example.hisaabkitaab.data.local.RuleSuggestion
import androidx.compose.ui.Alignment
import com.example.hisaabkitaab.data.repository.AddType
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.data.repository.EditableEntry
import com.example.hisaabkitaab.data.repository.EventLink
import com.example.hisaabkitaab.data.local.EventTotal
import com.example.hisaabkitaab.domain.ledger.AccountKind
import com.example.hisaabkitaab.domain.ledger.LedgerError
import java.time.Instant
import java.time.LocalDate
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

fun Modifier.clickableRow(onClick: () -> Unit) = clickable(role = Role.Button, onClick = onClick)

@Composable fun addTypeLabel(t: AddType) = stringResource(when (t) {
    AddType.EXPENSE -> R.string.expense; AddType.INCOME -> R.string.income; AddType.TRANSFER -> R.string.transfer })

internal fun amountError(r: Money.Reason) = when (r) {
    Money.Reason.EMPTY -> R.string.err_amount_empty; Money.Reason.TOO_PRECISE -> R.string.err_amount_precise
    Money.Reason.TOO_LARGE -> R.string.err_amount_large; Money.Reason.NEGATIVE -> R.string.err_amount_negative; else -> R.string.err_amount_invalid
}
/** Why [text] is not a usable amount, or null when it is. */
@Composable internal fun amountProblem(text: String): String? = (Money.parse(text) as? Money.ParseResult.Invalid)?.let { stringResource(amountError(it.reason)) }
/** The same, for a field that may be left blank. */
@Composable internal fun optionalProblem(text: String): String? = if (text.isBlank()) null else amountProblem(text)

internal fun failure(r: CommandResult) = if (r is CommandResult.Dependent) R.string.err_dependent else when ((r as? CommandResult.Invalid)?.error) {
    LedgerError.EXCEEDS_OUTSTANDING -> R.string.err_exceeds; LedgerError.EXCEEDS_FUND -> R.string.err_exceeds_fund
    LedgerError.SAME_ACCOUNT -> R.string.err_same_account; LedgerError.WRONG_ACCOUNT_KIND -> R.string.err_account_kind
    LedgerError.ARCHIVED_ACCOUNT -> R.string.err_archived; else -> R.string.err_save
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> Picker(label: String, options: List<T>, selected: T?, name: @Composable (T) -> String, error: Boolean, stone: Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.vector.ImageVector>? = null, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }) {
        // A null option is a real choice ("Any", "Not used"), so show its name rather than a blank field.
        @Suppress("UNCHECKED_CAST") val shown = if (selected != null || options.any { it == null }) name(selected as T) else ""
        OutlinedTextField(shown, {}, Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            readOnly = true, label = { Text(label) }, isError = error, singleLine = true, leadingIcon = stone?.let { (color, icon) -> { FieldStone(color, icon) } },
            supportingText = if (error) ({ Text(stringResource(R.string.err_choose)) }) else null,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) })
        ExposedDropdownMenu(open, { open = false }) {
            options.forEach { o -> DropdownMenuItem({ Text(name(o)) }, { onPick(o); open = false }) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(vm: LedgerViewModel, accounts: List<AccountBalance>, categories: List<CategoryEntity>, draft: CaptureDraftEntity?, edit: EditableEntry?, funds: List<FundBalance>, preset: AddPreset?, rules: List<RuleEntity>, events: List<EventTotal>, currentEvent: String?, onMore: (MoreKind) -> Unit, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    var type by rememberSaveable { mutableStateOf(edit?.type ?: preset?.type ?: if (draft?.direction == Direction.CREDIT) AddType.INCOME else AddType.EXPENSE) }
    var amount by rememberSaveable { mutableStateOf((edit?.amountMinor ?: draft?.amountMinor ?: preset?.due?.item?.amountMinor)?.let(Money::toInput).orEmpty()) }
    var chosenTitle by rememberSaveable { mutableStateOf(edit?.title ?: preset?.due?.item?.title) }
    var chosenFrom by rememberSaveable { mutableStateOf(edit?.accountId ?: preset?.due?.item?.accountId) }
    var to by rememberSaveable { mutableStateOf(edit?.toAccountId) }
    var chosenCategory by rememberSaveable { mutableStateOf(edit?.categoryId ?: preset?.due?.item?.categoryId) }
    var notes by rememberSaveable { mutableStateOf(edit?.notes.orEmpty()) }
    var event by rememberSaveable { mutableStateOf(currentEvent) }
    var fee by rememberSaveable { mutableStateOf(edit?.feeMinor?.takeIf { it > 0 }?.let(Money::toInput).orEmpty()) }
    var fundTouched by rememberSaveable { mutableStateOf(edit != null || preset?.fundId != null || preset?.due != null) }
    var chosenFund by rememberSaveable { mutableStateOf(edit?.fundId ?: preset?.fundId) }
    // An existing entry cannot become money held for someone else; that is a different kind of record.
    // Suggestions fill only what the user has not set, and never apply to edits or to a due bill.
    val active = edit == null && preset?.due == null && type != AddType.TRANSFER
    val typedMinor = (Money.parse(amount) as? Money.ParseResult.Ok)?.minor
    val name = draft?.merchant ?: chosenTitle.orEmpty()
    val rule = remember(rules, active, name, type, typedMinor) { if (!active) RuleSuggestion() else RuleEngine.suggest(rules, RuleInput(name, type == AddType.INCOME, typedMinor, draft?.accountHint, draft?.source)) }
    val direction = if (type == AddType.INCOME) CategoryDirection.INCOME else CategoryDirection.EXPENSE
    val ruleCategory = rule[RuleField.CATEGORY]?.takeIf { id -> categories.any { it.id == id && it.direction == direction } }
    val ruleAccount = rule[RuleField.ACCOUNT]?.takeIf { id -> accounts.any { it.id == id && (type != AddType.INCOME || it.kind.isLiquid) } }
    val ruleFund = rule[RuleField.FUND]?.takeIf { type == AddType.EXPENSE }
    val category = chosenCategory ?: ruleCategory
    // A plain new entry starts as the compact panel. Anything that arrives with details of its own opens the full form.
    val plain = edit == null && draft == null && preset?.due == null && preset?.fundId == null
    var details by rememberSaveable { mutableStateOf(!plain) }
    val compact = !details && panelFits()
    val usual by produceState<Pair<String?, List<String>>>(null to emptyList(), type) { value = if (plain) vm.usual(type) else null to emptyList() }
    val usualAccount = accounts.find { it.name == usual.first && type != AddType.TRANSFER && (type != AddType.INCOME || it.kind.isLiquid) }?.id
    val from = chosenFrom ?: ruleAccount ?: accounts.singleOrNull()?.id ?: usualAccount
    val fundId = if (fundTouched) chosenFund else chosenFund ?: ruleFund
    val title = chosenTitle ?: (if (draft != null) rule[RuleField.TITLE] else null) ?: draft?.merchant.orEmpty()
    var rememberCategory by rememberSaveable { mutableStateOf(false) }
    var rememberAccount by rememberSaveable { mutableStateOf(false) }
    val usableFunds = funds.filter { !it.archived && (edit == null || it.kind == FundKind.PERSONAL) }
    val fund = usableFunds.find { it.id == fundId }.takeIf { type != AddType.TRANSFER }
    val held = fund?.kind == FundKind.HELD
    var feeCategory by rememberSaveable { mutableStateOf(edit?.feeCategoryId ?: "fees") }
    var epochDay by rememberSaveable { mutableLongStateOf(edit?.epochDay ?: draft?.epochDay ?: LocalDate.now().toEpochDay()) }
    // One key per sheet, kept through rotation, so repeated taps can only ever post once.
    val key = rememberSaveable { UUID.randomUUID().toString() }
    var tried by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val focus = remember { FocusRequester() }
    val parsed = Money.parse(amount)
    val feeMinor = if (type != AddType.TRANSFER || fee.isBlank()) 0L else (Money.parseSigned(fee) as? Money.ParseResult.Ok)?.minor?.takeIf { it >= 0 }

    val filled = listOf(amount, chosenTitle.orEmpty(), notes, fee, chosenCategory.orEmpty(), chosenFrom.orEmpty(), to.orEmpty(), "$epochDay").joinToString("\u001f")
    val initially = rememberSaveable { filled }
    val submit: () -> Unit = {
        tried = true; error = null
        val a = from; val ok = parsed as? Money.ParseResult.Ok
        if (ok != null && a != null && accounts.any { it.id == a } && feeMinor != null && (if (type == AddType.TRANSFER) to != null else held || category != null)) {
            saving = true
            val now = System.currentTimeMillis()
            val learn = buildList {
                if (rememberCategory && active && !held && category != null && category != ruleCategory) add(RuleEntity(UUID.randomUUID().toString(), RuleEngine.normalize(name), income = type == AddType.INCOME, categoryId = category,
                    title = title.trim().takeIf { draft?.merchant != null && it.isNotEmpty() && it != draft.merchant }, createdAt = now))
                if (rememberAccount && active && draft?.accountHint != null && from != ruleAccount) add(RuleEntity(UUID.randomUUID().toString(), accountHint = draft.accountHint, source = draft.source, accountId = from, createdAt = now))
            }
            vm.save(AddForm(type, ok.minor, a, to, category, title, LocalDate.ofEpochDay(epochDay), key, draft?.id, notes, feeMinor, feeCategory, edit?.id, fund, preset?.due, learn, EventLink(event).takeIf { type == AddType.EXPENSE && !held && (edit != null || event != null) })) { r ->
                saving = false
                if (r is CommandResult.Success) onSaved(r.entryId) else error = failure(r)
            }
        }
    }
    val isle = LocalIsland.current; val land = when (type) { AddType.EXPENSE -> isle.yellow; AddType.INCOME -> isle.land; AddType.TRANSFER -> isle.lilac }
    FormSheet(filled != initially && !saving, onDismiss, land.takeIf { compact }) {
        if (compact) {
            val sources = accounts.filter { type != AddType.INCOME || it.kind.isLiquid }
            AddPanel(type, { type = it; chosenCategory = null }, amount, { amount = it }, (parsed as? Money.ParseResult.Invalid)?.takeIf { tried }?.let { amountError(it.reason) },
                sources, from, { chosenFrom = it; if (to == it) to = null }, to, { to = it }, categories.filter { it.direction == direction }, usual.second, category, { chosenCategory = it },
                epochDay, { epochDay = it }, tried, error, saving, {
                    if (epochDay > LocalDate.now().toEpochDay()) Text(stringResource(R.string.future_date), style = MaterialTheme.typography.bodyMedium)
                    EntryNotes(accounts.find { it.id == from }, if (type == AddType.INCOME) null else typedMinor, epochDay, isle.ink)
                }, onMore, { details = true }, submit)
            return@FormSheet
        }
        LaunchedEffect(Unit) { if (edit == null && draft?.amountMinor == null && preset?.due == null) focus.requestFocus() }
        Column(Modifier.padding(horizontal = PageSide).imePadding()) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
            val invalid = (parsed as? Money.ParseResult.Invalid)?.takeIf { tried }
            PageIsland(land) {
                if (edit != null) Text(stringResource(R.string.edit_transaction), style = MaterialTheme.typography.titleLarge)
                // A due date fixes the type, so it cannot be settled by something unrelated.
                if (preset?.due != null) Text(stringResource(R.string.settles_due, preset.due.item.title, shortDate(preset.due.dueDay)), style = MaterialTheme.typography.titleMedium)
                else IslandTabs(AddType.entries, type, { addTypeLabel(it) }) { type = it; chosenCategory = null }
                AmountEntry(amount, stringResource(R.string.amount), invalid?.reason, Modifier.focusRequester(focus)) { amount = it }
            }
            if (edit == null && preset?.due == null) Row(Modifier.bleed().horizontalScroll(rememberScrollState()).padding(horizontal = PageSide), Arrangement.spacedBy(8.dp)) {
                // For a captured alert, only offer types that fit the direction the money moved.
                MoreKind.entries.filter { draft == null || draft.direction == null || it != MoreKind.PAID_FOR_ME && it.moneyIn == (draft.direction == Direction.CREDIT) }
                    .forEach { k -> SoftChip(stringResource(k.label)) { onMore(k) } }
            }
            Picker(stringResource(when (type) { AddType.EXPENSE -> R.string.paid_from; AddType.INCOME -> R.string.received_in; else -> R.string.from_account }),
                accounts.filter { type != AddType.INCOME || it.kind.isLiquid }, accounts.find { it.id == from }, { it.name }, tried && accounts.none { it.id == from }, accounts.find { it.id == from }.let { a -> (a?.let { accountColor(it.kind, isle) } ?: isle.white) to (a?.let { accountIcon(it.kind) } ?: Icons.Outlined.AccountBalanceWallet) }) { chosenFrom = it.id }
            if (type == AddType.TRANSFER)
                Picker(stringResource(R.string.to_account), accounts.filter { it.id != from }, accounts.find { it.id == to }, { it.name }, tried && to == null, accounts.find { it.id == to }.let { a -> (a?.let { accountColor(it.kind, isle) } ?: isle.white) to (a?.let { accountIcon(it.kind) } ?: Icons.Outlined.AccountBalanceWallet) }) { to = it.id }
            else if (!held) {
                Picker(stringResource(R.string.category), categories.filter { it.direction == direction }, categories.find { it.id == category }, { it.name }, tried && category == null, (if (type == AddType.INCOME) isle.land else isle.coral) to Icons.Outlined.Category) { chosenCategory = it.id }
            }
            OutlinedTextField(title, { chosenTitle = it.take(120) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.title_optional)) }, leadingIcon = { FieldStone(isle.white, Icons.Outlined.Edit) }, singleLine = true)
            if (type != AddType.TRANSFER && usableFunds.isNotEmpty()) {
                val none = stringResource(R.string.no_fund)
                Picker(stringResource(if (type == AddType.INCOME) R.string.put_in_fund else R.string.pay_from_fund), listOf<FundBalance?>(null) + usableFunds, fund, { it?.name ?: none }, false, isle.land to Icons.Outlined.Savings) { chosenFund = it?.id; fundTouched = true }
                if (fund != null) Text(stringResource(if (held) (if (type == AddType.INCOME) R.string.held_in_help else R.string.held_out_help) else R.string.in_this_fund, money(fund.balanceMinor)), style = MaterialTheme.typography.bodyMedium)
            }
            val used = buildSet { if (chosenCategory == null && ruleCategory != null) add(RuleField.CATEGORY); if (chosenFrom == null && ruleAccount != null) add(RuleField.ACCOUNT)
                if (!fundTouched && ruleFund != null && fund != null) add(RuleField.FUND); if (draft != null && chosenTitle == null && rule[RuleField.TITLE] != null) add(RuleField.TITLE) }
            WhySuggested(rule, used)
            val learnable = RuleEngine.normalize(name).isNotEmpty()
            if (active && !held && learnable && category != null && category != ruleCategory) Row(Modifier.fillMaxWidth().clickableRow { rememberCategory = !rememberCategory }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(rememberCategory, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.remember_category, categories.find { it.id == category }?.name.orEmpty(), name.trim())) }
            if (active && draft?.accountHint != null && from != null && from != ruleAccount) Row(Modifier.fillMaxWidth().clickableRow { rememberAccount = !rememberAccount }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(rememberAccount, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.remember_account, accounts.find { it.id == from }?.name.orEmpty(), draft.accountHint)) }
            if (type == AddType.TRANSFER) {
                OutlinedTextField(fee, { fee = it.take(24) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.fee_optional)) }, leadingIcon = { FieldStone(isle.peach, Icons.Outlined.Percent) }, prefix = { Text("Rs. ") }, singleLine = true,
                    isError = feeMinor == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), supportingText = if (feeMinor == null) ({ Text(optionalProblem(fee) ?: stringResource(R.string.err_amount_invalid)) }) else null)
                if (feeMinor != null && feeMinor > 0) Picker(stringResource(R.string.fee_category), categories.filter { it.direction == CategoryDirection.EXPENSE }, categories.find { it.id == feeCategory }, { it.name }, false) { feeCategory = it.id }
            }
            if (type == AddType.EXPENSE && !held) EventPick(events, event) { event = it }
            OutlinedTextField(notes, { notes = it.take(2000) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.notes_optional)) }, leadingIcon = { FieldStone(isle.white, Icons.AutoMirrored.Outlined.Notes) }, maxLines = 4)
            if (epochDay > LocalDate.now().toEpochDay()) Text(stringResource(R.string.future_date), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val source = accounts.find { it.id == from }
            // Editing gives back what this entry already took from the account.
            val returned = if (edit != null && edit.accountId == from && edit.type != AddType.INCOME) edit.amountMinor + edit.feeMinor else 0L
            EntryNotes(source, if (type == AddType.INCOME) null else typedMinor?.let { it + (feeMinor ?: 0) - returned }, epochDay)
            DateButton(stringResource(R.string.date_value, shortDate(epochDay)), epochDay) { epochDay = it }
        }
            // Pinned below the scrolling fields so Save stays reachable above the keyboard.
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Button(submit, Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 52.dp), enabled = !saving) { Text(stringResource(R.string.save), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
fun AccountForm(vm: LedgerViewModel, onSaved: () -> Unit, modifier: Modifier = Modifier) {
    val cash = stringResource(R.string.kind_cash)
    var kind by rememberSaveable { mutableStateOf(AccountKind.CASH) }
    val overview by vm.overview.collectAsStateWithLifecycle()
    val existing = overview?.accounts.orEmpty().map { it.name }
    var name by rememberSaveable { mutableStateOf(if (existing.any { it.equals(cash, true) }) "" else cash) }
    val taken = existing.any { it.equals(name.trim(), true) }
    var opening by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    // A bank account can be overdrawn and a card can be in credit; cash and wallets cannot go below zero.
    val signed = kind == AccountKind.BANK || kind == AccountKind.CREDIT_CARD
    val parsed = if (opening.isBlank()) Money.ParseResult.Ok(0) else Money.parseSigned(opening).let { if (!signed && it is Money.ParseResult.Ok && it.minor < 0) Money.ParseResult.Invalid(Money.Reason.NEGATIVE) else it }
    Column(modifier, Arrangement.spacedBy(12.dp)) {
        Picker(stringResource(R.string.account_type), AccountKind.entries.filter { it.isUserAccount }, kind, { kindLabel(it) }, false) { if (name == cash) name = ""; kind = it }
        OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.account_name)) }, singleLine = true,
            isError = tried && name.isBlank() || taken && !saving, supportingText = if (taken && !saving) ({ Text(stringResource(R.string.name_taken)) }) else if (tried && name.isBlank()) ({ Text(stringResource(R.string.err_name)) }) else null)
        val bad = (parsed as? Money.ParseResult.Invalid)?.takeIf { tried }
        OutlinedTextField(opening, { opening = it.take(24) }, Modifier.fillMaxWidth(), prefix = { Text("Rs. ") }, singleLine = true, isError = bad != null,
            label = { Text(stringResource(if (kind == AccountKind.CREDIT_CARD) R.string.amount_owed_now else R.string.balance_now)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), supportingText = { Text(stringResource(bad?.let { amountError(it.reason) } ?: if (kind == AccountKind.BANK) R.string.opening_help_bank else R.string.opening_help)) })
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        Button({
            tried = true; error = null
            val minor = (parsed as? Money.ParseResult.Ok)?.minor
            if (minor != null && name.isNotBlank() && !taken) {
                saving = true
                vm.createAccount(name, kind, minor) { saving = false; if (it is CommandResult.Success) onSaved() else error = failure(it) }
            }
        }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !saving) { Text(stringResource(R.string.add_account)) }
    }
}
