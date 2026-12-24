package com.example.hisaabkitaab.platform.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.HisaabApp
import com.example.hisaabkitaab.app.MainActivity
import com.example.hisaabkitaab.app.OpenResult
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.data.repository.AddType
import com.example.hisaabkitaab.feature.PlanView
import com.example.hisaabkitaab.feature.planFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Home screen widgets. Each tap opens the app, so the app lock still applies. */
object Widgets {
    private fun open(context: Context, request: Int, action: String?, type: AddType? = null): PendingIntent = PendingIntent.getActivity(context, request,
        Intent(context, MainActivity::class.java).setAction(action ?: Intent.ACTION_MAIN).apply { type?.let { putExtra(MainActivity.EXTRA_TYPE, it.name) } }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun quick(context: Context) = RemoteViews(context.packageName, R.layout.widget_quick).apply {
        setOnClickPendingIntent(R.id.add_expense, open(context, 11, MainActivity.ACTION_ADD, AddType.EXPENSE))
        setOnClickPendingIntent(R.id.add_income, open(context, 12, MainActivity.ACTION_ADD, AddType.INCOME))
        setOnClickPendingIntent(R.id.add_transfer, open(context, 13, MainActivity.ACTION_ADD, AddType.TRANSFER))
    }

    /** Amounts appear only if the user opted in and is not hiding amounts in the app. */
    fun summary(context: Context, plan: PlanView?) = RemoteViews(context.packageName, R.layout.widget_summary).apply {
        val show = plan != null && mayShow(context)
        setTextViewText(R.id.per_day, if (show) formatPkr(plan!!.plan.daily) else context.getString(R.string.hidden_amount))
        setTextViewText(R.id.available, if (show) context.getString(R.string.widget_available, formatPkr(plan!!.plan.available)) else context.getString(R.string.widget_open))
        setOnClickPendingIntent(R.id.root, open(context, 14, null)); setOnClickPendingIntent(R.id.add_expense, open(context, 11, MainActivity.ACTION_ADD, AddType.EXPENSE))
    }

    private fun mayShow(context: Context) = (context.applicationContext as HisaabApp).ui.run { widgetAmounts.value && !hideAmounts.value }

    fun update(context: Context, plan: PlanView?) {
        val m = AppWidgetManager.getInstance(context) ?: return
        m.getAppWidgetIds(ComponentName(context, SummaryWidget::class.java)).takeIf { it.isNotEmpty() }?.let { m.updateAppWidget(it, summary(context, plan)) }
    }

    /** For when the process was started by the system. The ledger is not opened unless amounts may be shown. */
    suspend fun refresh(context: Context) {
        val app = context.applicationContext as HisaabApp
        val plan = if (mayShow(context)) (app.open() as? OpenResult.Ready)?.services?.let { planFlow(it.db, app.ui.startDay).first() } else null
        update(context, plan)
    }
}

class QuickAddWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = manager.updateAppWidget(ids, Widgets.quick(context))
}

class SummaryWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch { try { Widgets.refresh(context) } finally { pending.finish() } }
    }
}
