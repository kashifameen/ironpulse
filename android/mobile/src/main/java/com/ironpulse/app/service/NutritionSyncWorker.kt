package com.ironpulse.app.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ironpulse.app.data.NutritionSync
import java.util.concurrent.TimeUnit

/** Background MyFitnessPal / Health Connect food diary mirror (every 30 min). */
class NutritionSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            NutritionSync.sync(applicationContext)
            Result.success()
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.success() // next periodic run retries
        }
    }
}

object NutritionSyncScheduler {
    private const val PERIODIC_WORK_NAME = "ironpulse_nutrition_periodic"
    private const val IMMEDIATE_WORK_NAME = "ironpulse_nutrition_immediate"

    fun schedulePeriodic(context: Context, enabled: Boolean) {
        runCatching {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled) {
                wm.cancelUniqueWork(PERIODIC_WORK_NAME)
                return@runCatching
            }
            val request = PeriodicWorkRequestBuilder<NutritionSyncWorker>(30, TimeUnit.MINUTES).build()
            wm.enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }

    fun enqueueImmediate(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<NutritionSyncWorker>().build(),
            )
        }
    }
}
