package com.ironpulse.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import com.ironpulse.app.R
import com.ironpulse.app.data.LocalStore

/**
 * Training widget: week streak, workouts done this week against the goal, today's routine (or the
 * next one on a rest day) and a button that starts it. While a workout is running the button
 * resumes it instead.
 */
class TrainingWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext ?: context
        val views = buildRemoteViews(appContext, TrainingWidgetDataBuilder.build(LocalStore(appContext)))
        for (id in appWidgetIds) runCatching { appWidgetManager.updateAppWidget(id, views) }
    }

    companion object {
        private const val RC_OPEN_WORKOUT = 1500
        private const val RC_BUTTON = 1501

        private const val COLOR_EMERALD = 0xFF10B981.toInt()
        private const val COLOR_ORANGE = 0xFFFB923C.toInt()
        private const val COLOR_CORAL = 0xFFF43F5E.toInt()
        private const val COLOR_CYAN = 0xFF22D3EE.toInt()
        private const val COLOR_MUTED = 0xFF94A3B8.toInt()
        private const val COLOR_TEXT = 0xFFF4F7FC.toInt()

        fun updateAllWidgets(context: Context) {
            val appContext = context.applicationContext ?: context
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(ComponentName(appContext, TrainingWidgetProvider::class.java))
            if (ids == null || ids.isEmpty()) return
            val views = buildRemoteViews(appContext, TrainingWidgetDataBuilder.build(LocalStore(appContext)))
            for (id in ids) runCatching { manager.updateAppWidget(id, views) }
        }

        fun buildRemoteViews(context: Context, data: TrainingWidgetData): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_training)

            views.setTextViewText(R.id.training_streak_text, data.streakText)
            views.setTextColor(R.id.training_streak_text, if (data.hasStreak) COLOR_ORANGE else COLOR_MUTED)

            views.setTextViewText(R.id.training_week_text, data.weekText)
            views.setTextColor(R.id.training_week_text, if (data.weekGoalReached) COLOR_EMERALD else COLOR_TEXT)
            views.setProgressBar(R.id.training_week_progress, 100, data.weekProgressPercent, false)

            views.setTextViewText(R.id.training_headline, data.headlineText)
            views.setTextColor(
                R.id.training_headline,
                when (data.state) {
                    TrainingWidgetState.ACTIVE -> COLOR_CORAL
                    TrainingWidgetState.DONE_TODAY -> COLOR_EMERALD
                    TrainingWidgetState.REST_DAY, TrainingWidgetState.NO_PLAN -> COLOR_MUTED
                    TrainingWidgetState.TRAINING_DAY -> COLOR_TEXT
                },
            )
            views.setTextViewText(R.id.training_detail, data.detailText)

            views.setTextViewText(R.id.btn_training_start, data.buttonText)
            val (buttonColor, buttonBg) = when (data.state) {
                TrainingWidgetState.ACTIVE -> COLOR_CORAL to R.drawable.widget_bg_pill_coral
                TrainingWidgetState.TRAINING_DAY -> COLOR_EMERALD to R.drawable.widget_bg_pill_emerald
                TrainingWidgetState.DONE_TODAY, TrainingWidgetState.REST_DAY -> COLOR_ORANGE to R.drawable.widget_bg_pill_orange
                TrainingWidgetState.NO_PLAN -> COLOR_CYAN to R.drawable.widget_bg_pill_cyan
            }
            views.setTextColor(R.id.btn_training_start, buttonColor)
            views.setInt(R.id.btn_training_start, "setBackgroundResource", buttonBg)

            val openWorkoutPi = IronPulseDeepLinks.createActivityPendingIntent(
                context = context,
                destination = IronPulseDeepLinks.DEST_WORKOUT,
                requestCode = RC_OPEN_WORKOUT,
            )
            val buttonPi = IronPulseDeepLinks.createActivityPendingIntent(
                context = context,
                destination = data.startRoutineId
                    ?.let { IronPulseDeepLinks.startRoutineDestination(it) }
                    ?: IronPulseDeepLinks.DEST_WORKOUT,
                requestCode = RC_BUTTON,
            )
            views.setOnClickPendingIntent(R.id.training_header, openWorkoutPi)
            views.setOnClickPendingIntent(R.id.training_week_text, openWorkoutPi)
            views.setOnClickPendingIntent(R.id.training_routine_info, openWorkoutPi)
            views.setOnClickPendingIntent(R.id.btn_training_start, buttonPi)

            return views
        }
    }
}
