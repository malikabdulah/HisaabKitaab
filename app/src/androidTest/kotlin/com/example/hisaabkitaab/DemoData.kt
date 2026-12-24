package com.example.hisaabkitaab

import android.content.Context
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.app.HisaabApp
import com.example.hisaabkitaab.app.OpenResult
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.domain.recurring.Cadence
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Fills an empty app with fictional records for looking at screens. Runs only with `-e demo true`, on an emulator. */
@RunWith(AndroidJUnit4::class)
class DemoData {
    @Test fun fill() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("demo") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as HisaabApp
        val s = (app.open() as OpenResult.Ready).services
        val repo = s.ledger; val today = LocalDate.now()
        fun ok(r: CommandResult) = (r as? CommandResult.Success)?.entryId ?: error("$r")
        suspend fun acc(n: String, k: AccountKind, open: Long) = repo.account(ok(repo.createAccount(n, k, open, today.minusMonths(7))))!!
        val bank = acc("Meezan Bank", AccountKind.BANK, 14_500_000); val cash = acc("Cash", AccountKind.CASH, 1_250_000)
        val wallet = acc("JazzCash", AccountKind.DIGITAL_WALLET, 430_050); val card = acc("HBL Credit Card", AccountKind.CREDIT_CARD, -1_875_000)
        var n = 0
        suspend fun put(c: EntryCommand, d: LocalDate, t: String = "", fund: String? = null) = ok(repo.post(c, EntryDetails(d, t, fundId = fund), "demo:${n++}"))
        for (m in 6 downTo 0) {
            val first = today.minusMonths(m.toLong()).withDayOfMonth(1)
            fun day(d: Int) = minOf(first.withDayOfMonth(d), today)
            put(EntryCommand.Income(bank, 9_500_000L + m * 125_000, "income.salary"), day(1), "Salary")
            if (m % 2 == 0) put(EntryCommand.Income(wallet, 1_800_000, "income.freelance"), day(14), "Logo design")
            put(EntryCommand.Expense(bank, 3_500_000, "housing"), day(2), "House rent")
            put(EntryCommand.Expense(card, 845_075L + m * 31_000, "food.groceries"), day(4), "Imtiaz Super Market")
            put(EntryCommand.Expense(cash, 120_000, "transport.fuel"), day(6), "PSO Fuel")
            put(EntryCommand.Expense(card, 265_000L + m * 90_000, "food.restaurant"), day(9), "Dinner with family")
            put(EntryCommand.Expense(bank, 449_900, "bills.phone"), day(10), "PTCL")
            put(EntryCommand.Expense(wallet, 85_050, "transport.ride"), day(12), "Careem")
            put(EntryCommand.Expense(card, 612_000L * (m % 3 + 1), "shopping"), day(17), "Khaadi")
            put(EntryCommand.Expense(cash, 65_000, "food.coffee"), day(20), "Chaaye Khana")
            put(EntryCommand.Transfer(bank, card, 1_500_000), day(22), "Card bill")
            put(EntryCommand.Transfer(bank, cash, 800_000, 2_500, "fees"), day(23), "ATM")
        }
        listOf(BudgetEntity.OVERALL to 7_500_000L, "food" to 1_000_000L, "transport" to 400_000L).forEach { (k, v) -> s.db.data().setBudget(BudgetEntity(k, v, 1)) }
        val ali = repo.ensurePerson("Ali"); val sara = repo.ensurePerson("Sara")
        put(EntryCommand.Lend(cash, repo.account(PersonBalance.receivable(ali))!!, 500_000), today.minusDays(9), "Loan")
        put(EntryCommand.PaidForUser(repo.account(PersonBalance.payable(sara))!!, 175_000, "food.restaurant"), today.minusDays(3), "Lunch")
        put(EntryCommand.SharedExpense(bank, 900_000, 300_000, "food.restaurant", listOf(repo.account(PersonBalance.receivable(ali))!! to 300_000L, repo.account(PersonBalance.receivable(sara))!! to 300_000L)), today.minusDays(5), "BBQ Tonight")
        val f = s.funds.create("Umrah", FundKind.PERSONAL, 30_000_000); assertTrue(s.funds.allocate(f, 7_500_000, "demo:f") == FundResult.OK)
        s.funds.create("Committee", FundKind.HELD, null)
        s.db.recurring().save(RecurringEntity("demo-r", "Netflix", false, 110_000, "bills.subscriptions", bank.id, cadence = Cadence.MONTHLY, anchorDay = today.plusDays(4).toEpochDay(), activeFrom = today.toEpochDay(), createdAt = 1))
        s.db.events().save(EventGroupEntity("demo-e", "Murree trip", today.minusDays(8).toEpochDay(), today.toEpochDay(), false, 1))
        app.getSharedPreferences("ui", Context.MODE_PRIVATE).edit(commit = true) { putBoolean("onboarded", true) }
    }
}
