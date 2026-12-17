package com.ironpulse.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.ironpulse.app.R
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.StoreChange
import com.ironpulse.app.data.StoreSyncBus
import kotlinx.coroutines.launch

/**
 * Widget 1: Interactive Water Intake home-screen widget (+250ml, +500ml, +1L, -250 undo).
 */
class WaterWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext ?: context
        val data = WidgetDataBuilder.buildWaterWidgetData(LocalStore(appContext))
        val views = buildRemoteViews(appContext, data)
        for (id in appWidgetIds) {
            runCatching { appWidgetManager.updateAppWidget(id, views) }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_ADD_WATER) {
            val delta = intent.getIntExtra(EXTRA_DELTA_ML, 0)
            if (delta !in ALLOWED_DELTAS_ML) return
            val appContext = context.applicationContext ?: context
            val (updated, newMl) = LocalStore(appContext).addWaterMlAtomic(delta)
            StoreSyncBus.emit(StoreChange.SETTINGS)
            IronPulseWidgetUpdater.refreshWaterWidgets(appContext)
            if (updated.writeFoodToHealthConnect) {
                val version = System.currentTimeMillis()
                val dateKey = java.time.LocalDate.now().toString()
                val pending = runCatching { goAsync() }.getOrNull()
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    try {
                        com.ironpulse.app.data.HealthConnectSyncManager.writeWaterTotal(appContext, dateKey, newMl, version)
                    } finally {
                        runCatching { pending?.finish() }
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_ADD_WATER = "com.ironpulse.widget.ACTION_ADD_WATER"
        const val EXTRA_DELTA_ML = "com.ironpulse.widget.EXTRA_DELTA_ML"
        val ALLOWED_DELTAS_ML: Set<Int> = setOf(-250, 250, 500, 1000)

        private const val RC_OPEN_HYDRATION = 1000
        private const val RC_MINUS_250 = 1001
        private const val RC_PLUS_250 = 1002
        private const val RC_PLUS_500 = 1003
        private const val RC_PLUS_1000 = 1004

        private const val COLOR_CYAN = 0xFF22D3EE.toInt()
        private const val COLOR_EMERALD = 0xFF10B981.toInt()
        private const val COLOR_MUTED = 0xFF94A3B8.toInt()

        fun updateAllWidgets(context: Context) {
            val appContext = context.applicationContext ?: context
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(ComponentName(appContext, WaterWidgetProvider::class.java))
            if (ids == null || ids.isEmpty()) return
            val data = WidgetDataBuilder.buildWaterWidgetData(LocalStore(appContext))
            val views = buildRemoteViews(appContext, data)
            for (id in ids) {
                runCatching { manager.updateAppWidget(id, views) }
            }
        }

        fun buildRemoteViews(context: Context, data: WaterWidgetData): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_water)
            views.setTextViewText(R.id.water_amount_text, data.amountText)
            views.setTextViewText(R.id.water_percent_badge, data.percentText)
            views.setTextViewText(R.id.water_remaining_text, data.remainingText)
            views.setProgressBar(R.id.water_progress, 100, data.progressPercent, false)

            views.setTextColor(
                R.id.water_percent_badge,
                if (data.goalReached) COLOR_EMERALD else COLOR_CYAN,
            )
            views.setInt(
                R.id.water_percent_badge,
                "setBackgroundResource",
                if (data.goalReached) R.drawable.widget_bg_pill_emerald else R.drawable.widget_bg_pill,
            )
            views.setTextColor(
                R.id.water_remaining_text,
                if (data.goalReached) COLOR_EMERALD else COLOR_MUTED,
            )

            val openHydrationPi = IronPulseDeepLinks.createActivityPendingIntent(
                context = context,
                destination = IronPulseDeepLinks.DEST_HYDRATION,
                requestCode = RC_OPEN_HYDRATION,
            )
            views.setOnClickPendingIntent(R.id.water_header, openHydrationPi)
            views.setOnClickPendingIntent(R.id.water_stats_row, openHydrationPi)

            views.setOnClickPendingIntent(
                R.id.btn_water_minus_250,
                createAddWaterPendingIntent(context, -250, RC_MINUS_250),
            )
            views.setOnClickPendingIntent(
                R.id.btn_water_plus_250,
                createAddWaterPendingIntent(context, 250, RC_PLUS_250),
            )
            views.setOnClickPendingIntent(
                R.id.btn_water_plus_500,
                createAddWaterPendingIntent(context, 500, RC_PLUS_500),
            )
            views.setOnClickPendingIntent(
                R.id.btn_water_plus_1000,
                createAddWaterPendingIntent(context, 1000, RC_PLUS_1000),
            )
            return views
        }

        private fun createAddWaterPendingIntent(
            context: Context,
            deltaMl: Int,
            requestCode: Int,
        ): PendingIntent {
            val intent = Intent(context, WaterWidgetProvider::class.java).apply {
                action = ACTION_ADD_WATER
                putExtra(EXTRA_DELTA_ML, deltaMl)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
