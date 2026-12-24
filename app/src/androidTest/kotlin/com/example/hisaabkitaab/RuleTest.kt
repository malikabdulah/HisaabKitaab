package com.example.hisaabkitaab

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.domain.ledger.EntryCommand.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class RuleTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-rules.db"
    private val day = LocalDate.of(2026, 3, 10)
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var bank: LedgerAccount
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 2 }, name); repo = LedgerRepository(db); repo.ensureDefaults()
        bank = repo.account((repo.createAccount("Bank", AccountKind.BANK, 1_000_000, day) as CommandResult.Success).entryId)!! }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }
    private suspend fun spend(v: Long, cat: String, title: String, a: LedgerAccount = bank, fund: String? = null) = (repo.post(Expense(a, v, cat), EntryDetails(day, title, "Note", fundId = fund), title + v) as CommandResult.Success).entryId
    private suspend fun spending() = db.ledger().spendingByCategory(day.toEpochDay(), day.toEpochDay() + 1).first().associate { it.categoryId to it.totalMinor }

    @Test fun bulkChangeKeepsEverythingElseAndUndoes() = runBlocking {
        val funds = FundRepository(db); val f = funds.create("Tea", FundKind.PERSONAL, null); funds.allocate(f, 5_000, "a", day)
        val a = spend(100, "other", "Chai", fund = f); val b = spend(200, "other", "Chai"); spend(300, "other", "Taxi")
        val done = repo.recategorise(mapOf(a to "food", b to "food"))!!
        assertEquals(mapOf("food" to 300L, "other" to 300L), spending()); assertEquals(999_400L, db.manage().balanceAsOf(bank.id, Long.MAX_VALUE)); assertEquals(4_900L, db.funds().load(f).single().balanceMinor)
        repo.editable(done[0].entryId)!!.run { assertEquals("Note", notes); assertEquals(f, fundId); assertEquals(2, version) }
        assertNotNull(repo.recategorise(done.associate { it.entryId to it.oldCategoryId })); assertEquals(mapOf("other" to 600L), spending())
    }
    @Test fun oneFailureChangesNothing() = runBlocking {
        val a = spend(100, "other", "Chai"); val gone = spend(200, "other", "Chai"); repo.reverse(gone)
        assertNull(repo.recategorise(linkedMapOf(a to "food", gone to "food"))); assertEquals(mapOf("other" to 100L), spending())
    }
    @Test fun targetsSkipReversedUntitledAndArchived() = runBlocking {
        val old = repo.account((repo.createAccount("Old", AccountKind.CASH, 1_000, day) as CommandResult.Success).entryId)!!
        val keep = spend(100, "other", "Chai"); repo.reverse(spend(200, "other", "Chai")); spend(300, "other", ""); spend(400, "other", "Chai", old); repo.setArchived(old.id, true)
        assertEquals(listOf(keep), db.rules().targets().map { it.id })
    }
    @Test fun backupKeepsRulesAndRejectsBrokenOnes() = runBlocking {
        val r = RuleEntity("r", "chai", categoryId = "food", createdAt = 1); db.rules().save(r)
        val files = LedgerFiles(db); val pass = "fictional passphrase".toCharArray(); val c = files.read(files.backup(pass), pass); db.rules().delete("r"); files.restore(c); assertEquals(listOf(r), db.rules().all())
        listOf(r.copy(categoryId = "gone"), r.copy(merchant = null)).forEach { try { files.restore(c.copy(rules = listOf(it))); fail("accepted") } catch (_: InvalidBackupContents) { } }
    }
}
