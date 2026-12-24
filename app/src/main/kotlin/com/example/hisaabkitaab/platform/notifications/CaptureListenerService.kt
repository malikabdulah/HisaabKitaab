package com.example.hisaabkitaab.platform.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.hisaabkitaab.app.HisaabApp
import com.example.hisaabkitaab.app.OpenResult
import com.example.hisaabkitaab.data.repository.CaptureResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Reads notifications only from apps the user chose, and only while capture is switched on. */
class CaptureListenerService : NotificationListenerService() {
    private class Alert(val packageName: String, val key: String, val text: String, val at: Long)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<Alert>(100, BufferOverflow.DROP_OLDEST)
    private val app get() = application as HisaabApp

    override fun onCreate() {
        super.onCreate()
        scope.launch { for (a in queue) try { process(a) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { /* Never log alert content. */ } }
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    override fun onListenerConnected() { try { activeNotifications?.forEach(::accept) } catch (_: RuntimeException) { } }
    override fun onNotificationPosted(sbn: StatusBarNotification?) { sbn?.let(::accept) }

    private fun accept(sbn: StatusBarNotification) {
        // The source check comes before any content is touched.
        if (!app.capture.allows(sbn.packageName)) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || sbn.isOngoing) return
        val x = n.extras ?: return
        val body = x.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: x.getCharSequence(Notification.EXTRA_TEXT) ?: return
        val title = x.getCharSequence(Notification.EXTRA_TITLE)?.take(100) ?: ""
        queue.trySend(Alert(sbn.packageName, "${sbn.key}|${n.`when`}", "$title. ${body.take(900)}", sbn.postTime))
    }

    private suspend fun process(a: Alert) {
        if (!app.capture.allows(a.packageName)) return // Consent may have been withdrawn while queued.
        val services = (app.open() as? OpenResult.Ready)?.services ?: return
        val r = services.capture.ingest(a.packageName, a.key, a.text, a.at)
        if (r is CaptureResult.Drafted) ReviewNotifier.show(this, r.id)
    }
}
