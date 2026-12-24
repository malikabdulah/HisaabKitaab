package com.example.hisaabkitaab

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.core.security.DatabaseKeyStore
import com.example.hisaabkitaab.core.security.DatabaseKeyUnavailable
import com.example.hisaabkitaab.data.local.AppDatabase
import com.example.hisaabkitaab.data.local.PeriodTotals
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class LedgerDatabaseTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-ledger.db"
    private val key = ByteArray(32) { it.toByte() }
    private val day = LocalDate.of(2026, 3, 10)
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var bank: LedgerAccount
    private lateinit var cash: LedgerAccount

    @Before fun setUp() = runBlocking { context.deleteDatabase(name); open(); repo.ensureDefaults(); bank = account(AccountKind.BANK, 2_000_000); cash = account(AccountKind.CASH, 0) }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }

    private fun open() { db = AppDatabase.open(context, key, name); repo = LedgerRepository(db) }
    private suspend fun account(kind: AccountKind, opening: Long) =
        repo.account((repo.createAccount("Test $kind", kind, opening, day) as CommandResult.Success).entryId)!!
    private suspend fun balance(a: LedgerAccount) = db.ledger().balances().first().single { it.id == a.id }.balanceMinor
    private suspend fun totals() = db.ledger().periodTotals(LocalDate.of(2026, 3, 1).toEpochDay(), LocalDate.of(2026, 4, 1).toEpochDay()).first()
    private val details = EntryDetails(day, "Secret Cafe Marker")

    @Test fun persistsAcrossReopenAndIsEncrypted() = runBlocking {
        repo.post(EntryCommand.Expense(bank, 120_000, "food"), details, "k1")
        val path = context.getDatabasePath(name)
        listOf(path, File("$path-wal")).filter { it.exists() }.forEach {
            val text = String(it.readBytes(), Charsets.ISO_8859_1)
            assertFalse(it.name, text.contains("Secret Cafe Marker")); assertFalse(it.name, text.startsWith("SQLite format 3"))
        }
        db.close(); open()
        assertEquals(1_880_000L, balance(bank)); assertEquals(PeriodTotals(0, 120_000, 0, 120_000), totals())
    }
    @Test fun L22_concurrentRetriesPostOnce() = runBlocking {
        val r = (1..8).map { async(Dispatchers.IO) { repo.post(EntryCommand.Expense(bank, 1000, "food"), details, "same") } }.awaitAll()
        assertEquals(1, r.count { !(it as CommandResult.Success).alreadyApplied }); assertEquals(1_999_000L, balance(bank))
    }
    @Test fun L23_correctionReplacesAndReverseCancels() = runBlocking {
        val first = repo.post(EntryCommand.Expense(bank, 1000, "food"), details, "a") as CommandResult.Success
        val second = repo.correct(first.entryId, EntryCommand.Expense(cash, 2500, "travel"), details, "b") as CommandResult.Success
        assertEquals(2_000_000L, balance(bank)); assertEquals(-2500L, balance(cash)); assertEquals(PeriodTotals(0, 2500, 0, 2500), totals())
        assertEquals(CommandResult.Conflict, repo.correct(first.entryId, EntryCommand.Expense(cash, 1, "food"), details, "c"))
        repo.reverse(second.entryId); assertEquals(PeriodTotals(0, 0, 0, 0), totals())
        assertEquals(0, db.ledger().activity("Secret", 50).first().size)
    }
    @Test fun rejectedCorrectionRollsBack() = runBlocking {
        val e = repo.post(EntryCommand.Expense(bank, 1000, "food"), details, "a") as CommandResult.Success
        assertEquals(CommandResult.Invalid(LedgerError.INVALID_AMOUNT), repo.correct(e.entryId, EntryCommand.Expense(bank, 0, "food"), details, "b"))
        assertEquals(1_999_000L, balance(bank)); assertEquals(1, db.ledger().activity("", 50).first().count { it.type == EntryType.EXPENSE })
    }
    @Test fun L25_staleArchivedAccountIsBlocked() = runBlocking {
        assertTrue(repo.setArchived(bank.id, true))
        assertEquals(CommandResult.Invalid(LedgerError.ARCHIVED_ACCOUNT), repo.post(EntryCommand.Expense(bank, 1, "food"), details, "z"))
        assertEquals(2_000_000L, balance(bank))
    }
    @Test fun sqlMatchesHandComputedTotals() = runBlocking {
        val card = account(AccountKind.CREDIT_CARD, 0)
        repo.post(EntryCommand.Income(bank, 500_000, "income.salary"), details, "1")
        repo.post(EntryCommand.Transfer(bank, cash, 100_000, 2_500, "fees"), details, "2")
        repo.post(EntryCommand.Expense(card, 300_000, "shopping"), details, "3")
        repo.post(EntryCommand.Transfer(bank, card, 300_000), details, "4")
        repo.post(EntryCommand.Refund(bank, 50_000, "shopping", 300_000), details, "5")
        assertEquals(PeriodTotals(500_000, 252_500, 550_000, 302_500), totals()); assertEquals(0L, balance(card))
    }
    @Test fun lostKeyIsReportedNotRegenerated() {
        val alias = "test_wrap"; val file = File(context.noBackupFilesDir, "$alias.bin"); file.delete()
        val store = DatabaseKeyStore(context, alias, "absent.db")
        assertArrayEquals(store.getOrCreate(), store.getOrCreate())
        file.delete()
        assertThrows(DatabaseKeyUnavailable::class.java) { DatabaseKeyStore(context, alias, name).getOrCreate() }
    }
}
