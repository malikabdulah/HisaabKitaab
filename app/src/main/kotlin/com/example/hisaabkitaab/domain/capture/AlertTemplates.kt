package com.example.hisaabkitaab.domain.capture

/** How well a layout is known. Nothing here has been checked against a real bank. */
enum class Evidence { OBSERVED, REDACTED_SAMPLE, SYNTHETIC }

/** What a template found, still as text. [AlertParser] checks every figure before using it. */
data class TemplateHit(val id: String, val direction: Direction, val amount: String, val hint: String?, val party: String?, val fee: String?, val balance: String?, val balanceType: BalanceType)

/**
 * The maintained library of layouts. To add one: invent an example with the same punctuation, add an entry here, and
 * add the example to AlertParserTest with what it must read and one near miss it must not. See docs/alert-formats.md.
 */
object AlertTemplates {
    class Template(val id: String, val evidence: Evidence, val read: (String) -> TemplateHit?)

    private val LABEL = Regex("""^[ \t|]*([\p{L}][\p{L} /.()]{1,30}?)[ \t]*(?::|\||\t)[ \t|]*(.{1,80}?)[ \t|]*$""", RegexOption.MULTILINE)
    private val NUMBER = Regex("""(?:PKR|Rs\.?|₨)?\s?(\d[\d,]{0,16}(?:\.\d{1,2})?)(?:/-)?(?:\s?PKR)?""", RegexOption.IGNORE_CASE)

    /** An email or statement table: one label and one value on each line, in any order. */
    private fun labelled(raw: String): TemplateHit? {
        val rows = LABEL.findAll(raw.take(AlertParser.MAX)).associate { it.groupValues[1].trim().lowercase() to it.groupValues[2].trim() }
        if (rows.size < 3) return null
        fun value(vararg names: String) = names.firstNotNullOfOrNull { n -> rows.entries.firstOrNull { it.key == n }?.value }
        fun figure(v: String?) = v?.let { NUMBER.matchEntire(it.trim())?.groupValues?.get(1) }
        val amount = figure(value("amount", "transaction amount", "txn amount", "amount paid", "amount (pkr)")) ?: return null
        val type = value("type", "transaction type", "txn type", "dr/cr", "nature")?.lowercase().orEmpty()
        val direction = when {
            type == "dr" || Regex("""\b(debit|purchase|withdrawal|payment|transfer out|sent)\b""").containsMatchIn(type) -> Direction.DEBIT
            type == "cr" || Regex("""\b(credit|deposit|salary|refund|received|transfer in)\b""").containsMatchIn(type) -> Direction.CREDIT
            else -> return null
        }
        val status = value("status", "transaction status")?.lowercase()
        if (status != null && !Regex("""\b(success|successful|completed|approved|posted)\b""").containsMatchIn(status)) return null
        val account = value("account", "account number", "account no.", "a/c", "card", "card number", "from account")
        val booked = figure(value("ledger balance", "closing balance")); val current = figure(value("current balance", "balance", "new balance")); val available = figure(value("available balance", "avl balance"))
        return TemplateHit("labelled.table", direction, amount, account?.let { Regex("""(\d{3,4})\D*$""").find(it)?.groupValues?.get(1) }, value("merchant", "merchant name", "beneficiary", "to", "from", "paid to", "sender")?.take(40),
            figure(value("fee", "charges", "tax", "fee and tax")), booked ?: current ?: available, if (booked != null) BalanceType.LEDGER else if (current != null) BalanceType.CURRENT else BalanceType.AVAILABLE)
    }

    val all = listOf(Template("labelled.table", Evidence.SYNTHETIC, ::labelled))
    fun match(raw: String): TemplateHit? = all.firstNotNullOfOrNull { it.read(raw) }
}
