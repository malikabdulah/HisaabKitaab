package com.example.hisaabkitaab.app

import android.content.Context
import androidx.core.content.edit
import com.example.hisaabkitaab.core.ui.DarkStyle
import kotlinx.coroutines.flow.MutableStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Display preferences only; no financial data. */
class UiPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    val theme = MutableStateFlow(ThemeMode.SYSTEM)
    val darkStyle = MutableStateFlow(DarkStyle.GLOW)
    val hideAmounts = MutableStateFlow(false)
    val startDay = MutableStateFlow(1)
    val widgetAmounts = MutableStateFlow(false)
    init { reload() }

    fun reload() {
        theme.value = ThemeMode.entries.find { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM
        darkStyle.value = DarkStyle.entries.find { it.name == prefs.getString("darkStyle", null) } ?: DarkStyle.GLOW
        hideAmounts.value = prefs.getBoolean("hideAmounts", false)
        widgetAmounts.value = prefs.getBoolean("widgetAmounts", false)
        startDay.value = prefs.getInt("startDay", 1).coerceIn(1, 28)
    }
    fun setTheme(v: ThemeMode) { prefs.edit { putString("theme", v.name) }; theme.value = v }
    fun setDarkStyle(v: DarkStyle) { prefs.edit { putString("darkStyle", v.name) }; darkStyle.value = v }
    fun setHideAmounts(v: Boolean) { prefs.edit { putBoolean("hideAmounts", v) }; hideAmounts.value = v }
    fun setWidgetAmounts(v: Boolean) { prefs.edit { putBoolean("widgetAmounts", v) }; widgetAmounts.value = v }
    fun setStartDay(v: Int) { require(v in 1..28); prefs.edit { putInt("startDay", v) }; startDay.value = v }
}
