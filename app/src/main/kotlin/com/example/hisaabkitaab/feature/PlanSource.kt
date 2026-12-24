package com.example.hisaabkitaab.feature

import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.budget.PlanInputs
import com.example.hisaabkitaab.domain.budget.SpendingPlanner
import com.example.hisaabkitaab.domain.ledger.AccountKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import java.time.LocalDate

/** Always about today's cycle, whichever month the screens are showing. Null until an account exists. Shared by Home and the widget. */
@OptIn(ExperimentalCoroutinesApi::class)
fun planFlow(db: AppDatabase, startDay: Flow<Int>): Flow<PlanView?> = startDay.flatMapLatest { first ->
    val schedule = combine(db.recurring().items(), db.recurring().resolved()) { i, r -> i to r }
    val cycle = Period.monthly(LocalDate.now(), first)
    val withDue = combine(db.funds().observe(), schedule) { f, s -> f to s }
    combine(db.ledger().balances(), withDue, db.people().people(), db.funds().plan(),
        db.data().budgets(cycle.start.toEpochDay(), cycle.endExclusive.toEpochDay())) { accounts, (funds, sched), people, saved, budgets ->
        if (accounts.isEmpty()) return@combine null
        val today = LocalDate.now()
        val setting = saved ?: PlanSettingEntity()
        val chosen = setting.lastDay?.let(LocalDate::ofEpochDay)
        val cycleEnd = maxOf(today, cycle.endExclusive.minusDays(1))
        val last = chosen?.takeIf { it >= today } ?: cycleEnd
        val payables = people.sumOf { it.iOwe }
        val overall = budgets.find { it.scope == BudgetEntity.OVERALL }
        val inputs = PlanInputs(
            liquid = accounts.filter { it.kind.isLiquid }.sumOf { it.balanceMinor },
            personalFunds = funds.filter { it.kind == FundKind.PERSONAL }.sumOf { it.balanceMinor }, heldForOthers = funds.filter { it.kind == FundKind.HELD }.sumOf { it.balanceMinor },
            // A prepaid card is not spendable cash, so it never adds to what is available.
            cardOwed = accounts.filter { it.kind == AccountKind.CREDIT_CARD }.sumOf { maxOf(0, -it.balanceMinor) },
            owedToPeople = if (setting.includeOwed) payables else 0, extraReserve = setting.extraReserveMinor,
            // This month's budget says nothing about days after the month ends.
            budgetRemaining = overall?.takeIf { last <= cycleEnd }?.let { it.limitMinor - it.spentMinor },
            bills = uncoveredBills(dueItems(sched.first, sched.second, last), funds),
        )
        PlanView(inputs, SpendingPlanner.plan(inputs, today, last), last.toEpochDay(), setting, chosen != null && chosen < today, payables)
    }
}
