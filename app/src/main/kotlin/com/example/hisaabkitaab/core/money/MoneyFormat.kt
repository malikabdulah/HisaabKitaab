package com.example.hisaabkitaab.core.money

import java.text.NumberFormat
import java.util.Locale

/** Display only. Works on integers, so the paisa shown are always exact. */
fun formatPkr(minor: Long, locale: Locale = Locale.getDefault()): String {
    val whole = NumberFormat.getIntegerInstance(locale).format(Math.abs(minor / 100))
    val paisa = Math.abs(minor % 100)
    val text = if (paisa == 0L) whole else "$whole.${paisa.toString().padStart(2, '0')}"
    return if (minor < 0) "−Rs. $text" else "Rs. $text"
}
