package com.ironpulse.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import com.ironpulse.app.R
import com.ironpulse.app.widget.IronPulseDeepLinks

/**
 * Tells the user on the phone that the watch started a workout while the app was closed. The
 * watch's set, next-exercise and finish buttons are handled by the open app, so the workout can
 * only be logged from the wrist once IronPulse has been opened.
 */
object WatchStartNotifier {
    const val CHANNEL_ID = "ironpulse_watch_workout"
    const val NOTIFICATION_ID = 4310
    const val TITLE = "Workout started from your watch"
    const val BODY = "Open IronPulse on your phone to log sets from the watch."

    fun show(context: Context, workoutName: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Workout started on watch", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Shown when the watch starts a workout while the phone app is closed"
                },
            )
        }
        val open = IronPulseDeepLinks.createActivityPendingIntent(
            context = context,
            destination = IronPulseDeepLinks.DEST_WORKOUT,
            requestCode = 60_000 + NOTIFICATION_ID,
        )
        val title = workoutName.trim().takeIf { it.isNotEmpty() }?.let { "$it started from your watch" } ?: TITLE
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ironpulse)
            .setContentTitle(title)
            .setContentText(BODY)
            .setStyle(NotificationCompat.BigTextStyle().bigText(BODY))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // Safe when POST_NOTIFICATIONS is denied on Android 13+.
        runCatching { nm.notify(NOTIFICATION_ID, notification) }
    }

    /** The app is open now, so the hint no longer applies. */
    fun cancel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { nm.cancel(NOTIFICATION_ID) }
    }
}
