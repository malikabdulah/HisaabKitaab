package com.example.hisaabkitaab.feature

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.LedgerServices
import com.example.hisaabkitaab.core.security.BackupCrypto
import com.example.hisaabkitaab.core.security.BackupException
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.CategoryDirection
import com.example.hisaabkitaab.data.local.CategoryEntity
import com.example.hisaabkitaab.data.local.RuleEngine
import com.example.hisaabkitaab.data.local.RuleEntity
import com.example.hisaabkitaab.data.local.RuleField
import com.example.hisaabkitaab.data.local.RuleInput
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.EntryCommand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

data class Message(val text: Int, val arg: Int? = null)
data class CsvFile(val header: List<String>, val rows: List<List<String>>, val mapping: ColumnMapping?)
data class ImportDone(val batchId: String, val added: Int, val present: Int, val invalid: Int, val adjusted: Boolean = false)

/** File operations. Work runs in viewModelScope so it survives rotation. */
class DataViewModel(private val services: LedgerServices, private val resolver: ContentResolver, private val onBackedUp: () -> Unit = {}) : ViewModel() {
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<Message?>(null)
    val csv = MutableStateFlow<CsvFile?>(null)
    val imported = MutableStateFlow<ImportDone?>(null)
    val pendingRestore = MutableStateFlow<BackupContents?>(null)
    /** Held only between the passphrase dialog and the file picker result, then cleared. */
    var passphrase: CharArray? = null

    private fun work(block: suspend () -> Message?) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            message.value = try { withContext(Dispatchers.IO) { block() } }
                catch (e: CancellationException) { throw e }
                catch (e: BackupException) { Message(if (e.reason == BackupException.Reason.WRONG_PASSPHRASE_OR_DAMAGED) R.string.err_backup_wrong else R.string.err_backup_type) }
                catch (e: InvalidBackupContents) { Message(R.string.err_backup_type) }
                catch (e: CsvException) { Message(R.string.err_csv) }
                catch (e: IOException) { Message(R.string.err_file) }
                catch (e: SecurityException) { Message(R.string.err_file) }
                catch (e: android.database.SQLException) { Message(R.string.err_save) }
                finally { busy.value = false }
        }
    }

    private fun write(uri: Uri, bytes: ByteArray) =
        (resolver.openOutputStream(uri, "wt") ?: throw IOException()).use { it.write(bytes) }

    fun export(uri: Uri) = work { write(uri, services.files.exportCsv().toByteArray()); Message(R.string.msg_exported) }

    fun backup(uri: Uri) = work {
        val pass = passphrase ?: throw IOException()
        try {
            write(uri, services.files.backup(pass))
            // Opened again from where it was saved. A backup that cannot be read is worse than none, so it is not counted as one.
            val back = (resolver.openInputStream(uri) ?: throw IOException()).use { it.readBytes() }
            val whole = try { services.files.read(back, pass).entries.size == services.db.data().allEntries().size } catch (e: BackupException) { false } catch (e: InvalidBackupContents) { false }
            if (!whole) return@work Message(R.string.backup_unreadable)
        } finally { pass.fill('\u0000'); passphrase = null }
        onBackedUp()
        Message(R.string.msg_backed_up)
    }

    fun openBackup(uri: Uri) = work {
        val pass = passphrase ?: throw IOException()
        try {
            val limit = BackupCrypto.MAX_SIZE + 1024
            val data = (resolver.openInputStream(uri) ?: throw IOException()).use { input ->
                val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(65_536)
                while (true) { val n = input.read(buffer); if (n < 0) break
                    if (out.size() + n > limit) throw BackupException(BackupException.Reason.TOO_LARGE); out.write(buffer, 0, n) }
                out.toByteArray()
            }
            pendingRestore.value = services.files.read(data, pass)
        } finally { pass.fill('\u0000'); passphrase = null }
        null
    }

    fun confirmRestore() = work {
        val c = pendingRestore.value ?: return@work null
        services.files.restore(c); pendingRestore.value = null
        Message(R.string.msg_restored)
    }

    val statement = MutableStateFlow<StatementFile?>(null)
    private var listFile: CsvFile? = null
    /** The same file, read as a plain list of expenses or income. */
    fun asList() { csv.value = listFile; statement.value = null }

    fun openCsv(uri: Uri) = work {
        val bytes = (resolver.openInputStream(uri) ?: throw IOException()).buffered()
        // A PDF or a spreadsheet would be read as nonsense, so it is named instead.
        bytes.mark(8); val start = ByteArray(4).also { bytes.read(it) }; bytes.reset()
        if (String(start, Charsets.ISO_8859_1).let { it == "%PDF" || it.startsWith("PK") || it.startsWith("\u00D0\u00CF") }) return@work Message(R.string.err_not_csv)
        val all = bytes.reader().use { Csv.read(it) }
        val found = StatementPlanner.detect(all)
        if (all.size < 2) Message(R.string.err_csv_empty)
        else if (found != null) { imported.value = null; listFile = CsvFile(all.first(), all.drop(1), ImportPlanner.suggest(all.first())); statement.value = found; null }
        else { imported.value = null; csv.value = CsvFile(all.first(), all.drop(1), ImportPlanner.suggest(all.first())); null }
    }

    val rules = services.db.rules().rules().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** Rules only fill rows whose own category is blank. */
    fun ruleCategory(rules: List<RuleEntity>, r: PlannedRow, type: AddType, categories: List<CategoryEntity>): String? =
        RuleEngine.suggest(rules, RuleInput(r.title, type == AddType.INCOME, r.amountMinor))[RuleField.CATEGORY]
            ?.takeIf { id -> categories.any { it.id == id && (it.direction == CategoryDirection.INCOME) == (type == AddType.INCOME) } }

    /** [accounts] maps a payment label to an account ID; the null label is the default. */
    fun import(plan: ImportPlan, type: AddType, accounts: Map<String?, String>) = work {
        val direction = if (type == AddType.INCOME) CategoryDirection.INCOME else CategoryDirection.EXPENSE
        val existing = services.db.ledger().categories().first().filter { it.direction == direction }.associate { it.name.lowercase() to it.id }.toMutableMap()
        val created = ArrayList<CategoryEntity>()
        val saved = services.db.rules().all(); val known = services.db.ledger().categories().first()
        val other = if (direction == CategoryDirection.INCOME) "income.other" else "other"
        val entries = plan.valid.map { r ->
            val account = accounts[r.account]?.let { services.ledger.account(it) } ?: return@work Message(R.string.import_failed)
            val category = r.category?.let { name -> existing.getOrPut(name.lowercase()) {
                UUID.randomUUID().toString().also { created += CategoryEntity(it, name, direction, displayOrder = 1000) } } } ?: ruleCategory(saved, r, type, known) ?: other
            ImportEntry(r.stableKey, if (type == AddType.INCOME) EntryCommand.Income(account, r.amountMinor, category)
                else EntryCommand.Expense(account, r.amountMinor, category), EntryDetails(r.date, r.title, r.notes))
        }
        when (val o = services.ledger.import(entries, created, UUID.randomUUID().toString())) {
            is ImportOutcome.Done -> { csv.value = null; imported.value = ImportDone(o.batchId, o.added, o.alreadyPresent, plan.invalid.size); null }
            is ImportOutcome.Failed -> Message(R.string.import_failed)
        }
    }

    suspend fun checkStatement(p: StatementPlan, account: String?): StatementCheck = withContext(Dispatchers.IO) {
        if (account == null) return@withContext StatementCheck(emptyMap(), emptySet(), 0)
        val first = p.rows.minOf { it.date }.toEpochDay(); val last = p.rows.maxOf { it.date }.toEpochDay()
        val before = p.rows.map { "import:" + it.stableKey }.chunked(500).flatMap { services.db.data().keysPresent(it) }.map { it.removePrefix("import:") }
            .filter { k -> services.db.ledger().entryByKey("import:$k")?.let { services.db.data().hasEffectiveVersion(it.logicalEventId) } == true }.toSet()
        val own = before.mapNotNull { services.db.ledger().entryByKey("import:$it")?.id }.toSet()
        val known = services.db.data().postingsOf(account, first - 2, last + 2).filter { it.entryId !in own }
        StatementCheck(StatementPlanner.alreadyThere(p.rows.filter { it.stableKey !in before }, known), before, services.db.manage().balanceAsOf(account, last))
    }

    /** Adds the new rows, then makes the closing balance true with one adjustment before the first of them. Undo takes back all of it. */
    fun importStatement(p: StatementPlan, rows: List<StatementRow>, account: String, name: String, adjust: Long?) = work {
        val id = account.ifEmpty { (services.ledger.createAccount(name, com.example.hisaabkitaab.domain.ledger.AccountKind.BANK, 0, p.rows.minOf { it.date }) as? CommandResult.Success)?.entryId ?: return@work Message(R.string.import_failed) }
        val own = services.ledger.account(id) ?: return@work Message(R.string.import_failed)
        val rules = services.db.rules().all(); val known = services.db.ledger().categories().first()
        val first = p.rows.minOf { it.date }; val last = p.rows.maxOf { it.date }
        val entries = rows.map { r ->
            val income = r.signedMinor > 0; val amount = Math.abs(r.signedMinor)
            val category = RuleEngine.suggest(rules, RuleInput(r.title, income, amount))[RuleField.CATEGORY]?.takeIf { c -> known.any { it.id == c && (it.direction == CategoryDirection.INCOME) == income } } ?: if (income) "income.other" else "other"
            ImportEntry(r.stableKey, if (income) EntryCommand.Income(own, amount, category) else EntryCommand.Expense(own, amount, category), EntryDetails(r.date, r.title))
        } + listOfNotNull(adjust?.let { ImportEntry("balance:$id:$first:$last:${p.closing}", EntryCommand.Adjustment(own, it, "Statement balance"), EntryDetails(first.minusDays(1), notes = "Statement balance")) })
        when (val o = services.ledger.import(entries, emptyList(), UUID.randomUUID().toString())) {
            is ImportOutcome.Done -> { p.closing?.let { services.ledger.reconcile(own, last, it, null, "statement:" + UUID.randomUUID()) }
                statement.value = null; imported.value = ImportDone(o.batchId, o.added - (if (adjust != null) 1 else 0).coerceAtMost(o.added), p.rows.size - rows.size, p.problems.count { it.second != StatementProblem.BALANCE }, adjust != null); null }
            is ImportOutcome.Failed -> Message(R.string.import_failed)
        }
    }

    fun undoImport(id: String) = work { val n = services.ledger.undoImport(id); imported.value = null; Message(R.string.msg_undone, n) }
}
