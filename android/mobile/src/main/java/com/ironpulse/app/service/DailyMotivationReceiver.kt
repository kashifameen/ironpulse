package com.ironpulse.app.service

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.ironpulse.app.MainActivity
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.MotivationLibrary
import com.ironpulse.app.data.ProgressiveOverloadEngine
import java.util.Calendar

class DailyMotivationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val store = LocalStore(context)
        val settings = store.loadSettings()

        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            if (settings.dailyMotivationEnabled) {
                MotivationScheduler.schedule(context, settings.motivationHour, settings.motivationMinute)
            }
            return
        }

        if (!settings.dailyMotivationEnabled && !intent.getBooleanExtra(EXTRA_FORCE_TEST, false)) {
            return
        }

        val plan = store.loadActivePlan()
        val history = store.loadHistory()
        val todayKey = ProgressiveOverloadEngine.dayKeyOf()
        val todayRoutine = plan?.routines?.firstOrNull { it.dayOfWeek.equals(todayKey, ignoreCase = true) }
        val streaks = ProgressiveOverloadEngine.calculateStreaks(history, settings.weeklyWorkoutGoal)
        val (quote, author) = MotivationLibrary.quoteForToday()

        val (title, body) = when {
            todayRoutine != null -> {
                "🌙 Bismillah — ${todayRoutine.name} is on today!" to
                    "\"$quote\" ($author) — ${todayRoutine.exercises.size} exercises ready with auto weight targets."
            }
            (streaks.daysSinceLastWorkout ?: 0) >= 3 -> {
                "⚡ Honour your Amanah — time to train!" to
                    "It's been ${streaks.daysSinceLastWorkout} days. \"$quote\" Say Bismillah and crush a session."
            }
            else -> {
                "💪 Alhamdulillah • Recovery & Streak Check" to
                    "\"$quote\" (${streaks.currentWeekCount}/${streaks.weeklyGoal} workouts this week — keep Istiqamah!)"
            }
        }

        showNotification(context, title, body)
    }

    companion object {
        const val ACTION_MOTIVATION = "com.ironpulse.DAILY_MOTIVATION"
        const val EXTRA_FORCE_TEST = "force_test"
        private const val CHANNEL_ID = "ironpulse_daily_motivation"
        private const val NOTIF_ID = 4201

        fun showNotification(context: Context, title: String, body: String) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Daily Gym Motivation",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Daily motivational reminders and workout schedule nudges"
                }
            )

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()

            nm.notify(NOTIF_ID, notif)
        }
    }
}

object MotivationScheduler {

    fun schedule(context: Context, hour: Int, minute: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pendingIntent(context)

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        am.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            cal.timeInMillis,
            AlarmManager.INTERVAL_DAY,
            pi,
        )
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(context))
    }

    fun sendTestNow(context: Context) {
        val intent = Intent(context, DailyMotivationReceiver::class.java).apply {
            action = DailyMotivationReceiver.ACTION_MOTIVATION
            putExtra(DailyMotivationReceiver.EXTRA_FORCE_TEST, true)
        }
        context.sendBroadcast(intent)
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, DailyMotivationReceiver::class.java).apply {
            action = DailyMotivationReceiver.ACTION_MOTIVATION
        }
        return PendingIntent.getBroadcast(
            context,
            4201,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
