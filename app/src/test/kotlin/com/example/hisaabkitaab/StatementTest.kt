package com.example.hisaabkitaab

import com.example.hisaabkitaab.data.importexport.*
import org.junit.Assert.*
import org.junit.Test
import java.io.StringReader
import java.time.LocalDate

/** Invented statements in layouts banks commonly use. None has been checked against a real one. */
class StatementTest {
    private val late = LocalDate.of(2027, 1, 1)
    private fun file(s: String) = StatementPlanner.detect(Csv.read(StringReader(s.trimIndent())))!!
    private fun plan(s: String, style: DateStyle = DateStyle.DAY_FIRST, owed: Boolean = false) = file(s).let { StatementPlanner.plan(it, it.columns, style, "acc", owed, late) }
    private val two = """
        Example Bank Limited
        Statement of account,ending 1234
        Date,Description,Debit,Credit,Balance
        01/12/2026,Opening balance,,,"50,000.00"
        02/12/2026,EXAMPLE MART,"2,500.00",0.00,"47,500.00"
        02/12/2026,EXAMPLE MART,"2,500.00",0.00,"45,000.00"
        05/12/2026,SALARY,,"95,000.00","140,000.00"
        ,Continued description,,,
        31/12/2026,Closing balance,,,"140,000.00"
    """
    @Test fun twoColumnsUnderALetterhead() = plan(two).run {
        assertEquals(listOf(-250_000L, -250_000L, 9_500_000L), rows.map { it.signedMinor }); assertEquals(5_000_000L, opening); assertEquals(14_000_000L, closing); assertEquals(true, checked); assertTrue(problems.isEmpty())
        assertEquals(3, rows.map { it.stableKey }.toSet().size) // Two equal purchases on one day are two rows
        assertEquals(rows.map { it.stableKey }, plan(two).rows.map { it.stableKey })
    }
    @Test fun newestFirstIsTurnedRound() = plan("""
        Date,Particulars,Withdrawal,Deposit,Running Balance
        05/12/2026,B,100.00,,850.00
        05/12/2026,A,,50.00,950.00
        04/12/2026,C,100.00,,900.00
    """).run { assertEquals(true, checked); assertEquals(100_000L, opening); assertEquals(85_000L, closing); assertEquals(listOf("C", "A", "B"), rows.map { it.title }) }
    @Test fun oneSignedColumnAndOneWithAType() {
        plan("Date,Details,Amount,Balance\n01/12/2026,A,-100.00,900.00\n02/12/2026,B,\"(200.00)\",700.00\n03/12/2026,C,PKR 50,750.00").run { assertEquals(listOf(-10_000L, -20_000L, 5_000L), rows.map { it.signedMinor }); assertEquals(true, checked) }
        plan("Date,Details,Amount,Dr/Cr\n01/12/2026,A,100.00,DR\n02/12/2026,B,50.00,CR\n03/12/2026,C,50.00,?").run { assertEquals(listOf(-10_000L, 5_000L), rows.map { it.signedMinor }); assertNull(checked); assertEquals(listOf(4 to StatementProblem.AMOUNT), problems) }
        plan("Date,Details,Amount,Balance\n01/12/2026,A,100.00 Dr,900.00 Cr\n02/12/2026,B,50.00 Cr,950.00 Cr").run { assertEquals(true, checked) }
    }
    @Test fun aBalanceThatDoesNotFollowIsReported() = plan("Date,Details,Debit,Credit,Balance\n01/12/2026,A,100,,900\n02/12/2026,B,100,,700\n03/12/2026,C,100,,600").run { assertEquals(false, checked); assertEquals(listOf(3 to StatementProblem.BALANCE), problems); assertEquals(3, rows.size) }
    @Test fun aCardStatementShowsWhatIsOwed() = plan("Date,Description,Debit,Credit,Balance\n01/12/2026,A,100,,\"5,100\"\n02/12/2026,PAYMENT,,600,\"4,500\"", owed = true).run { assertEquals(true, checked); assertEquals(-500_000L, opening); assertEquals(-450_000L, closing) }
    @Test fun aListOfExpensesIsNotAStatement() { assertNull(StatementPlanner.detect(Csv.read(StringReader("Name,Amount,Date\nTea,100,2026-12-01")))); assertNull(StatementPlanner.detect(Csv.read(StringReader("a,b\n1,2")))) }
    @Test fun badDatesAndBothSidesAtOnce() = plan("Date,Description,Debit,Credit\n99/12/2026,A,1,\n02/12/2026,B,1,1\n01/12/2030,C,1,").run { assertTrue(rows.isEmpty()); assertEquals(listOf(StatementProblem.DATE, StatementProblem.AMOUNT, StatementProblem.DATE), problems.map { it.second }) }
    @Test fun rowsMeetWhatIsAlreadyRecordedOnce() {
        val rows = plan(two).rows; val day = rows[0].date.toEpochDay()
        assertEquals(mapOf(rows[0].stableKey to "e1"), StatementPlanner.alreadyThere(rows, listOf(KnownPosting("e1", day - 1, -250_000)))) // One entry cannot stand for two purchases
        assertEquals(2, StatementPlanner.alreadyThere(rows, listOf(KnownPosting("e1", day, -250_000), KnownPosting("e2", day + 2, -250_000), KnownPosting("e3", day, 250_000))).size)
        assertTrue(StatementPlanner.alreadyThere(rows, listOf(KnownPosting("e1", day + 3, -250_000))).isEmpty())
    }
}
