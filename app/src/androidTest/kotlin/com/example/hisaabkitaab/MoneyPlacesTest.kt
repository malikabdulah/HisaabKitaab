package com.example.hisaabkitaab

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.importexport.LedgerFiles
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.feature.loansOf
import com.example.hisaabkitaab.feature.planFlow
import com.example.hisaabkitaab.feature.worth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate

/** Brokers, loans and receipts in the real database. */
@RunWith(AndroidJUnit4::class)
class MoneyPlacesTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "test-places.db"
    private val day = LocalDate.now()
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var bank: LedgerAccount
    private lateinit var broker: LedgerAccount
    @Before fun setUp() = runBlocking { context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 3 }, name); repo = LedgerRepository(db); repo.ensureDefaults(); bank = account("Bank", AccountKind.BANK, 10_000_000); broker = account("Broker", AccountKind.BROKER, 0) }
    @After fun tearDown() { db.close(); context.deleteDatabase(name) }
    private suspend fun account(n: String, k: AccountKind, v: Long) = repo.account((repo.createAccount(n, k, v, day) as CommandResult.Success).entryId)!!
    private fun CommandResult.id() = (this as CommandResult.Success).entryId
    private suspend fun totals() = db.ledger().periodTotals(day.toEpochDay(), day.toEpochDay() + 1).first()
    private suspend fun b() = db.extras().brokers(day.toEpochDay(), day.toEpochDay() + 1).first().single()
    private suspend fun plan() = planFlow(db, flowOf(1)).first()!!.inputs
    private suspend fun own() = db.ledger().balances().first().sumOf { it.balanceMinor } + b().let { it.cashMinor + it.transitMinor }

    @Test fun aDepositIsCountedOnceOnItsWayAndOnceThere() = runBlocking {
        val sent = repo.sendToBroker(bank, broker, 2_000_000, day, "k").id(); repo.sendToBroker(bank, broker, 2_000_000, day, "k"); val event = db.ledger().entry(sent)!!.logicalEventId
        b().run { assertEquals(2_000_000L, transitMinor); assertEquals(0L, cashMinor); assertEquals(2_000_000L, monthMinor) }; assertEquals(10_000_000L, own()); assertEquals(8_000_000L, plan().liquid); assertEquals(1, db.extras().inTransit(broker.id).first().size)
        assertEquals(CommandResult.Invalid(LedgerError.EXCEEDS_OUTSTANDING), repo.arriveAtBroker(broker, event, 2_000_001, day, "x"))
        assertTrue(repo.arriveAtBroker(broker, event, 2_000_000, day, "a") is CommandResult.Success); assertEquals(CommandResult.Conflict, repo.arriveAtBroker(broker, event, 2_000_000, day, "b"))
        b().run { assertEquals(0L, transitMinor); assertEquals(2_000_000L, cashMinor); assertEquals(2_000_000L, monthMinor) }; assertEquals(10_000_000L, own()); assertEquals(0L, totals().spending); assertEquals(0L, totals().income); assertTrue(db.extras().inTransit(broker.id).first().isEmpty())
        assertTrue(db.ledger().weights(day.toEpochDay(), day.toEpochDay() + 1).first().isEmpty()); assertTrue(db.ledger().balances().first().none { it.id == broker.id }) // Not on the scale and not in the everyday lists
        assertEquals(CommandResult.Dependent, repo.reverse(sent)) // It has arrived, so that comes undone first
        repo.reverse(db.data().effectiveBySource("broker:$event").single()); assertEquals(2_000_000L, b().transitMinor); assertTrue(repo.reverse(sent) is CommandResult.Success); assertEquals(0L, b().transitMinor); assertNull(repo.editable(sent))
    }
    @Test fun whatWentMissingIsACharge() = runBlocking {
        val event = db.ledger().entry(repo.sendToBroker(bank, broker, 100_000, day, "k").id())!!.logicalEventId; repo.arriveAtBroker(broker, event, 98_500, day, "a"); assertEquals(1_500L, totals().spending); assertEquals(98_500L, b().cashMinor); assertEquals(0L, b().transitMinor)
    }
    @Test fun dividendsChargesAndTakingMoneyOut() = runBlocking {
        val event = db.ledger().entry(repo.sendToBroker(bank, broker, 100_000, day, "k").id())!!.logicalEventId; repo.arriveAtBroker(broker, event, 100_000, day, "a")
        repo.post(EntryCommand.Income(broker, 5_000, "income.dividend"), EntryDetails(day), "d"); repo.post(EntryCommand.Expense(broker, 1_000, "fees"), EntryDetails(day), "c"); repo.post(EntryCommand.Transfer(broker, bank, 50_000), EntryDetails(day), "w")
        assertEquals(54_000L, b().cashMinor); assertEquals(50_000L, b().monthMinor); assertEquals(5_000L, totals().income); assertEquals(1_000L, totals().spending); assertEquals(9_950_000L, plan().liquid)
    }
    @Test fun cashInsideAValueIsNotAddedAgain() {
        fun v(i: Boolean) = BrokerValueEntity("1", "a", 0, 1_000, 200, i, 0)
        assertEquals(1_000L, v(true).worth); assertEquals(1_200L, v(false).worth) }

    @Test fun loansKeepThePersonsTotalAndForgivingIsNotCash() = runBlocking {
        val p = repo.ensurePerson("Ali"); val recv = repo.account(PersonBalance.receivable(p))!!
        suspend fun loans() = loansOf(db.extras().debts(p).first(), true, db.extras().terms().first(), db.extras().payments().first())
        val one = db.ledger().entry(repo.post(EntryCommand.Lend(bank, recv, 100_000), EntryDetails(day.minusDays(20), "Rent"), "1").id())!!.logicalEventId; val two = db.ledger().entry(repo.post(EntryCommand.Lend(bank, recv, 50_000), EntryDetails(day.minusDays(10), "Trip"), "2").id())!!.logicalEventId
        val back = db.ledger().entry(repo.post(EntryCommand.RepaidToUser(bank, recv, 20_000, 0), EntryDetails(day), "3").id())!!.logicalEventId; db.extras().setPayment(DebtPaymentEntity(back, two)); db.extras().setTerms(DebtTermsEntity(one, day.minusDays(1).toEpochDay(), 25_000))
        assertEquals(mapOf(one to 100_000L, two to 30_000L), loans().associate { it.id to it.left }); assertTrue(loans().first { it.id == one }.overdue(day)); val before = db.ledger().balances().first().single { it.id == bank.id }.balanceMinor; val t = totals()
        assertEquals(CommandResult.Invalid(LedgerError.EXCEEDS_OUTSTANDING), repo.writeOff(recv, one, 130_001, day, "w0")); val w = repo.writeOff(recv, two, 30_000, day, "w"); repo.writeOff(recv, two, 30_000, day, "w")
        assertEquals(mapOf(one to 100_000L, two to 0L), loans().associate { it.id to it.left }); assertEquals(100_000L, db.people().people().first().single().owesMe); assertEquals(before, db.ledger().balances().first().single { it.id == bank.id }.balanceMinor); assertEquals(t, totals())
        repo.reverse(w.id()); assertEquals(130_000L, loans().sumOf { it.left })
        // And the other way: they forgive what the user owes.
        val pay = repo.account(PersonBalance.payable(p))!!; repo.post(EntryCommand.Borrow(bank, pay, 70_000), EntryDetails(day), "4"); val owed = loansOf(db.extras().debts(p).first(), false, emptyList(), emptyList()).single(); assertEquals(70_000L, owed.left); repo.writeOff(pay, owed.id, 70_000, day, "5"); assertEquals(0L, db.people().people().first().single().iOwe); assertEquals(t.income, totals().income)
    }
    @Test fun everythingSurvivesABackup() = runBlocking {
        val event = db.ledger().entry(repo.sendToBroker(bank, broker, 100_000, day, "k").id())!!.logicalEventId; db.extras().setBrokerPlan(BrokerPlanEntity(broker.id, 500_000)); db.extras().setValue(BrokerValueEntity("v", broker.id, day.toEpochDay(), 120_000, 0, true, 1))
        val p = repo.ensurePerson("Ali"); val recv = repo.account(PersonBalance.receivable(p))!!; val loan = db.ledger().entry(repo.post(EntryCommand.Lend(bank, recv, 100_000), EntryDetails(day), "1").id())!!.logicalEventId; db.extras().setTerms(DebtTermsEntity(loan, day.toEpochDay(), 10_000, 2)); repo.writeOff(recv, loan, 40_000, day, "w"); db.extras().setReceipt(ReceiptEntity(loan, byteArrayOf(1, 2, 3), 1))
        val files = LedgerFiles(db); val pass = "fictional passphrase".toCharArray(); val c = files.read(files.backup(pass), pass); val before = b(); files.restore(c)
        assertEquals(before, b()); assertEquals(1, db.extras().inTransit(broker.id).first().size); assertTrue(repo.arriveAtBroker(broker, event, 100_000, day, "a") is CommandResult.Success); assertEquals("v", db.extras().values().first().single().id); assertEquals(60_000L, loansOf(db.extras().debts(p).first(), true, db.extras().terms().first(), db.extras().payments().first()).single().left)
        files.restore(c.copy(schema = 8, brokerPlans = emptyList(), brokerValues = emptyList(), debtTerms = emptyList(), debtPayments = emptyList())); assertTrue(db.extras().values().first().isEmpty()) // An older backup has none of these
        assertArrayEquals(byteArrayOf(1, 2, 3), db.extras().receipt(loan)!!.image) // Photos stay on the phone and find their entry again
    }
}
