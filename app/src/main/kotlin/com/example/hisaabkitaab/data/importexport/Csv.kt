package com.example.hisaabkitaab.data.importexport

import java.io.Reader

class CsvException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { TOO_LARGE, TOO_MANY_ROWS, TOO_MANY_COLUMNS, UNCLOSED_QUOTE, EMPTY }
}

/** Bounded RFC 4180 reader: BOM, quoted commas/newlines, doubled quotes, CR/LF/CRLF. */
object Csv {
    private const val MAX_CHARS = 20_000_000
    private const val MAX_ROWS = 100_000
    private const val MAX_COLUMNS = 200

    fun read(reader: Reader, delimiter: Char? = null, maxChars: Int = MAX_CHARS, maxRows: Int = MAX_ROWS): List<List<String>> {
        val text = StringBuilder()
        val buffer = CharArray(8192)
        while (true) {
            val n = reader.read(buffer)
            if (n < 0) break
            if (text.length + n > maxChars) throw CsvException(CsvException.Reason.TOO_LARGE)
            text.append(buffer, 0, n)
        }
        if (text.startsWith("\uFEFF")) text.deleteCharAt(0)
        if (text.isBlank()) throw CsvException(CsvException.Reason.EMPTY)
        val sep = delimiter ?: detectDelimiter(text)

        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var wasQuoted = false
        var i = 0
        fun endField() {
            if (row.size >= MAX_COLUMNS) throw CsvException(CsvException.Reason.TOO_MANY_COLUMNS)
            row.add(field.toString()); field.setLength(0); wasQuoted = false
        }
        fun endRow() {
            endField()
            if (row.any { it.isNotBlank() }) {
                if (rows.size >= maxRows) throw CsvException(CsvException.Reason.TOO_MANY_ROWS)
                rows.add(row)
            }
            row = ArrayList()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { field.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                quoted -> field.append(c)
                c == '"' && field.isEmpty() && !wasQuoted -> { quoted = true; wasQuoted = true }
                c == sep -> endField()
                c == '\n' -> endRow()
                c == '\r' -> { if (i + 1 < text.length && text[i + 1] == '\n') i++; endRow() }
                else -> field.append(c)
            }
            i++
        }
        if (quoted) throw CsvException(CsvException.Reason.UNCLOSED_QUOTE)
        if (field.isNotEmpty() || row.isNotEmpty() || wasQuoted) endRow()
        return rows
    }

    private fun detectDelimiter(text: CharSequence): Char {
        var quoted = false
        val counts = linkedMapOf(',' to 0, ';' to 0, '\t' to 0)
        for (c in text) {
            if (c == '"') quoted = !quoted
            if (quoted) continue
            if (c == '\n' || c == '\r') break
            counts[c]?.let { counts[c] = it + 1 }
        }
        return counts.maxBy { it.value }.key
    }

    /** User text: neutralises spreadsheet formulas, then quotes when needed. */
    fun text(value: String): String {
        val risky = value.trimStart(' ').firstOrNull()?.let { it in "=+-@\t\r\n" } == true
        val safe = if (risky) "'$value" else value
        return if (safe.any { it in "\",;\t\r\n" }) "\"${safe.replace("\"", "\"\"")}\"" else safe
    }

    /** Exact decimal from minor units; app-generated, so a leading minus is a real number. */
    fun amount(minor: Long): String = java.math.BigDecimal.valueOf(minor, 2).toPlainString()
}
