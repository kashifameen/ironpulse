package com.ironpulse.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat

class RestTimerService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_UPDATE -> {
                val remaining = intent.getIntExtra(EXTRA_REMAINING, 0)
                val exercise = intent.getStringExtra(EXTRA_EXERCISE).orEmpty()
                if (remaining > 0) {
                    startForeground(NOTIF_ID, buildTimerNotification(remaining, exercise))
                } else {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            ACTION_ALERT_DONE -> {
                val vibrate = intent.getBooleanExtra(EXTRA_VIBRATE, true)
                val sound = intent.getBooleanExtra(EXTRA_SOUND, true)
                fireRestFinishedAlert(vibrate, sound)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun buildTimerNotification(remainingSec: Int, exercise: String): Notification {
        val mins = remainingSec / 60
        val secs = remainingSec % 60
        val formatted = "%d:%02d".format(mins, secs)
        return NotificationCompat.Builder(this, CHANNEL_TIMER)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Rest Timer • $formatted")
            .setContentText(if (exercise.isNotBlank()) "Next up: $exercise" else "Recover for your next set")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun fireRestFinishedAlert(vibrate: Boolean, sound: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Rest Time Up!")
            .setContentText("Time to crush your next set.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify(ALERT_NOTIF_ID, notif)

        if (vibrate) {
            val pattern = longArrayOf(0, 350, 150, 350, 150, 500)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            }
        }
        if (sound) {
            runCatching {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val ringtone = RingtoneManager.getRingtone(applicationContext, uri)
                ringtone?.play()
            }
        }
    }

    private fun createChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_TIMER, "Active Rest Timer", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERT, "Rest Timer Alerts", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    companion object {
        const val ACTION_UPDATE = "com.ironpulse.REST_UPDATE"
        const val ACTION_ALERT_DONE = "com.ironpulse.REST_DONE"
        const val ACTION_STOP = "com.ironpulse.REST_STOP"
        const val EXTRA_REMAINING = "remaining"
        const val EXTRA_EXERCISE = "exercise"
        const val EXTRA_VIBRATE = "vibrate"
        const val EXTRA_SOUND = "sound"
        private const val CHANNEL_TIMER = "ironpulse_rest_timer"
        private const val CHANNEL_ALERT = "ironpulse_rest_alert"
        private const val NOTIF_ID = 4101
        private const val ALERT_NOTIF_ID = 4102
    }
}
