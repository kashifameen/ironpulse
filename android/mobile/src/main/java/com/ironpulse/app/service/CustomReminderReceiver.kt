package com.ironpulse.app.service

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.ironpulse.app.R
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.StoreChange
import com.ironpulse.app.data.StoreSyncBus
import com.ironpulse.app.widget.IronPulseDeepLinks
import com.ironpulse.app.widget.IronPulseWidgetUpdater
import com.ironpulse.shared.CustomDailyReminder
import java.time.LocalDate
import java.util.Calendar

/**
 * Handles custom daily habit notifications, interactive "Mark Done" notification actions,
 * and system clock/boot/midnight-rollover broadcasts to keep reminders and widgets in sync.
 */
class CustomReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext ?: context
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> {
                val store = LocalStore(appContext)
                CustomReminderScheduler.rescheduleAll(appContext, store.loadDailyReminders())
                val settings = store.loadSettings()
                BiometricsSyncScheduler.schedulePeriodic(appContext, settings.biometricsAutoSyncEnabled)
                IronPulseWidgetUpdater.refreshAll(appContext)
            }

            ACTION_CUSTOM_REMINDER -> {
                val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID)
                    ?.takeIf { it.isNotBlank() }
                    ?: return
                val store = LocalStore(appContext)
                val reminder = store.loadDailyReminders().firstOrNull { it.id == reminderId } ?: return
                val todayKey = LocalDate.now().toString()
                if (!reminder.enabled || !reminder.notifyEnabled || reminder.isCompletedOn(todayKey)) {
                    return
                }
                showReminderNotification(appContext, reminder)
            }

            ACTION_MARK_REMINDER_DONE -> {
                val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID)
                    ?.takeIf { it.isNotBlank() }
                    ?: return
                val store = LocalStore(appContext)
                store.markReminderDoneAtomic(reminderId)
                runCatching {
                    val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.cancel(CustomReminderScheduler.requestCodeFor(reminderId))
                }
                StoreSyncBus.emit(StoreChange.REMINDERS)
                IronPulseWidgetUpdater.refreshHabitsWidgets(appContext)
            }
        }
    }

    companion object {
        const val ACTION_CUSTOM_REMINDER = "com.ironpulse.CUSTOM_REMINDER"
        const val ACTION_MARK_REMINDER_DONE = "com.ironpulse.MARK_REMINDER_DONE"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val CHANNEL_ID = "ironpulse_custom_reminders"

        private const val OPEN_STUDIO_RC_OFFSET = 50_000
        private const val MARK_DONE_RC_OFFSET = 40_000

        internal fun showReminderNotification(context: Context, reminder: CustomDailyReminder) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            runCatching {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Daily Habit Reminders",
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ).apply {
                        description = "Custom daily reminders for hydration, supplements, steps, and meals"
                    },
                )
            }

            val notifId = CustomReminderScheduler.requestCodeFor(reminder.id)
            val openPendingIntent = IronPulseDeepLinks.createActivityPendingIntent(
                context = context,
                destination = IronPulseDeepLinks.DEST_WIDGETS_STUDIO,
                requestCode = OPEN_STUDIO_RC_OFFSET + (reminder.id.hashCode() and 0x7FFF),
            )

            val markDoneIntent = Intent(context, CustomReminderReceiver::class.java).apply {
                action = ACTION_MARK_REMINDER_DONE
                putExtra(EXTRA_REMINDER_ID, reminder.id)
            }
            val markDonePendingIntent = PendingIntent.getBroadcast(
                context,
                MARK_DONE_RC_OFFSET + (reminder.id.hashCode() and 0x7FFF),
                markDoneIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val emojiPrefix = reminder.emoji.ifBlank { "✅" }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_ironpulse)
                .setContentTitle("$emojiPrefix ${reminder.title}")
                .setContentText("Daily IronPulse habit reminder — tap Mark Done when complete.")
                .setContentIntent(openPendingIntent)
                .addAction(0, "✓ Mark Done", markDonePendingIntent)
                .setAutoCancel(true)
                .build()

            // Safe when POST_NOTIFICATIONS is denied on Android 13+.
            runCatching { nm.notify(notifId, notification) }
        }
    }
}

/**
 * Schedules or cancels daily repeating inexact alarms for user-created custom reminders.
 */
object CustomReminderScheduler {

    fun requestCodeFor(reminderId: String): Int = 5000 + (reminderId.hashCode() and 0x7FFF)

    fun rescheduleAll(context: Context, reminders: List<CustomDailyReminder>) {
        val appContext = context.applicationContext ?: context
        for (reminder in reminders) {
            if (reminder.enabled && reminder.notifyEnabled) {
                schedule(appContext, reminder)
            } else {
                cancel(appContext, reminder.id)
            }
        }
    }

    fun schedule(context: Context, reminder: CustomDailyReminder) {
        val appContext = context.applicationContext ?: context
        if (!reminder.enabled || !reminder.notifyEnabled) {
            cancel(appContext, reminder.id)
            return
        }
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, reminder.notifyHour.coerceIn(0, 23))
            set(Calendar.MINUTE, reminder.notifyMinute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        runCatching {
            am.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                cal.timeInMillis,
                AlarmManager.INTERVAL_DAY,
                alarmPendingIntent(appContext, reminder.id),
            )
        }
    }

    fun cancel(context: Context, reminderId: String) {
        val appContext = context.applicationContext ?: context
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching { am.cancel(alarmPendingIntent(appContext, reminderId)) }
    }

    private fun alarmPendingIntent(context: Context, reminderId: String): PendingIntent {
        val intent = Intent(context, CustomReminderReceiver::class.java).apply {
            action = CustomReminderReceiver.ACTION_CUSTOM_REMINDER
            putExtra(CustomReminderReceiver.EXTRA_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCodeFor(reminderId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
