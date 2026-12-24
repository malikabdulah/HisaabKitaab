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
data class ImportDone(val batchId: String, val added: Int, val present: Int, val invalid: Int)

/** File operations. Work runs in viewModelScope so it survives rotation. */
class DataViewModel(private val services: LedgerServices, private val resolver: ContentResolver) : ViewModel() {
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
        try { write(uri, services.files.backup(pass)) } finally { pass.fill('\u0000'); passphrase = null }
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

    fun openCsv(uri: Uri) = work {
        val all = (resolver.openInputStream(uri) ?: throw IOException()).reader().use { Csv.read(it) }
        if (all.size < 2) Message(R.string.err_csv_empty)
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

    fun undoImport(id: String) = work { val n = services.ledger.undoImport(id); imported.value = null; Message(R.string.msg_undone, n) }
}
