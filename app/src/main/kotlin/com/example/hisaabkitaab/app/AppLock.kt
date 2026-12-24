package com.example.hisaabkitaab.app

import android.content.Context
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import com.example.hisaabkitaab.R
import kotlinx.coroutines.flow.MutableStateFlow

/** Gates the UI with the device's own authentication. It never stores a PIN and does not guard the key. */
class AppLock(private val context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    val enabled = MutableStateFlow(prefs.getBoolean(KEY, false))
    val locked = MutableStateFlow(enabled.value) // Always locked after a process restart.
    private var leftAt = 0L

    fun available() = BiometricManager.from(context).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS
    fun onBackground() { leftAt = SystemClock.elapsedRealtime() }
    fun onForeground() {
        if (enabled.value && leftAt != 0L && SystemClock.elapsedRealtime() - leftAt >= TIMEOUT_MS) locked.value = true
    }
    fun reset() { enabled.value = false; locked.value = false }

    fun prompt(activity: FragmentActivity) = authenticate(activity) { locked.value = false }

    /** Turning the lock on or off both require authentication. */
    fun setEnabled(activity: FragmentActivity, value: Boolean) = authenticate(activity) {
        prefs.edit { putBoolean(KEY, value) }; enabled.value = value
    }

    fun authenticate(activity: FragmentActivity, onSuccess: () -> Unit) {
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(activity.getString(R.string.app_name))
            .setSubtitle(activity.getString(R.string.unlock_reason)).setAllowedAuthenticators(AUTH).build())
    }

    private companion object { const val KEY = "app_lock"; const val TIMEOUT_MS = 60_000L; const val AUTH = BIOMETRIC_WEAK or DEVICE_CREDENTIAL }
}
