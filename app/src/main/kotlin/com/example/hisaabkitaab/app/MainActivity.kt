package com.example.hisaabkitaab.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.ui.HisaabTheme
import com.example.hisaabkitaab.feature.*
import com.example.hisaabkitaab.platform.background.DueReminders

class MainActivity : FragmentActivity() {
    private val external = kotlinx.coroutines.flow.MutableStateFlow<External?>(null)

    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); handle(intent) }
    private fun handle(i: android.content.Intent?) {
        // getAction() is safe, but reading an extra unmarshals the whole Bundle. A hostile app can plant an
        // unknown class there, so every extra read is guarded; otherwise the app would crash on launch.
        fun str(key: String): String? = try { i?.getStringExtra(key) } catch (e: RuntimeException) { null }
        when (i?.action) {
            ACTION_REVIEW -> external.value = External(null)
            ACTION_ADD -> external.value = External(null, add = com.example.hisaabkitaab.data.repository.AddType.entries.find { it.name == str(EXTRA_TYPE) })
            ACTION_DUE -> external.value = External(null, due = true)
            // Read on the phone as plain text. Links, pictures and attachments are never opened.
            android.content.Intent.ACTION_SEND -> { fun chars(k: String) = try { i.getCharSequenceExtra(k)?.toString() } catch (e: RuntimeException) { null }
                com.example.hisaabkitaab.domain.capture.SharedText.read(chars(android.content.Intent.EXTRA_TEXT), chars(android.content.Intent.EXTRA_HTML_TEXT))?.let { external.value = External(it) } }
        }
    }
    companion object { const val ACTION_REVIEW = "com.example.hisaabkitaab.REVIEW"; const val ACTION_DUE = "com.example.hisaabkitaab.DUE"
        const val ACTION_ADD = "com.example.hisaabkitaab.ADD"; const val EXTRA_TYPE = "type" }

    override fun onStart() { super.onStart(); (application as HisaabApp).lock.onForeground() }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) (application as HisaabApp).lock.onBackground() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        val app = application as HisaabApp
        val prefs = getSharedPreferences("ui", MODE_PRIVATE) // Non-sensitive flags only.
        setContent {
            val theme by app.ui.theme.collectAsState()
            val hide by app.ui.hideAmounts.collectAsState()
            val dark = when (theme) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
            // System bars must follow the chosen theme, not the phone's. Before Android 10 this also sets the
            // navigation bar background, which would otherwise stay light behind light buttons.
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    SystemBarStyle.auto(Color.argb(0xe6, 0xFF, 0xFF, 0xFF), Color.argb(0x80, 0x1b, 0x1b, 0x1b)) { dark },
                )
            }
            CompositionLocalProvider(LocalHideAmounts provides hide) { HisaabTheme(dark) {
                val locked by app.lock.locked.collectAsState()
                val secure by app.lock.enabled.collectAsState()
                // Hides balances from screenshots and the recents preview while app lock is on.
                LaunchedEffect(secure) { if (secure) window.addFlags(FLAG_SECURE) else window.clearFlags(FLAG_SECURE) }
                var attempt by remember { mutableIntStateOf(0) }
                var result by remember { mutableStateOf<OpenResult?>(null) }
                var onboarded by remember { mutableStateOf(prefs.getBoolean("onboarded", false)) }
                LaunchedEffect(attempt) { result = null; result = app.open() }
                when (val r = result) {
                    null -> Surface(Modifier.fillMaxSize()) { Loading() }
                    is OpenResult.Ready -> if (locked) LockScreen { app.lock.prompt(this@MainActivity) } else AppShell(
                        viewModel(factory = viewModelFactory { initializer { LedgerViewModel(r.services, app.ui) { DueReminders.sync(app, r.services.db) } } }),
                        viewModel(factory = viewModelFactory { initializer { DataViewModel(r.services, contentResolver) { app.ui.backedUp() } } }),
                        app.lock, app.capture, external, app.ui, onboarded, { prefs.edit { putBoolean("onboarded", true) }; onboarded = true },
                    ) {
                        lifecycleScope.launch {
                            viewModelStore.clear()
                            app.deleteEverything(); app.lock.reset(); recreate()
                        }
                    }
                    else -> Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.safeDrawingPadding().padding(24.dp), Arrangement.spacedBy(16.dp)) {
                            Text(stringResource(R.string.open_failed_title), style = MaterialTheme.typography.headlineSmall)
                            Text(stringResource(if (r is OpenResult.KeyUnavailable) R.string.key_unavailable else R.string.open_failed_body))
                            Button({ attempt++ }) { Text(stringResource(R.string.try_again)) }
                        }
                    }
                }
            } }
        }
    }
}
