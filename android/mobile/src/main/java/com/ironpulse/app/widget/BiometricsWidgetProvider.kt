package com.ironpulse.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.ironpulse.app.R
import com.ironpulse.app.data.BiometricsSyncCoordinator
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.service.BiometricsSyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Widget 4: Live Watch & Fitbit Air Biometrics widget (Steps, Heart Rate, Active Calories,
 * Sleep, Readiness) with 1-tap async Sync button.
 */
class BiometricsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext ?: context
        val data = WidgetDataBuilder.buildBiometricsWidgetData(LocalStore(appContext))
        val views = buildRemoteViews(appContext, data)
        for (id in appWidgetIds) {
            runCatching { appWidgetManager.updateAppWidget(id, views) }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_SYNC_BIOMETRICS) {
            val appContext = context.applicationContext ?: context
            updateAllWidgets(appContext, isSyncing = true)

            val pendingResult: PendingResult? = goAsync()
            syncScope.launch {
                try {
                    withTimeout(SYNC_TIMEOUT_MS) {
                        BiometricsSyncCoordinator.syncAll(appContext, triggerWatchPull = true)
                    }
                } catch (_: Throwable) {
                    // Enqueue a resilient WorkManager sync fallback if inline sync times out or fails.
                    BiometricsSyncScheduler.enqueueImmediateSync(appContext)
                } finally {
                    IronPulseWidgetUpdater.refreshBiometricsWidgets(appContext)
                    IronPulseWidgetUpdater.refreshMacrosWidgets(appContext)
                    runCatching { pendingResult?.finish() }
                }
            }
        }
    }

    companion object {
        const val ACTION_SYNC_BIOMETRICS = "com.ironpulse.widget.ACTION_SYNC_BIOMETRICS"

        private const val SYNC_TIMEOUT_MS = 10_000L
        private const val RC_OPEN_BIOMETRICS = 4000
        private const val RC_SYNC_BIOMETRICS = 4001

        private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun updateAllWidgets(context: Context, isSyncing: Boolean = false) {
            val appContext = context.applicationContext ?: context
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, BiometricsWidgetProvider::class.java),
            )
            if (ids == null || ids.isEmpty()) return
            val data = WidgetDataBuilder.buildBiometricsWidgetData(
                store = LocalStore(appContext),
                isSyncing = isSyncing,
            )
            val views = buildRemoteViews(appContext, data)
            for (id in ids) {
                runCatching { manager.updateAppWidget(id, views) }
            }
        }

        fun buildRemoteViews(context: Context, data: BiometricsWidgetData): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_biometrics)

            views.setTextViewText(R.id.biometrics_source_status, data.statusText)
            views.setTextViewText(R.id.biometrics_steps_text, data.stepsText)
            views.setTextViewText(R.id.biometrics_steps_pct, data.stepsPercentText)
            views.setProgressBar(R.id.biometrics_steps_progress, 100, data.stepsPercent, false)

            views.setTextViewText(R.id.biometrics_hr_value, data.hrText)
            views.setTextViewText(R.id.biometrics_hr_label, data.hrLabel)
            views.setTextViewText(R.id.biometrics_kcal_value, data.activeKcalText)
            views.setTextViewText(R.id.biometrics_kcal_label, data.activeKcalLabel)
            views.setTextViewText(R.id.biometrics_sleep_value, data.sleepText)
            views.setTextViewText(R.id.biometrics_readiness_value, data.readinessText)
            views.setTextViewText(
                R.id.btn_biometrics_sync,
                if (data.isSyncing) "Syncing…" else "↻ Sync",
            )

            val openBiometricsPi = IronPulseDeepLinks.createActivityPendingIntent(
                context = context,
                destination = IronPulseDeepLinks.DEST_BIOMETRICS,
                requestCode = RC_OPEN_BIOMETRICS,
            )
            views.setOnClickPendingIntent(R.id.biometrics_header, openBiometricsPi)
            views.setOnClickPendingIntent(R.id.biometrics_body, openBiometricsPi)

            val syncIntent = Intent(context, BiometricsWidgetProvider::class.java).apply {
                action = ACTION_SYNC_BIOMETRICS
            }
            val syncPi = PendingIntent.getBroadcast(
                context,
                RC_SYNC_BIOMETRICS,
                syncIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.btn_biometrics_sync, syncPi)

            return views
        }
    }
}
