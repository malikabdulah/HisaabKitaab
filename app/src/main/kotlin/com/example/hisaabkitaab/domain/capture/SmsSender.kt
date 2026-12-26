package com.example.hisaabkitaab.domain.capture

/** Compares the sender an SMS app shows with the senders the user approved. Whole names only, never part of one. */
object SmsSender {
    const val MAX = 40

    /** Ignores case, spacing, punctuation and the invisible direction marks some SMS apps add. Blank when nothing usable is left. */
    fun normalize(raw: CharSequence): String = raw.filter { it.isLetterOrDigit() || it == '+' }.toString().lowercase()

    fun matches(shown: CharSequence, approved: Set<String>): Boolean {
        val name = normalize(shown)
        return name.isNotEmpty() && approved.any { normalize(it) == name }
    }

    /**
     * The newest message in a notification that is not split into messages. Some SMS apps list every unread message in [expanded],
     * oldest first, and only the newest in [short]. Read together, their amounts mix, and one login code hides every alert after it.
     */
    fun newest(short: CharSequence?, expanded: CharSequence?): CharSequence? =
        if (!short.isNullOrBlank() && expanded != null && expanded.trim().endsWith(short.trim())) short else expanded ?: short
}
