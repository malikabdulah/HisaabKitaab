package com.example.hisaabkitaab.platform.background

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.HisaabApp
import com.example.hisaabkitaab.app.MainActivity
import com.example.hisaabkitaab.app.OpenResult
import com.example.hisaabkitaab.data.local.AppDatabase
import com.example.hisaabkitaab.data.local.DueReminderEntity
import com.example.hisaabkitaab.data.local.RecurringStatus
import com.example.hisaabkitaab.data.local.dueItems
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** One inexact daily check. No exact alarms and no foreground service. */
object DueReminders {
    private const val WORK = "due-reminders"

    /** Runs only while some item wants a reminder. */
    suspend fun sync(context: Context, db: AppDatabase) {
        val work = WorkManager.getInstance(context)
        if (db.recurring().allItems().none { it.status == RecurringStatus.ACTIVE && it.remindDaysBefore != null }) { work.cancelUniqueWork(WORK); return }
        val now = LocalDateTime.now()
        val nine = now.toLocalDate().atTime(9, 0).let { if (it > now) it else it.plusDays(1) }
        work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<DueReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(Duration.between(now, nine).toMillis(), TimeUnit.MILLISECONDS).build())
    }
    fun cancel(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(WORK) }

    /** Due dates that have reached their reminder day and have not been announced yet. */
    suspend fun pending(db: AppDatabase, today: LocalDate): List<DueReminderEntity> {
        val seen = db.recurring().reminded().toHashSet()
        return dueItems(db.recurring().allItems(), db.recurring().resolvedNow(), today.plusDays(7))
            .filter { d -> d.item.remindDaysBefore?.let { d.dueDay - it <= today.toEpochDay() } == true }
            .map { DueReminderEntity(it.item.id, it.dueDay) }.filter { it !in seen }
    }

    suspend fun check(context: Context, db: AppDatabase, today: LocalDate = LocalDate.now()) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val fresh = pending(db, today).ifEmpty { return }
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(NotificationChannelCompat.Builder("due", NotificationManagerCompat.IMPORTANCE_LOW).setName(context.getString(R.string.channel_due)).build())
        val open = PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_DUE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(2, NotificationCompat.Builder(context, "due").setSmallIcon(R.drawable.ic_notification).setContentTitle(context.getString(R.string.due_notify_title))
            .setContentText(context.getString(R.string.notify_text)).setContentIntent(open).setAutoCancel(true).setSilent(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build())
        db.recurring().markReminded(fresh)
    }
}

class DueReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val services = ((applicationContext as HisaabApp).open() as? OpenResult.Ready)?.services ?: return Result.success() // Try again tomorrow.
        DueReminders.check(applicationContext, services.db)
        return Result.success()
    }
}
