package com.example.hisaabkitaab.domain.capture

/** Turns a shared email into plain text on the phone. Nothing is loaded, run or followed. */
object SharedText {
    private const val MAX = 200_000
    private val I = RegexOption.IGNORE_CASE
    private val HIDDEN = listOf("<script" to "</script", "<style" to "</style", "<head>" to "</head", "<head " to "</head", "<template" to "</template", "<noscript" to "</noscript", "<!--" to "--")
    private val CELL = Regex("</t[dh]\\s*>", I)
    private val LINE = Regex("<br\\s*/?>|</(?:p|div|tr|li|h[1-6]|table)\\s*>", I)
    private val TAG = Regex("<[^<>]{0,5000}>")
    private val ENTITY = Regex("&(#x?[0-9a-f]{1,6}|[a-z]{2,8});", I)
    private val NAMED = mapOf("nbsp" to " ", "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "bull" to "•", "ndash" to "–", "mdash" to "–", "hellip" to "…")
    /** Where the message being read ends and an older one, or a signature, begins. */
    private val OLDER = Regex("""(?m)^(?:\s*On .{5,120} wrote:|-{2,}\s*Original Message\s*-{2,}|_{10,}|\s*-- ?)\s*$""", I)
    private val FORWARDED = Regex("""(?m)^\s*-{2,}\s*Forwarded message\s*-{2,}\s*$""", I)
    private val HEADER = Regex("""(?m)^\s*(?:From|To|Cc|Sent|Date|Subject|Reply-To)\s*:.*$""", I)

    fun looksLikeHtml(s: String) = Regex("<(?:html|body|table|div|p|br|span|td)\\b", I).containsMatchIn(s.take(5_000))

    /** Drops everything from [open] to the end of [close] in one pass, however often it is repeated. An unfinished one hides the rest. */
    private fun without(t: String, open: String, close: String): String {
        var at = t.indexOf(open, ignoreCase = true); if (at < 0) return t
        val out = StringBuilder(); var from = 0
        while (at >= 0) {
            out.append(t, from, at).append(' ')
            val end = t.indexOf(close, at + open.length, ignoreCase = true).takeIf { it >= 0 }?.let { t.indexOf('>', it) } ?: -1
            if (end < 0) return out.toString()
            from = end + 1; at = t.indexOf(open, from, ignoreCase = true)
        }
        return out.append(t, from, t.length).toString()
    }

    fun fromHtml(html: String): String {
        var t = html.take(MAX)
        HIDDEN.forEach { (open, close) -> t = without(t, open, close) }
        t = t.replace(Regex("[\\r\\n\\t]+"), " ").replace(CELL, " | ").replace(LINE, "\n").replace(TAG, "")
        t = ENTITY.replace(t) { m -> val e = m.groupValues[1]
            if (e[0] == '#') (if (e.getOrNull(1)?.lowercaseChar() == 'x') e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull())?.takeIf { it in 32..0xFFFF && !it.toChar().isSurrogate() }?.toChar()?.toString().orEmpty() else NAMED[e.lowercase()] ?: " " }
        // A two-cell row is a label and its value.
        return t.lines().map { it.replace(Regex(" {2,}"), " ").trim().trimEnd('|').trim() }.filter { it.isNotEmpty() }.joinToString("\n") { l -> if (l.count { it == '|' } == 1 && ':' !in l.substringBefore('|')) l.replaceFirst(Regex(" ?\\| ?"), ": ") else l.replace(Regex(": ?\\| ?"), ": ") }
    }

    /** The newest message only: quoted replies, forwarding headers and signatures say things about other messages. */
    fun newest(text: String): String {
        var t = text.take(MAX).replace("\r\n", "\n")
        FORWARDED.find(t)?.let { t = t.substring(it.range.last + 1).trimStart('\n').let { b -> b.replace(HEADER, "") } }
        OLDER.find(t)?.takeIf { it.range.first > 0 }?.let { t = t.substring(0, it.range.first) }
        return t.lines().filterNot { it.trimStart().startsWith(">") }.joinToString("\n").trim().take(AlertParser.MAX)
    }

    fun read(text: String?, html: String?): String? = (html?.takeIf { it.isNotBlank() } ?: text?.takeIf { it.isNotBlank() })?.let { newest(if (html != null && it === html || looksLikeHtml(it)) fromHtml(it) else it) }?.takeIf { it.isNotBlank() }
}
