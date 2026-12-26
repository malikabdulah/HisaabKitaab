package com.example.hisaabkitaab.app

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Display preferences only; no financial data. */
class UiPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    val theme = MutableStateFlow(ThemeMode.SYSTEM)
    val hideAmounts = MutableStateFlow(false)
    val startDay = MutableStateFlow(1)
    val widgetAmounts = MutableStateFlow(false)
    /** Categories the user marked, which lead on the number pad. */
    val favourites = MutableStateFlow(emptySet<String>())
    init { reload() }

    fun reload() {
        theme.value = ThemeMode.entries.find { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM
        hideAmounts.value = prefs.getBoolean("hideAmounts", false)
        widgetAmounts.value = prefs.getBoolean("widgetAmounts", false)
        favourites.value = prefs.getStringSet("favourites", emptySet())!!.toSet()
        startDay.value = prefs.getInt("startDay", 1).coerceIn(1, 28)
    }
    fun toggleFavourite(id: String) { val next = favourites.value.let { if (id in it) it - id else it + id }; prefs.edit { putStringSet("favourites", next) }; favourites.value = next }
    fun setTheme(v: ThemeMode) { prefs.edit { putString("theme", v.name) }; theme.value = v }
    fun setHideAmounts(v: Boolean) { prefs.edit { putBoolean("hideAmounts", v) }; hideAmounts.value = v }
    fun setWidgetAmounts(v: Boolean) { prefs.edit { putBoolean("widgetAmounts", v) }; widgetAmounts.value = v }
    fun setStartDay(v: Int) { require(v in 1..28); prefs.edit { putInt("startDay", v) }; startDay.value = v }
}
