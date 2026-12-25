package com.example.hisaabkitaab.data.importexport

import com.example.hisaabkitaab.core.money.Money
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

enum class DateStyle(vararg patterns: String) {
    ISO("uuuu-MM-dd", "uuuu/MM/dd"), LONG("MMMM d, uuuu", "MMM d, uuuu", "d MMMM uuuu", "d MMM uuuu"),
    DAY_FIRST("d/M/uuuu", "d-M-uuuu", "d.M.uuuu"), MONTH_FIRST("M/d/uuuu", "M-d-uuuu");

    private val formats = patterns.map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH).withResolverStyle(ResolverStyle.STRICT) }

    fun parse(raw: String): LocalDate? {
        // Notion appends times ("December 5, 2026 3:00 PM") and ranges ("A → B"); the first date is used.
        val text = raw.substringBefore('→').trim().replace(TIME, "")
        for (f in formats) try { return LocalDate.parse(text, f).takeIf { it.year in YEARS } } catch (_: DateTimeParseException) { }
        return null
    }
    /** The date picker's range. A mistyped year such as 3024 would otherwise reach the ledger and make backups unrestorable. */
    private companion object { val YEARS = 1900..2100; val TIME = Regex("""[T ]\d{1,2}:\d{2}.*$""") }
}

data class ColumnMapping(val amount: Int, val date: Int, val title: Int?, val category: Int?, val account: Int?, val notes: Int?)
enum class RowProblem { AMOUNT, DATE }
data class PlannedRow(
    val row: Int, val title: String, val amountMinor: Long, val date: LocalDate,
    val category: String?, val account: String?, val notes: String, val stableKey: String,
)
data class ImportPlan(val valid: List<PlannedRow>, val invalid: List<Pair<Int, RowProblem>>)

/** Pure CSV-to-entry interpretation. Never guesses an ambiguous date order. */
object ImportPlanner {
    private val CURRENCY = Regex("""^(PKR|Rs\.?|₨)\s*|\s*(PKR|Rs\.?|₨)$""", RegexOption.IGNORE_CASE)
    private val NOTION_LINK = Regex("""\s*\(https?://[^)]*\)""")

    fun suggest(header: List<String>): ColumnMapping? {
        fun find(vararg names: String) = names.firstNotNullOfOrNull { n -> header.indexOfFirst { it.trim().equals(n, true) }.takeIf { it >= 0 } }
        return ColumnMapping(find("Amount", "Price", "Cost") ?: return null, find("Date", "Created") ?: return null,
            find("Name", "Title", "Description", "Expense", "Income", "Source"), find("Category", "Categories"),
            find("Payment", "Account", "Payment Method", "Wallet"), find("Notes", "Note"))
    }

    /**
     * Styles that could be this column's. A few unreadable dates do not spoil a file; those rows are reported instead.
     * More than one result means the user must choose, and with bad dates present day-first and month-first always both count.
     */
    fun dateStyles(rows: List<List<String>>, column: Int): List<DateStyle> {
        val values = rows.mapNotNull { it.getOrNull(column)?.takeIf(String::isNotBlank) }.distinct()
        val read = DateStyle.entries.associateWith { s -> values.count { s.parse(it) != null } }
        val most = read.values.max()
        if (most * 2 <= values.size) return emptyList() // Mostly not dates, so probably the wrong column.
        val best = read.filterValues { it == most }.keys
        val slashed = setOf(DateStyle.DAY_FIRST, DateStyle.MONTH_FIRST)
        val unsure = if (most < values.size && best.any { it in slashed }) read.filter { (s, n) -> s in slashed && n > 0 }.keys else emptySet()
        return DateStyle.entries.filter { it in best || it in unsure }
    }

    fun plan(rows: List<List<String>>, m: ColumnMapping, style: DateStyle, kind: String, latest: LocalDate = LocalDate.now().plusMonths(1)): ImportPlan {
        val valid = ArrayList<PlannedRow>()
        val invalid = ArrayList<Pair<Int, RowProblem>>()
        val seen = HashMap<String, Int>()
        rows.forEachIndexed { i, r ->
            fun cell(c: Int?) = c?.let { r.getOrNull(it) }.orEmpty().trim()
            val number = i + 2 // Row 1 is the header.
            val amount = (Money.parse(cell(m.amount).replace(CURRENCY, "")) as? Money.ParseResult.Ok)?.minor
            val date = style.parse(cell(m.date))
            when {
                amount == null -> invalid += number to RowProblem.AMOUNT
                date == null || date > latest -> invalid += number to RowProblem.DATE
                else -> {
                    val title = cell(m.title).take(120)
                    val category = label(cell(m.category)); val account = label(cell(m.account))
                    val content = listOf(kind, date, amount, title, category, account).joinToString("\u001f")
                    // Identical rows stay distinct through their occurrence number, yet re-importing matches them.
                    val occurrence = seen.merge(content, 1, Int::plus)
                    valid += PlannedRow(number, title, amount, date, category, account, cell(m.notes).take(2000), sha256("$content\u001f$occurrence"))
                }
            }
        }
        return ImportPlan(valid, invalid)
    }

    private fun label(raw: String): String? = raw.replace(NOTION_LINK, "").substringBefore(',').trim().take(60).ifEmpty { null }
    private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
