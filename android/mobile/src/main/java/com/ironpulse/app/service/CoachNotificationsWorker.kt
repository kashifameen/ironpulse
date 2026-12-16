package com.ironpulse.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ironpulse.app.R
import com.ironpulse.app.data.CoachMessages
import com.ironpulse.app.data.DailyTargets
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.app.data.NutritionSync
import com.ironpulse.app.data.TrainingInsights
import com.ironpulse.app.widget.IronPulseDeepLinks
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * Wakes about hourly and sends, at most once each:
 * - the evening protein nudge (from the user's chosen hour), and
 * - the Sunday-evening weekly review.
 */
class CoachNotificationsWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            run(applicationContext, LocalDateTime.now())
            Result.success()
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.success() // the next hourly run tries again
        }
    }

    companion object {
        private const val PREFS = "ironpulse_coach"
        private const val KEY_PROTEIN_DAY = "protein_nudge_day"
        private const val KEY_REVIEW_DAY = "weekly_review_day"
        const val CHANNEL_ID = "ironpulse_coach"
        private const val PROTEIN_NOTIF_ID = 7101
        private const val REVIEW_NOTIF_ID = 7102
        private const val REVIEW_HOUR = 18

        internal suspend fun run(context: Context, now: LocalDateTime) {
            val store = LocalStore(context)
            val settings = store.loadSettings()
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val today = now.toLocalDate()
            val todayKey = today.toString()

            val proteinDue = settings.proteinNudgeEnabled &&
                now.hour >= settings.proteinNudgeHour.coerceIn(12, 22) && now.hour < 23 &&
                prefs.getString(KEY_PROTEIN_DAY, null) != todayKey
            val reviewDue = settings.weeklyReviewEnabled &&
                today.dayOfWeek == DayOfWeek.SUNDAY && now.hour >= REVIEW_HOUR &&
                prefs.getString(KEY_REVIEW_DAY, null) != todayKey
            if (!proteinDue && !reviewDue) return

            // Pull the latest MyFitnessPal diary first so the numbers are current.
            runCatching { NutritionSync.sync(context) }

            val plan = store.loadActivePlan()
            val logs = store.loadNutritionLogs()
            val measurements = store.loadMeasurements()
            val targets = DailyTargets.compute(
                settings = settings,
                measurements = measurements,
                nutritionLogs = logs,
                biometricsHistory = store.loadBiometricHistory(),
                plan = plan,
                isTrainingDay = DailyTargets.planTrainsOn(plan, today),
                biometrics = null,
                today = today,
            )

            if (proteinDue) {
                val day = NutritionEngine.summarizeDay(logs, todayKey)
                CoachMessages.proteinNudge(day.proteinGrams, targets.targetProteinGrams, day.entryCount)?.let {
                    notify(context, PROTEIN_NOTIF_ID, "Protein check", it, IronPulseDeepLinks.DEST_MEALS)
                }
                prefs.edit().putString(KEY_PROTEIN_DAY, todayKey).apply()
            }

            if (reviewDue) {
                val review = TrainingInsights.weeklyReview(
                    history = store.loadHistory(),
                    measurements = measurements,
                    nutritionLogs = logs,
                    plan = plan,
                    targetCalories = targets.targetCalories,
                    targetProteinGrams = targets.targetProteinGrams,
                    fitnessGoal = settings.fitnessGoal,
                    end = today,
                )
                notify(
                    context,
                    REVIEW_NOTIF_ID,
                    CoachMessages.weeklyReviewTitle(review),
                    CoachMessages.weeklyReviewBody(review, settings.weightUnit),
                    IronPulseDeepLinks.DEST_HOME,
                )
                prefs.edit().putString(KEY_REVIEW_DAY, todayKey).apply()
            }
        }

        private fun notify(context: Context, id: Int, title: String, body: String, destination: String) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            runCatching {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Coaching tips", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "Evening protein check and Sunday weekly review"
                    },
                )
            }
            val open = IronPulseDeepLinks.createActivityPendingIntent(
                context = context,
                destination = destination,
                requestCode = 60_000 + id,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_ironpulse)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            // Safe when POST_NOTIFICATIONS is denied on Android 13+.
            runCatching { nm.notify(id, notification) }
        }
    }
}

object CoachNotificationsScheduler {
    private const val WORK_NAME = "ironpulse_coach_hourly"

    fun schedule(context: Context, enabled: Boolean) {
        runCatching {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return@runCatching
            }
            val request = PeriodicWorkRequestBuilder<CoachNotificationsWorker>(1, TimeUnit.HOURS).build()
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
