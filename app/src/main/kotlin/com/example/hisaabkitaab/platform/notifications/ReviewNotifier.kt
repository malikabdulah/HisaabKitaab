package com.example.hisaabkitaab.platform.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.HisaabApp
import com.example.hisaabkitaab.app.MainActivity
import com.example.hisaabkitaab.app.OpenResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Quiet prompts with no amount, merchant or account, so nothing leaks onto a lock screen. */
object ReviewNotifier {
    private const val CHANNEL = "capture"
    const val EXTRA_DRAFT = "draft"

    fun show(context: Context, draftId: String) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName(context.getString(R.string.channel_capture)).build())
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        // The data URI makes each PendingIntent unique; the draft ID is the only thing carried.
        val uri = android.net.Uri.fromParts("hisaab-draft", draftId, null)
        val review = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_REVIEW).setData(uri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
        val ignore = PendingIntent.getBroadcast(context, 0, Intent(context, IgnoreDraftReceiver::class.java).setData(uri).putExtra(EXTRA_DRAFT, draftId), flags)
        manager.notify(draftId, 1, NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notify_title)).setContentText(context.getString(R.string.notify_text))
            .setContentIntent(review).setAutoCancel(true).setSilent(true).setGroup(CHANNEL).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0, context.getString(R.string.review), review)
            .addAction(NotificationCompat.Action.Builder(0, context.getString(R.string.ignore), ignore).setAuthenticationRequired(true).build())
            .build())
    }
    fun cancel(context: Context, draftId: String) = NotificationManagerCompat.from(context).cancel(draftId, 1)
}

/** Not exported. Only a still-pending draft can change. */
class IgnoreDraftReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(ReviewNotifier.EXTRA_DRAFT) ?: return
        val app = context.applicationContext as HisaabApp
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { (app.open() as? OpenResult.Ready)?.services?.capture?.ignore(id); ReviewNotifier.cancel(app, id) } finally { result.finish() }
        }
    }
}
