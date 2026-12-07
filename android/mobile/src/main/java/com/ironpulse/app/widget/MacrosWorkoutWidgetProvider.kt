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

/**
 * Widget 2: Live Daily Calories, Protein/Carbs/Fat, Workout Done Today badge,
 * compact Watch/Fitbit strip, and quick Scan / Workout / Refresh actions.
 */
class MacrosWorkoutWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext ?: context
        val data = WidgetDataBuilder.buildMacrosWorkoutWidgetData(LocalStore(appContext))
        val views = buildRemoteViews(appContext, data)
        for (id in appWidgetIds) {
            runCatching { appWidgetManager.updateAppWidget(id, views) }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_MACROS) {
            val appContext = context.applicationContext ?: context
            IronPulseWidgetUpdater.refreshMacrosWidgets(appContext)
        }
    }

    companion object {
        const val ACTION_REFRESH_MACROS = "com.ironpulse.widget.ACTION_REFRESH_MACROS"

        private const val RC_OPEN_MEALS = 2000
        private const val RC_OPEN_SCANNER = 2001
        private const val RC_OPEN_WORKOUT = 2002
        private const val RC_REFRESH_MACROS = 2003
        private const val RC_OPEN_BIOMETRICS = 2004

        private const val COLOR_EMERALD = 0xFF10B981.toInt()
        private const val COLOR_ORANGE = 0xFFFB923C.toInt()
        private const val COLOR_CORAL = 0xFFF43F5E.toInt()
        private const val COLOR_MUTED = 0xFF94A3B8.toInt()

        fun updateAllWidgets(context: Context) {
            val appContext = context.applicationContext ?: context
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, MacrosWorkoutWidgetProvider::class.java),
            )
            if (ids == null || ids.isEmpty()) return
            val data = WidgetDataBuilder.buildMacrosWorkoutWidgetData(LocalStore(appContext))
            val views = buildRemoteViews(appContext, data)
            for (id in ids) {
                runCatching { manager.updateAppWidget(id, views) }
            }
        }

        fun buildRemoteViews(context: Context, data: MacrosWorkoutWidgetData): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_macros_workout)

            views.setTextViewText(R.id.macros_calories_text, data.caloriesText)
            views.setTextViewText(R.id.macros_calories_delta, data.caloriesDeltaText)
            views.setTextColor(
                R.id.macros_calories_delta,
                if (data.isOverCalories) COLOR_CORAL else COLOR_EMERALD,
            )
            views.setProgressBar(
                R.id.macros_calories_progress,
                100,
                data.caloriesProgressPercent,
                false,
            )

            views.setTextViewText(R.id.macros_protein_chip, data.proteinText)
            views.setTextViewText(R.id.macros_carbs_chip, data.carbsText)
            views.setTextViewText(R.id.macros_fat_chip, data.fatText)

            views.setTextViewText(R.id.macros_workout_badge, data.workoutBadgeText)
            val (badgeColor, badgeBg) = when (data.workoutBadgeState) {
                WorkoutBadgeState.LIVE -> COLOR_CORAL to R.drawable.widget_bg_pill_coral
                WorkoutBadgeState.DONE_TODAY -> COLOR_EMERALD to R.drawable.widget_bg_pill_emerald
                WorkoutBadgeState.PLANNED -> COLOR_ORANGE to R.drawable.widget_bg_pill_orange
                WorkoutBadgeState.IDLE -> COLOR_MUTED to R.drawable.widget_bg_pill
            }
            views.setTextColor(R.id.macros_workout_badge, badgeColor)
            views.setInt(R.id.macros_workout_badge, "setBackgroundResource", badgeBg)

            views.setTextViewText(R.id.macros_biometrics_strip, data.biometricsStripText)

            val openMealsPi = IronPulseDeepLinks.createActivityPendingIntent(
                context = context,
                destination = IronPulseDeepLinks.DEST_MEALS,
                requestCode = RC_OPEN_MEALS,
            )
            val openScannerPi = IronPulseDeepLinks.createActivityPendingIntent(
                context = context,
                destination = IronPulseDeepLinks.DEST_BARCODE_SCANNER,
                requestCode = RC_OPEN_SCANNER,
            )
            val openWorkoutPi = IronPulseDeepLinks.createActivityPendingIntent(
                context = context,
                destination = IronPulseDeepLinks.DEST_WORKOUT,
                requestCode = RC_OPEN_WORKOUT,
            )
            val openBiometricsPi = IronPulseDeepLinks.createActivityPendingIntent(
                context = context,
                destination = IronPulseDeepLinks.DEST_BIOMETRICS,
                requestCode = RC_OPEN_BIOMETRICS,
            )

            views.setOnClickPendingIntent(R.id.macros_header, openMealsPi)
            views.setOnClickPendingIntent(R.id.macros_calories_text, openMealsPi)
            views.setOnClickPendingIntent(R.id.macros_pcf_row, openMealsPi)
            views.setOnClickPendingIntent(R.id.macros_workout_badge, openWorkoutPi)
            views.setOnClickPendingIntent(R.id.macros_biometrics_strip, openBiometricsPi)
            views.setOnClickPendingIntent(R.id.btn_macros_scan, openScannerPi)
            views.setOnClickPendingIntent(R.id.btn_macros_workout, openWorkoutPi)

            val refreshIntent = Intent(context, MacrosWorkoutWidgetProvider::class.java).apply {
                action = ACTION_REFRESH_MACROS
            }
            val refreshPi = PendingIntent.getBroadcast(
                context,
                RC_REFRESH_MACROS,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.btn_macros_refresh, refreshPi)

            return views
        }
    }
}
