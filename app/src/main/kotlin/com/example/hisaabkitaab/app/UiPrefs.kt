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
    /** Days between backup reminders, or 0 for none, and when the last backup that could be read back was made. */
    val backupEvery = MutableStateFlow(30)
    val lastBackup = MutableStateFlow(0L)
    /** When the app was first used with reminders, so a new user is not told off on the first day. */
    private var since = 0L
    fun backupDue(now: Long = System.currentTimeMillis()): Int? { val from = maxOf(lastBackup.value, since); val days = ((now - from) / 86_400_000L).toInt(); return days.takeIf { backupEvery.value > 0 && from > 0 && it >= backupEvery.value } }
    fun setBackupEvery(days: Int) { prefs.edit { putInt("backupEvery", days) }; backupEvery.value = days }
    fun backedUp(at: Long = System.currentTimeMillis()) { prefs.edit { putLong("lastBackup", at) }; lastBackup.value = at }
    init { reload() }

    fun reload() {
        theme.value = ThemeMode.entries.find { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM
        hideAmounts.value = prefs.getBoolean("hideAmounts", false)
        widgetAmounts.value = prefs.getBoolean("widgetAmounts", false)
        backupEvery.value = prefs.getInt("backupEvery", 30); lastBackup.value = prefs.getLong("lastBackup", 0)
        since = prefs.getLong("since", 0).let { if (it > 0) it else System.currentTimeMillis().also { t -> prefs.edit { putLong("since", t) } } }
        favourites.value = prefs.getStringSet("favourites", emptySet())!!.toSet()
        startDay.value = prefs.getInt("startDay", 1).coerceIn(1, 28)
    }
    fun toggleFavourite(id: String) { val next = favourites.value.let { if (id in it) it - id else it + id }; prefs.edit { putStringSet("favourites", next) }; favourites.value = next }
    fun setTheme(v: ThemeMode) { prefs.edit { putString("theme", v.name) }; theme.value = v }
    fun setHideAmounts(v: Boolean) { prefs.edit { putBoolean("hideAmounts", v) }; hideAmounts.value = v }
    fun setWidgetAmounts(v: Boolean) { prefs.edit { putBoolean("widgetAmounts", v) }; widgetAmounts.value = v }
    fun setStartDay(v: Int) { require(v in 1..28); prefs.edit { putInt("startDay", v) }; startDay.value = v }
}
