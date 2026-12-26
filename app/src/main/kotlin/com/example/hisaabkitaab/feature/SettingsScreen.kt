package com.example.hisaabkitaab.feature

import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.outlined.*
import com.example.hisaabkitaab.core.ui.Stone
import com.example.hisaabkitaab.core.ui.LocalIsland
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.AppLock
import com.example.hisaabkitaab.app.ThemeMode
import com.example.hisaabkitaab.app.UiPrefs
import com.example.hisaabkitaab.data.importexport.ColumnMapping
import com.example.hisaabkitaab.data.repository.AddType
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.core.security.BackupCrypto
import com.example.hisaabkitaab.data.importexport.DateStyle
import com.example.hisaabkitaab.data.importexport.ImportPlanner
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.platform.notifications.CaptureSettings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun LockScreen(unlock: () -> Unit) = Surface(Modifier.fillMaxSize()) {
    val c = LocalIsland.current
    Column(Modifier.safeDrawingPadding().padding(horizontal = PageSide), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Stone(c.land, Icons.Outlined.Lock, 112.dp, c.ink)
        Text(stringResource(R.string.locked_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        MainButton(stringResource(R.string.unlock), onClick = unlock)
        LaunchedEffect(Unit) { unlock() }
    }
}

@Composable
internal fun SettingRow(title: Int, help: Int, enabled: Boolean = true, trailing: @Composable (() -> Unit)? = null, onClick: () -> Unit) {
    val (color, icon) = settingStone(title); val quiet = if (enabled) 1f else .5f
    Row(Modifier.fillMaxWidth().then(if (enabled) Modifier.clickableRow(onClick) else Modifier).heightIn(min = 64.dp).padding(horizontal = PageSide, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Stone(color.copy(alpha = quiet), icon, 46.dp, LocalIsland.current.ink)
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = LocalContentColor.current.copy(alpha = if (enabled) 1f else .7f))
            Text(stringResource(help), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

/** Colour follows what a setting is about: privacy, your records, alerts, or files. Deleting stands apart in coral. */
@Composable
private fun settingStone(title: Int): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.vector.ImageVector> { val c = LocalIsland.current; return when (title) {
    R.string.hide_amounts -> c.blue to Icons.Outlined.VisibilityOff; R.string.widget_amounts -> c.blue to Icons.Outlined.Widgets; R.string.app_lock -> c.blue to Icons.Outlined.Lock
    R.string.categories -> c.yellow to Icons.Outlined.Category; R.string.regular -> c.yellow to Icons.Outlined.EventRepeat; R.string.rules -> c.yellow to Icons.Outlined.AutoFixHigh
    R.string.import_csv -> c.white to Icons.Outlined.FileOpen; R.string.export_csv -> c.white to Icons.Outlined.TableView; R.string.backup -> c.white to Icons.Outlined.Backup; R.string.restore -> c.white to Icons.Outlined.SettingsBackupRestore
    R.string.delete_all -> c.coral to Icons.Outlined.DeleteForever
    R.string.capture_apps -> c.lilac to Icons.Outlined.Apps; R.string.capture_senders -> c.lilac to Icons.Outlined.Sms; R.string.capture_access -> c.lilac to Icons.Outlined.Key
    else -> c.lilac to Icons.Outlined.Notifications
} }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: DataViewModel, lock: AppLock, capture: CaptureSettings, prefs: UiPrefs, accounts: List<AccountBalance>, categories: List<CategoryEntity>, onCategories: () -> Unit, onRegular: () -> Unit, onRules: () -> Unit, onDeleteAll: () -> Unit, back: () -> Unit) {
    val activity = LocalActivity.current as FragmentActivity
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val csv by vm.csv.collectAsStateWithLifecycle()
    val imported by vm.imported.collectAsStateWithLifecycle()
    val restore by vm.pendingRestore.collectAsStateWithLifecycle()
    val locked by lock.enabled.collectAsStateWithLifecycle()
    var passphraseFor by remember { mutableStateOf<Boolean?>(null) } // true = create, false = open
    var deleting by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val res = LocalResources.current
    val export = rememberLauncherForActivityResult(CreateDocument("text/csv")) { it?.let(vm::export) }
    val backup = rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { it?.let(vm::backup) }
    val openBackup = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::openBackup) }
    val openCsv = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::openCsv) }
    fun protect(action: () -> Unit) = if (locked) lock.authenticate(activity, action) else action()
    val leave = { if (csv != null) vm.csv.value = null else back() }
    BackHandler(onBack = leave)
    LaunchedEffect(message) { message?.let { m ->
        snack.showSnackbar(if (m.arg != null) res.getString(m.text, m.arg) else res.getString(m.text)); vm.message.value = null } }

    Scaffold(topBar = { TopAppBar({ Text(csv?.let { stringResource(R.string.import_title, it.rows.size) } ?: stringResource(R.string.settings)) },
        navigationIcon = { IconButton(leave, Modifier.padding(start = 8.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } }) }, snackbarHost = { SnackbarHost(snack) }) { inner ->
        Column(Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val file = csv
            if (file != null) { ImportForm(vm, file, accounts, categories, busy); return@Column }
            imported?.let { r ->
                Card(Modifier.fillMaxWidth().padding(horizontal = PageSide, vertical = 12.dp)) { Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.import_done, r.added, r.present, r.invalid))
                    if (r.added > 0) TextButton({ vm.undoImport(r.batchId) }, enabled = !busy) { Text(stringResource(R.string.import_undo)) }
                } }
            }
            Column(Modifier.padding(horizontal = PageSide), Arrangement.spacedBy(12.dp)) {
                val theme by prefs.theme.collectAsStateWithLifecycle()
                val startDay by prefs.startDay.collectAsStateWithLifecycle()
                SectionTitle(stringResource(R.string.preferences))
                Picker(stringResource(R.string.appearance), ThemeMode.entries, theme, { stringResource(when (it) { ThemeMode.SYSTEM -> R.string.theme_system; ThemeMode.LIGHT -> R.string.theme_light; ThemeMode.DARK -> R.string.theme_dark }) }, false) { prefs.setTheme(it) }
                val style by prefs.darkStyle.collectAsStateWithLifecycle()
                Picker(stringResource(R.string.dark_colours), com.example.hisaabkitaab.core.ui.DarkStyle.entries, style, { stringResource(it.label) }, false) { prefs.setDarkStyle(it) }
                Picker(stringResource(R.string.month_starts), (1..28).toList(), startDay, { it.toString() }, false) { prefs.setStartDay(it) }
            }
            val hidden by prefs.hideAmounts.collectAsStateWithLifecycle()
            SettingRow(R.string.hide_amounts, R.string.hide_amounts_help, trailing = { Switch(hidden, null) }) { prefs.setHideAmounts(!hidden) }
            val widget by prefs.widgetAmounts.collectAsStateWithLifecycle()
            SettingRow(R.string.widget_amounts, R.string.widget_amounts_help, trailing = { Switch(widget, null) }) { prefs.setWidgetAmounts(!widget) }
            SettingRow(R.string.categories, R.string.categories_help, onClick = onCategories)
            SettingRow(R.string.regular, R.string.regular_help, onClick = onRegular)
            SettingRow(R.string.rules, R.string.rules_help, onClick = onRules)
            Box(Modifier.padding(horizontal = PageSide)) { SectionTitle(stringResource(R.string.privacy)) }
            val canLock = remember { lock.available() } || locked
            SettingRow(R.string.app_lock, if (canLock) R.string.app_lock_help else R.string.app_lock_unavailable, canLock,
                { Switch(locked, null, enabled = canLock) }) { lock.setEnabled(activity, !locked) }
            if (com.example.hisaabkitaab.BuildConfig.CAPTURE) {
                Box(Modifier.padding(horizontal = PageSide)) { SectionTitle(stringResource(R.string.capture_section)) }
                CaptureSection(capture)
            }
            Box(Modifier.padding(horizontal = PageSide)) { SectionTitle(stringResource(R.string.your_data)) }
            SettingRow(R.string.import_csv, if (accounts.isEmpty()) R.string.needs_account else R.string.import_help, !busy && accounts.isNotEmpty()) { openCsv.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel")) }
            SettingRow(R.string.export_csv, R.string.export_help, !busy) { protect { export.launch("hisaab-kitaab-${LocalDate.now()}.csv") } }
            SettingRow(R.string.backup, R.string.backup_help, !busy) { protect { passphraseFor = true } }
            SettingRow(R.string.restore, R.string.restore_help, !busy) { protect { passphraseFor = false } }
            SettingRow(R.string.delete_all, R.string.delete_help, !busy) { protect { deleting = true } }
        }
    }
    passphraseFor?.let { create ->
        PassphraseDialog(create, { passphraseFor = null }) {
            vm.passphrase = it; passphraseFor = null
            if (create) backup.launch("hisaab-kitaab-${LocalDate.now()}.hkbk") else openBackup.launch(arrayOf("*/*"))
        }
    }
    restore?.let { c ->
        AlertDialog({ vm.pendingRestore.value = null }, { TextButton({ vm.confirmRestore() }, enabled = !busy) { Text(stringResource(R.string.replace)) } },
            dismissButton = { TextButton({ vm.pendingRestore.value = null }) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.restore)) },
            text = { val reversed = c.entries.mapNotNull { it.reversesId }.toSet()
                Text(stringResource(R.string.restore_confirm, Instant.ofEpochMilli(c.createdAt).atZone(ZoneId.systemDefault()).toLocalDate().toString(),
                    c.accounts.count { it.kind.isUserAccount }, c.entries.count { it.reversesId == null && it.id !in reversed })) })
    }
    if (deleting) {
        var typed by remember { mutableStateOf("") }
        AlertDialog({ deleting = false }, { TextButton({ deleting = false; onDeleteAll() }, enabled = typed == "DELETE") { Text(stringResource(R.string.delete_all)) } },
            dismissButton = { TextButton({ deleting = false }) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.delete_all)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(stringResource(R.string.delete_help)); Text(stringResource(R.string.delete_confirm))
                OutlinedTextField(typed, { typed = it }, singleLine = true) } })
    }
}

@Composable
private fun PassphraseDialog(create: Boolean, close: () -> Unit, done: (CharArray) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    val error = when { create && a.length < BackupCrypto.MIN_PASSPHRASE -> R.string.err_passphrase_short; create && a != b -> R.string.err_passphrase_match; else -> null }
    val keyboard = KeyboardOptions(keyboardType = KeyboardType.Password)
    AlertDialog(close, { TextButton({ tried = true; if (error == null && a.isNotEmpty()) done(a.toCharArray()) }) { Text(stringResource(R.string.continue_label)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(if (create) R.string.backup else R.string.restore)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(a, { a = it }, label = { Text(stringResource(R.string.passphrase)) }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = keyboard, singleLine = true)
            if (create) OutlinedTextField(b, { b = it }, label = { Text(stringResource(R.string.passphrase_again)) }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = keyboard, singleLine = true)
            if (tried && error != null) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
            if (create) Text(stringResource(R.string.passphrase_note), style = MaterialTheme.typography.bodySmall)
        } })
}

@Composable
private fun ImportForm(vm: DataViewModel, file: CsvFile, accounts: List<AccountBalance>, categories: List<CategoryEntity>, busy: Boolean) {
    var type by remember(file) { mutableStateOf(AddType.EXPENSE) }
    val m = file.mapping
    var amountCol by remember(file) { mutableStateOf(m?.amount) }
    var dateCol by remember(file) { mutableStateOf(m?.date) }
    var titleCol by remember(file) { mutableStateOf(m?.title) }
    var categoryCol by remember(file) { mutableStateOf(m?.category) }
    var accountCol by remember(file) { mutableStateOf(m?.account) }
    var notesCol by remember(file) { mutableStateOf(m?.notes) }
    var showColumns by remember(file) { mutableStateOf(m == null) }
    val styles = remember(file, dateCol) { dateCol?.let { ImportPlanner.dateStyles(file.rows, it) }.orEmpty() }
    var style by remember(file, dateCol) { mutableStateOf(styles.singleOrNull()) }
    val a = amountCol; val d = dateCol
    val mapping = if (a != null && d != null) ColumnMapping(a, d, titleCol, categoryCol, accountCol, notesCol) else null
    val chosen = remember(file) { mutableStateMapOf<String?, String>() }
    val plan = remember(file, type, style, mapping) { mapping?.let { map -> style?.let { ImportPlanner.plan(file.rows, map, it, type.name) } } }
    val usable = accounts.filter { type != AddType.INCOME || it.kind.isLiquid }
    Column(Modifier.padding(horizontal = PageSide, vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.import_as))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(type == AddType.EXPENSE, { type = AddType.EXPENSE }, { Text(stringResource(R.string.import_expenses)) })
            FilterChip(type == AddType.INCOME, { type = AddType.INCOME; chosen.clear() }, { Text(stringResource(R.string.import_income)) })
        }
        TextButton({ showColumns = !showColumns }) { Text(stringResource(if (showColumns) R.string.hide_columns else R.string.choose_columns)) }
        if (showColumns) {
            val none = stringResource(R.string.not_used)
            val columns = file.header.indices.toList()
            val name: @Composable (Int?) -> String = { i -> if (i == null) none else file.header[i].ifBlank { "${i + 1}" } }
            Text(stringResource(R.string.columns_help), style = MaterialTheme.typography.bodySmall)
            Picker(stringResource(R.string.amount), columns, amountCol, { name(it) }, amountCol == null) { amountCol = it }
            Picker(stringResource(R.string.date), columns, dateCol, { name(it) }, dateCol == null) { dateCol = it }
            Picker(stringResource(R.string.column_title), listOf<Int?>(null) + columns, titleCol, name, false) { titleCol = it }
            Picker(stringResource(R.string.category), listOf<Int?>(null) + columns, categoryCol, name, false) { categoryCol = it }
            Picker(stringResource(R.string.account), listOf<Int?>(null) + columns, accountCol, name, false) { accountCol = it; chosen.clear() }
            Picker(stringResource(R.string.notes), listOf<Int?>(null) + columns, notesCol, name, false) { notesCol = it }
        }
        if (d != null && styles.isEmpty()) Text(stringResource(R.string.date_none), color = MaterialTheme.colorScheme.error)
        if (d != null && styles.size > 1) {
            Text(stringResource(R.string.date_ambiguous, file.rows.firstNotNullOf { it.getOrNull(d)?.takeIf(String::isNotBlank) }))
            Picker(stringResource(R.string.date_format), styles, style, { stringResource(when (it) { DateStyle.ISO -> R.string.style_iso
                DateStyle.LONG -> R.string.style_long; DateStyle.DAY_FIRST -> R.string.style_day; DateStyle.MONTH_FIRST -> R.string.style_month }) }, false) { style = it }
        }
        if (plan == null) return@Column
        val labels = plan.valid.map { it.account }.distinct()
        labels.forEach { label -> Picker(label?.let { stringResource(R.string.account_for, it) } ?: stringResource(R.string.default_account), usable, usable.find { it.id == chosen[label] }, { it.name }, false) { chosen[label] = it.id } }
        if (plan.valid.isNotEmpty()) {
            Text(stringResource(R.string.import_preview, plan.valid.size, formatPkr(plan.valid.sumOf { it.amountMinor }), plan.valid.minOf { it.date }.toString(), plan.valid.maxOf { it.date }.toString()), style = MaterialTheme.typography.titleMedium)
            plan.valid.take(5).forEach { Text("${it.date}  ${it.title}  ${formatPkr(it.amountMinor)}", style = MaterialTheme.typography.bodyMedium) }
        }
        if (plan.invalid.isNotEmpty()) Text(stringResource(R.string.import_invalid, plan.invalid.size, plan.invalid.take(10).joinToString { it.first.toString() } + if (plan.invalid.size > 10) "…" else ""), color = MaterialTheme.colorScheme.error)
        val direction = if (type == AddType.INCOME) CategoryDirection.INCOME else CategoryDirection.EXPENSE
        val known = categories.filter { it.direction == direction }.map { it.name.lowercase() }.toSet()
        val fresh = plan.valid.mapNotNull { it.category }.distinctBy { it.lowercase() }.filter { it.lowercase() !in known }
        if (fresh.isNotEmpty()) Text(stringResource(R.string.import_new_categories, fresh.joinToString()))
        val rules by vm.rules.collectAsStateWithLifecycle()
        val blank = plan.valid.filter { it.category == null }
        val byRule = blank.count { vm.ruleCategory(rules, it, type, categories) != null }
        if (byRule > 0) Text(pluralStringResource(R.plurals.import_by_rule, byRule, byRule))
        if (blank.size > byRule) Text(stringResource(R.string.import_no_category))
        Text(stringResource(R.string.import_balance_note), style = MaterialTheme.typography.bodySmall)
        Button({ vm.import(plan, type, chosen.toMap()) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy && plan.valid.isNotEmpty() && labels.all { it in chosen }) { Text(stringResource(R.string.import_now)) }
    }
}
