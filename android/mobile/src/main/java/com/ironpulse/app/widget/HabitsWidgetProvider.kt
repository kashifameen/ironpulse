package com.ironpulse.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.ironpulse.app.R
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.StoreChange
import com.ironpulse.app.data.StoreSyncBus

/**
 * Widget 3: Interactive Daily Reminders & Habits checklist using 6 static RemoteViews rows
 * for instant toggles and maximum launcher compatibility.
 */
class HabitsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext ?: context
        val data = WidgetDataBuilder.buildHabitsWidgetData(LocalStore(appContext))
        val views = buildRemoteViews(appContext, data)
        for (id in appWidgetIds) {
            runCatching { appWidgetManager.updateAppWidget(id, views) }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_HABIT) {
            val habitId = intent.getStringExtra(EXTRA_HABIT_ID)?.takeIf { it.isNotBlank() } ?: return
            val appContext = context.applicationContext ?: context
            val store = LocalStore(appContext)
            // Validate ID exists before mutating storage (hardens exported receiver).
            if (store.loadDailyReminders().none { it.id == habitId }) return
            store.toggleReminderCompletionAtomic(habitId)
            StoreSyncBus.emit(StoreChange.REMINDERS)
            IronPulseWidgetUpdater.refreshHabitsWidgets(appContext)
        }
    }

    companion object {
        const val ACTION_TOGGLE_HABIT = "com.ironpulse.widget.ACTION_TOGGLE_HABIT"
        const val EXTRA_HABIT_ID = "com.ironpulse.widget.EXTRA_HABIT_ID"
        const val MAX_SLOTS = WidgetDataBuilder.MAX_VISIBLE_HABITS

        private const val RC_OPEN_STUDIO = 3000
        private const val RC_TOGGLE_BASE = 3100

        private const val COLOR_PRIMARY = 0xFFF4F7FC.toInt()
        private const val COLOR_MUTED = 0xFF94A3B8.toInt()
        private const val COLOR_EMERALD = 0xFF10B981.toInt()

        private val ROW_IDS = intArrayOf(
            R.id.habit_row_0,
            R.id.habit_row_1,
            R.id.habit_row_2,
            R.id.habit_row_3,
            R.id.habit_row_4,
            R.id.habit_row_5,
        )
        private val CHECK_IDS = intArrayOf(
            R.id.habit_check_0,
            R.id.habit_check_1,
            R.id.habit_check_2,
            R.id.habit_check_3,
            R.id.habit_check_4,
            R.id.habit_check_5,
        )
        private val EMOJI_IDS = intArrayOf(
            R.id.habit_emoji_0,
            R.id.habit_emoji_1,
            R.id.habit_emoji_2,
            R.id.habit_emoji_3,
            R.id.habit_emoji_4,
            R.id.habit_emoji_5,
        )
        private val TITLE_IDS = intArrayOf(
            R.id.habit_title_0,
            R.id.habit_title_1,
            R.id.habit_title_2,
            R.id.habit_title_3,
            R.id.habit_title_4,
            R.id.habit_title_5,
        )

        fun updateAllWidgets(context: Context) {
            val appContext = context.applicationContext ?: context
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(ComponentName(appContext, HabitsWidgetProvider::class.java))
            if (ids == null || ids.isEmpty()) return
            val data = WidgetDataBuilder.buildHabitsWidgetData(LocalStore(appContext))
            val views = buildRemoteViews(appContext, data)
            for (id in ids) {
                runCatching { manager.updateAppWidget(id, views) }
            }
        }

        fun buildRemoteViews(context: Context, data: HabitsWidgetData): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_habits)

            val allDone = data.totalEnabledCount > 0 && data.completedCount == data.totalEnabledCount
            views.setTextViewText(R.id.habits_counter, data.counterText)
            views.setTextColor(
                R.id.habits_counter,
                if (allDone) COLOR_EMERALD else COLOR_PRIMARY,
            )
            views.setInt(
                R.id.habits_counter,
                "setBackgroundResource",
                if (allDone) R.drawable.widget_bg_pill_emerald else R.drawable.widget_bg_pill,
            )

            val openStudioPi = IronPulseDeepLinks.createActivityPendingIntent(
                context = context,
                destination = IronPulseDeepLinks.DEST_WIDGETS_STUDIO,
                requestCode = RC_OPEN_STUDIO,
            )
            views.setOnClickPendingIntent(R.id.habits_header, openStudioPi)
            views.setOnClickPendingIntent(R.id.btn_habits_add, openStudioPi)
            views.setOnClickPendingIntent(R.id.habits_empty_text, openStudioPi)
            views.setOnClickPendingIntent(R.id.habits_overflow_text, openStudioPi)

            views.setViewVisibility(
                R.id.habits_empty_text,
                if (data.visibleRows.isEmpty()) View.VISIBLE else View.GONE,
            )

            for (idx in 0 until MAX_SLOTS) {
                if (idx < data.visibleRows.size) {
                    val item = data.visibleRows[idx]
                    views.setViewVisibility(ROW_IDS[idx], View.VISIBLE)
                    views.setTextViewText(CHECK_IDS[idx], if (item.completedToday) "☑" else "☐")
                    views.setTextColor(
                        CHECK_IDS[idx],
                        if (item.completedToday) COLOR_EMERALD else COLOR_MUTED,
                    )
                    views.setTextViewText(EMOJI_IDS[idx], item.emoji)
                    views.setTextViewText(TITLE_IDS[idx], item.title)
                    views.setTextColor(
                        TITLE_IDS[idx],
                        if (item.completedToday) COLOR_MUTED else COLOR_PRIMARY,
                    )
                    views.setInt(
                        ROW_IDS[idx],
                        "setBackgroundResource",
                        if (item.completedToday) R.drawable.widget_bg_row_done else R.drawable.widget_bg_row,
                    )
                    views.setOnClickPendingIntent(
                        ROW_IDS[idx],
                        createToggleHabitPendingIntent(context, item.id, RC_TOGGLE_BASE + idx),
                    )
                } else {
                    views.setViewVisibility(ROW_IDS[idx], View.GONE)
                }
            }

            if (data.overflowCount > 0) {
                views.setViewVisibility(R.id.habits_overflow_text, View.VISIBLE)
                views.setTextViewText(
                    R.id.habits_overflow_text,
                    "+${data.overflowCount} more in app",
                )
            } else {
                views.setViewVisibility(R.id.habits_overflow_text, View.GONE)
            }

            return views
        }

        private fun createToggleHabitPendingIntent(
            context: Context,
            habitId: String,
            requestCode: Int,
        ): PendingIntent {
            val intent = Intent(context, HabitsWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_HABIT
                putExtra(EXTRA_HABIT_ID, habitId)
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
