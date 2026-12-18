package com.ironpulse.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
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
                    holdCpuFor(remaining)
                } else {
                    releaseCpu()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            ACTION_ALERT_DONE -> {
                val vibrate = intent.getBooleanExtra(EXTRA_VIBRATE, true)
                val sound = intent.getBooleanExtra(EXTRA_SOUND, true)
                fireRestFinishedAlert(vibrate, sound)
                releaseCpu()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_STOP -> {
                releaseCpu()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            // Notification buttons: the countdown itself lives in the app, so hand the tap over.
            // With the app gone nothing is counting any more, so either button just clears the notification.
            ACTION_ADD_15, ACTION_SKIP -> {
                val command = if (intent.action == ACTION_ADD_15) RestTimerCommand.ADD_15 else RestTimerCommand.SKIP
                if (!RestTimerBus.send(command)) {
                    releaseCpu()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private var wakeLock: PowerManager.WakeLock? = null

    /**
     * Keeps the CPU (not the screen) awake until the rest ends so the countdown and the
     * "rest over" buzz fire on time with the phone in a pocket. Always time-limited.
     */
    private fun holdCpuFor(remainingSec: Int) {
        val lock = wakeLock ?: (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "IronPulse:RestTimer")
            .apply { setReferenceCounted(false) }
            .also { wakeLock = it }
        runCatching { lock.acquire((remainingSec + 10).coerceAtMost(15 * 60) * 1000L) }
    }

    private fun releaseCpu() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
    }

    override fun onDestroy() {
        releaseCpu()
        super.onDestroy()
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
            .addAction(0, "+15s", actionIntent(ACTION_ADD_15, RC_ADD_15))
            .addAction(0, "Skip rest", actionIntent(ACTION_SKIP, RC_SKIP))
            .build()
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, RestTimerService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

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
        const val ACTION_ADD_15 = "com.ironpulse.REST_ADD_15"
        const val ACTION_SKIP = "com.ironpulse.REST_SKIP"
        private const val RC_ADD_15 = 4111
        private const val RC_SKIP = 4112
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
