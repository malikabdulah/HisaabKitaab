package com.example.hisaabkitaab.platform.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.example.hisaabkitaab.app.HisaabApp
import com.example.hisaabkitaab.app.OpenResult
import com.example.hisaabkitaab.data.local.Channel as AlertChannel
import com.example.hisaabkitaab.data.repository.CaptureResult
import com.example.hisaabkitaab.domain.capture.SmsSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Reads notifications only from apps and SMS senders the user chose, and only while capture is switched on. */
class CaptureListenerService : NotificationListenerService() {
    private class Alert(val packageName: String, val key: String, val text: String, val at: Long, val sender: String? = null)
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
        val sms = app.capture.readsSmsFrom(sbn.packageName)
        if (!sms && !app.capture.allows(sbn.packageName)) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || sbn.isOngoing) return
        if (sms) return acceptSms(sbn, n)
        val x = n.extras ?: return
        val body = x.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: x.getCharSequence(Notification.EXTRA_TEXT) ?: return
        val title = x.getCharSequence(Notification.EXTRA_TITLE)?.take(100) ?: ""
        queue.trySend(Alert(sbn.packageName, "${sbn.key}|${n.`when`}", "$title. ${body.take(900)}", sbn.postTime))
    }

    /** The sender is checked before a message's text is used. Group chats and the user's own replies are never read. */
    private fun acceptSms(sbn: StatusBarNotification, n: Notification) {
        // The sender is not added to the text: a short code such as 8001 beside "PKR" would read as an amount.
        fun offer(sender: String, key: String, text: CharSequence, at: Long) {
            queue.trySend(Alert(sbn.packageName, key, text.take(900).toString(), at, sender))
        }
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        if (style != null) {
            if (style.isGroupConversation) return
            for (m in style.messages) {
                val sender = m.person?.name?.toString() ?: continue
                if (!app.capture.allowsSender(sender)) continue
                // One notification can hold several messages and is posted again for each, so each message has its own key.
                offer(sender, "sms|${SmsSender.normalize(sender)}|${m.timestamp}", m.text ?: continue, m.timestamp.takeIf { it > 0 } ?: sbn.postTime)
            }
            return
        }
        val x = n.extras ?: return
        val sender = x.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        if (!app.capture.allowsSender(sender)) return
        // Not the notification's own key: some SMS apps post it again under a new one when another person writes.
        offer(sender, "sms|${SmsSender.normalize(sender)}|${n.`when`}", SmsSender.newest(x.getCharSequence(Notification.EXTRA_TEXT), x.getCharSequence(Notification.EXTRA_BIG_TEXT)) ?: return, sbn.postTime)
    }

    private suspend fun process(a: Alert) {
        if (if (a.sender != null) !app.capture.allowsSender(a.sender) else !app.capture.allows(a.packageName)) return // Consent may have been withdrawn while queued.
        val services = (app.open() as? OpenResult.Ready)?.services ?: return
        val r = services.capture.ingest(a.packageName, a.key, a.text, a.at, if (a.sender != null) AlertChannel.SMS else AlertChannel.NOTIFICATION)
        if (r is CaptureResult.Drafted && !r.balanceOnly) ReviewNotifier.show(this, r.id)
    }
}
