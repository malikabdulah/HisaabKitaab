package com.example.hisaabkitaab.data.importexport

import com.example.hisaabkitaab.core.money.Money
import java.security.MessageDigest
import java.time.LocalDate

/** Columns of a bank statement. Money is either in two columns, or in one that is signed or explained by [type]. */
data class StatementColumns(val date: Int, val title: Int?, val debit: Int?, val credit: Int?, val amount: Int?, val type: Int?, val balance: Int?) {
    val usable get() = debit != null && credit != null || amount != null
}
data class StatementFile(val header: List<String>, val rows: List<List<String>>, /** Lines above the table. */ val skipped: Int, val columns: StatementColumns)

/** [signedMinor] is positive when money came in. */
data class StatementRow(val row: Int, val date: LocalDate, val title: String, val signedMinor: Long, val balanceMinor: Long?, val stableKey: String)
enum class StatementProblem { AMOUNT, DATE, BALANCE }
/**
 * [opening] and [closing] come from the statement's own running balance. [checked] is true when every balance follows
 * from the one before it, false when one does not, and null when the statement shows none.
 */
data class StatementPlan(val rows: List<StatementRow>, val problems: List<Pair<Int, StatementProblem>>, val opening: Long?, val closing: Long?, val checked: Boolean?)
/** Something the account already has, for matching. */
data class KnownPosting(val entryId: String, val epochDay: Long, val signedMinor: Long)

object StatementPlanner {
    private val MONEY = Regex("""^(?:PKR|Rs\.?|₨)?\s*|\s*(?:PKR|Rs\.?|₨)?$""", RegexOption.IGNORE_CASE)
    private val SIDE = Regex("""\s*\(?\b(dr|cr|debit|credit)\b\.?\)?\s*$""", RegexOption.IGNORE_CASE)
    private val CARRIED = Regex("""\b(opening|closing|brought forward|carried forward|b/?f|c/?f)\b""", RegexOption.IGNORE_CASE)

    /** Finds the table under a bank's letterhead. Null when no line names a date and some money. */
    fun detect(all: List<List<String>>): StatementFile? {
        all.take(40).forEachIndexed { i, header -> columns(header)?.let { c -> if (i + 1 < all.size) return StatementFile(header, all.drop(i + 1), i, c) } }
        return null
    }

    private fun columns(header: List<String>): StatementColumns? {
        val names = header.map { it.trim().lowercase().replace(Regex("[^a-z ]"), " ").replace(Regex(" +"), " ").trim() }
        fun find(vararg wanted: String) = wanted.firstNotNullOfOrNull { w -> names.indexOf(w).takeIf { it >= 0 } } ?: wanted.firstNotNullOfOrNull { w -> names.indexOfFirst { n -> (" $n ").contains(" $w ") }.takeIf { it >= 0 } }
        val date = find("transaction date", "txn date", "date", "posting date", "booking date", "value date") ?: return null
        val debit = find("debit", "debits", "withdrawal", "withdrawals", "withdrawn", "paid out", "money out", "dr"); val credit = find("credit", "credits", "deposit", "deposits", "paid in", "money in", "cr")
        val amount = find("amount", "transaction amount")
        val balance = find("balance", "running balance", "closing balance", "available balance")
        val title = find("description", "narration", "particulars", "details", "transaction details", "remarks", "merchant", "title")
        // "Debit" and "Credit" must be two columns. One called "Debit/Credit" says which way a single amount went.
        val both = debit != null && credit != null && debit != credit
        val type = if (both) null else find("type", "dr cr", "debit credit", "cr dr", "transaction type").takeIf { it != amount }
        val c = StatementColumns(date, title, debit.takeIf { both }, credit.takeIf { both }, amount.takeIf { !both }, type, balance)
        // A list of expenses also has a date and an amount. Only a balance or two sides make it a statement.
        return c.takeIf { both || amount != null && (balance != null || type != null) }
    }

    /** Null when it is not a number; zero is kept, because many banks print 0.00 in the empty column. */
    private fun money(raw: String): Long? {
        val text = raw.trim(); if (text.isEmpty() || text == "-" || text == "–") return 0
        val side = SIDE.find(text)?.groupValues?.get(1)?.lowercase()
        var t = text.replace(SIDE, "").replace(MONEY, "").trim()
        val bracketed = t.startsWith("(") && t.endsWith(")"); if (bracketed) t = t.drop(1).dropLast(1).replace(MONEY, "").trim()
        val v = (Money.parseSigned(t.removePrefix("+")) as? Money.ParseResult.Ok)?.minor ?: return null
        return if (bracketed || side?.startsWith("d") == true) -Math.abs(v) else v
    }

    /** [owed] is set for a credit card, whose printed balance is what is owed. */
    fun plan(file: StatementFile, c: StatementColumns, style: DateStyle, accountKey: String, owed: Boolean = false, latest: LocalDate = LocalDate.now().plusDays(1)): StatementPlan {
        class Line(val row: Int, val date: LocalDate, val title: String, val signed: Long, val balance: Long?)
        val lines = ArrayList<Line>(); val problems = ArrayList<Pair<Int, StatementProblem>>()
        var printedOpening: Long? = null; var printedClosing: Long? = null
        file.rows.forEachIndexed { i, r ->
            fun cell(n: Int?) = n?.let { r.getOrNull(it) }.orEmpty().trim()
            val number = i + 2 + file.skipped
            val title = cell(c.title).replace(Regex("\\s+"), " ").take(120)
            val balance = if (c.balance == null || cell(c.balance).isEmpty()) null else money(cell(c.balance))?.let { if (owed) -it else it }
            val signed = if (c.debit != null && c.credit != null) { val out = money(cell(c.debit)); val into = money(cell(c.credit)); if (out == null || into == null || out != 0L && into != 0L) null else Math.abs(into) - Math.abs(out) }
                else money(cell(c.amount))?.let { v -> if (c.type == null) v else { val t = cell(c.type).lowercase()
                    when { Regex("""^(dr|d|debit|withdrawal|purchase|out)\b""").containsMatchIn(t) -> -Math.abs(v); Regex("""^(cr|c|credit|deposit|in)\b""").containsMatchIn(t) -> Math.abs(v); v < 0 -> v; else -> null } } }
            // Opening and closing lines are figures, not payments.
            if ((signed == null || signed == 0L) && balance != null && CARRIED.containsMatchIn(title)) { if (Regex("""(?i)\b(opening|brought|b/?f)\b""").containsMatchIn(title)) printedOpening = balance else printedClosing = balance; return@forEachIndexed }
            if (r.all { it.isBlank() } || cell(c.date).isEmpty() && (signed == null || signed == 0L)) return@forEachIndexed // A wrapped description or a footer
            val date = style.parse(cell(c.date))
            when {
                date == null || date > latest -> problems += number to StatementProblem.DATE
                signed == null || signed == 0L || Math.abs(signed) > Money.MAX_MINOR -> problems += number to StatementProblem.AMOUNT
                else -> lines += Line(number, date, title, signed, balance)
            }
        }
        // Banks print either end first. Whichever order makes the balances follow is the right one.
        fun breaks(l: List<Line>) = l.zipWithNext().filter { (a, b) -> a.balance != null && b.balance != null && a.balance + b.signed != b.balance }.map { it.second.row }
        val newestFirst = lines.size > 1 && lines.first().date > lines.last().date
        val given = if (newestFirst) lines.asReversed() else lines
        val ordered = if (breaks(given).isNotEmpty() && breaks(given.asReversed()).isEmpty()) given.asReversed() else given
        val bad = breaks(ordered); bad.forEach { problems += it to StatementProblem.BALANCE }
        val shown = ordered.count { it.balance != null } > 1 || ordered.size == 1 && ordered[0].balance != null
        val seen = HashMap<String, Int>()
        // The bank's wording can change between exports, so a day, an amount and the words with only letters make up a row's identity.
        val rows = ordered.map { l -> val content = listOf("statement", accountKey, l.date, l.signed, l.title.lowercase().filter { it.isLetterOrDigit() }).joinToString("\u001f"); StatementRow(l.row, l.date, l.title, l.signed, l.balance, sha256("$content\u001f${seen.merge(content, 1, Int::plus)}")) }
        return StatementPlan(rows, problems.sortedBy { it.first }, printedOpening ?: ordered.firstOrNull()?.let { f -> f.balance?.minus(f.signed) }, printedClosing ?: ordered.lastOrNull()?.balance, if (!shown) null else bad.isEmpty())
    }

    /** Pairs each row with at most one entry already in the account: the same amount within two days, nearest first. */
    fun alreadyThere(rows: List<StatementRow>, known: List<KnownPosting>): Map<String, String> {
        val free = known.groupBy { it.signedMinor }.mapValues { it.value.toMutableList() }; val out = HashMap<String, String>()
        for (reach in 0L..2L) rows.filter { it.stableKey !in out }.forEach { r ->
            val list = free[r.signedMinor] ?: return@forEach
            list.firstOrNull { Math.abs(it.epochDay - r.date.toEpochDay()) == reach }?.let { out[r.stableKey] = it.entryId; list.remove(it) }
        }
        return out
    }

    private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
