package com.example.hisaabkitaab

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.core.security.BackupCrypto
import com.example.hisaabkitaab.core.security.BackupException
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.domain.recurring.Cadence
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.time.LocalDate

/** Hostile files and damaged storage. Nothing here may crash the app, lose records or be accepted. */
@RunWith(AndroidJUnit4::class)
class AttackTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-attack.db"
    private val key = ByteArray(32) { 11 }
    private val day = LocalDate.of(2026, 3, 10)
    private val pass = "fictional passphrase".toCharArray()
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private fun open() { db = AppDatabase.open(context, key, name); repo = LedgerRepository(db) }
    private val file: File get() = context.getDatabasePath(name)
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); open(); repo.ensureDefaults()
        val bank = repo.account((repo.createAccount("Bank", AccountKind.BANK, 1_000_000, day) as CommandResult.Success).entryId)!!
        repeat(300) { repo.post(EntryCommand.Expense(bank, 100L + it, "food"), EntryDetails(day, "Item $it", "n".repeat(200)), "k$it") } }
    @After fun tearDown() { runCatching { db.close() }; context.deleteDatabase(name) }

    private fun damage(from: Long, bytes: Int) = RandomAccessFile(file, "rw").use { it.seek(from); it.write(ByteArray(bytes) { i -> (i * 31 + 7).toByte() }) }
    private fun readAll() = runCatching { runBlocking { db.data().exportPostings(); db.ledger().balances().first(); db.data().allEntries() } }

    @Test fun damagedPagesNeverDeleteTheFile() { damaged { damage(40_000, 60_000) } }
    @Test fun damagedHeaderNeverDeletesTheFile() { damaged { damage(0, 4_096) } }
    @Test fun wrongKeyNeverDeletesTheFile() {
        db.close(); val before = file.readBytes()
        val other = AppDatabase.open(context, ByteArray(32) { 99 }, name); assertTrue(runCatching { runBlocking { other.data().allEntries() } }.isFailure); runCatching { other.close() }
        assertTrue("file deleted", file.exists()); assertArrayEquals(before, file.readBytes()); open(); assertEquals(301, runBlocking { db.data().allEntries() }.size)
    }
    private fun damaged(attack: () -> Unit) {
        db.close(); val size = file.length(); attack(); open(); val r = readAll(); runCatching { db.close() }
        assertTrue("damage went unnoticed", r.isFailure); assertTrue("file deleted", file.exists()); assertEquals(size, file.length())
    }
    @Test fun aFullFileCopyKeepsEveryRecord() {
        // SQLite in WAL mode keeps recent writes in sidecar files, so a file-level copy must include them.
        db.close()
        val copies = listOf("", "-wal", "-shm").mapNotNull { File(file.path + it).takeIf(File::exists) }.map { it.copyTo(File(it.path + ".copy"), true) }
        context.deleteDatabase(name)
        copies.forEach { it.renameTo(File(it.path.removeSuffix(".copy"))) }
        open()
        assertEquals(301, runBlocking { db.data().allEntries().size })
    }

    private suspend fun contents() = LedgerFiles(db).let { it.read(it.backup(pass), pass) }
    private suspend fun refused(label: String, c: BackupContents) {
        val before = db.data().allEntries().size
        try { LedgerFiles(db).restore(c); fail("accepted: $label") } catch (_: InvalidBackupContents) { }
        assertEquals(before, db.data().allEntries().size)
    }
    private fun BackupContents.day(d: Long) = copy(entries = entries.map { it.copy(epochDay = d) })
    @Test fun backupsWithImpossibleDatesAreRefused() = runBlocking {
        val c = contents(); listOf(Long.MAX_VALUE, Long.MIN_VALUE, LocalDate.of(9999, 1, 1).toEpochDay(), LocalDate.of(1200, 1, 1).toEpochDay()).forEach { refused("entry $it", c.day(it)) }
        val r = RecurringEntity("r", "R", false, 100, "food", cadence = Cadence.WEEKLY, anchorDay = day.toEpochDay(), activeFrom = day.toEpochDay(), createdAt = 0)
        refused("anchor", c.copy(recurring = listOf(r.copy(anchorDay = Long.MAX_VALUE)))); refused("active", c.copy(recurring = listOf(r.copy(activeFrom = Long.MIN_VALUE)))); refused("remind", c.copy(recurring = listOf(r.copy(remindDaysBefore = Int.MIN_VALUE))))
        refused("plan", c.copy(plans = listOf(PlanSettingEntity(lastDay = Long.MAX_VALUE)))); refused("plan id", c.copy(plans = listOf(PlanSettingEntity(id = 7)))); refused("event", c.copy(groups = listOf(EventGroupEntity("g", "G", Long.MAX_VALUE, null, false, 0))))
        refused("alloc", c.copy(funds = listOf(FundEntity("f", "F", FundKind.PERSONAL, createdAt = 0)), allocations = listOf(FundAllocationEntity("a", "f", 1, Long.MAX_VALUE, null, 0))))
        refused("target", c.copy(funds = listOf(FundEntity("f", "F", FundKind.PERSONAL, targetMinor = 0, createdAt = 0)))); refused("close", c.copy(closes = listOf(PeriodCloseEntity(Long.MIN_VALUE, Long.MAX_VALUE, 1, 0, 0, 0, 0, 0, 0, 0))))
    }
    @Test fun backupsWithHugeOrMissingTextAreRefused() = runBlocking {
        val c = contents(); val huge = "x".repeat(1_000_000)
        refused("title", c.copy(entries = c.entries.mapIndexed { i, e -> if (i == 0) e.copy(title = huge) else e })); refused("account", c.copy(accounts = c.accounts.map { it.copy(name = huge) })); refused("blank", c.copy(accounts = c.accounts.map { it.copy(name = " ") }))
        refused("category", c.copy(categories = c.categories.map { it.copy(name = huge) })); refused("currency", c.copy(accounts = c.accounts.map { it.copy(currency = "ZZZ") }))
        refused("overflow", c.copy(postings = c.postings + List(4) { PostingEntity(c.entries[0].id, 100 + it, "sys:equity", if (it % 2 == 0) Long.MAX_VALUE else -Long.MAX_VALUE, null) }))
        refused("position", c.copy(postings = c.postings.map { it.copy(position = 0) })); refused("draft", c.copy(entries = c.entries.map { it.copy(sourceDraftId = "same") }))
    }
    @Test fun malformedBackupTextIsRefused() {
        listOf("", "null", "[]", "{", "[".repeat(200_000), "{\"a\":".repeat(100_000), "\u0000", "{\"schema\":8}").forEach { s ->
            val sealed = BackupCrypto.encrypt(s.toByteArray(), pass)
            try { LedgerFiles(db).read(sealed, pass); fail("accepted: ${s.take(12)}") } catch (_: InvalidBackupContents) { } catch (_: BackupException) { }
        }
    }
}
