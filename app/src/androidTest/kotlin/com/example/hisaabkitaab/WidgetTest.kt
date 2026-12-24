package com.example.hisaabkitaab

import android.app.Instrumentation
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.app.HisaabApp
import com.example.hisaabkitaab.app.MainActivity
import com.example.hisaabkitaab.data.local.PlanSettingEntity
import com.example.hisaabkitaab.domain.budget.PlanInputs
import com.example.hisaabkitaab.domain.budget.SpendingPlan
import com.example.hisaabkitaab.feature.PlanView
import com.example.hisaabkitaab.platform.widgets.Widgets
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Renders the real widget layouts and presses their buttons. */
@RunWith(AndroidJUnit4::class)
class WidgetTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context: Context = inst.targetContext
    private val ui = (context.applicationContext as HisaabApp).ui
    private val plan = PlanView(PlanInputs(0, 0, 0, 0, 0, 0, null), SpendingPlan(1_330_000, 0, 8, 166_250, false), 0, PlanSettingEntity(), false, 0)
    @After fun reset() { ui.setWidgetAmounts(false); ui.setHideAmounts(false) }
    private fun render(v: RemoteViews): View { lateinit var r: View; inst.runOnMainSync { r = v.apply(context, FrameLayout(context)) }; return r }
    private fun texts() = render(Widgets.summary(context, plan)).let { v -> listOf(R.id.per_day, R.id.available).map { v.findViewById<TextView>(it).text.toString() } }

    @Test fun amountsNeedOptInAndRespectHiding() {
        ui.setWidgetAmounts(false); assertFalse(texts().any { t -> t.any(Char::isDigit) })
        ui.setWidgetAmounts(true); assertEquals("Rs. 1,662.50", texts()[0]); assertTrue(texts()[1].contains("13,300"))
        ui.setHideAmounts(true); assertFalse(texts().any { t -> t.any(Char::isDigit) })
    }
    @Test fun quickAddButtonsOpenTheRightForm() {
        val v = render(Widgets.quick(context))
        listOf(R.id.add_expense to "EXPENSE", R.id.add_income to "INCOME", R.id.add_transfer to "TRANSFER").forEach { (id, type) ->
            val monitor = Instrumentation.ActivityMonitor(MainActivity::class.java.name, null, false); inst.addMonitor(monitor)
            inst.runOnMainSync { assertTrue(v.findViewById<View>(id).performClick()) }
            val a = inst.waitForMonitorWithTimeout(monitor, 8_000); inst.removeMonitor(monitor)
            assertNotNull(type, a); assertEquals(MainActivity.ACTION_ADD, a.intent.action); assertEquals(type, a.intent.getStringExtra(MainActivity.EXTRA_TYPE))
            inst.runOnMainSync { a.finish() }; inst.waitForIdleSync()
        }
    }
}
