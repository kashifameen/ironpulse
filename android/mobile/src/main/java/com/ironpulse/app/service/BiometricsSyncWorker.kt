package com.ironpulse.app.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ironpulse.app.data.BiometricsSyncCoordinator
import com.ironpulse.app.data.LocalStore
import java.util.concurrent.TimeUnit

/** Background biometrics refresh: Wear OS Watch + Health Connect + Fitbit Air MCP. */
class BiometricsSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = LocalStore(applicationContext).loadSettings()
        val manual = inputData.getBoolean(KEY_MANUAL, false)
        if (!manual && !settings.biometricsAutoSyncEnabled) return Result.success()
        return try {
            BiometricsSyncCoordinator.syncAll(applicationContext, triggerWatchPull = true)
            Result.success()
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.success() // never retry-storm; the next periodic run tries again
        }
    }

    companion object {
        const val KEY_MANUAL = "manual"
    }
}

object BiometricsSyncScheduler {
    const val PERIODIC_WORK_NAME = "ironpulse_biometrics_periodic"
    const val IMMEDIATE_WORK_NAME = "ironpulse_biometrics_immediate"
    private const val PERIODIC_INTERVAL_MINUTES = 30L

    /** Enables (every 30 min) or cancels the periodic background biometrics sync. */
    fun schedulePeriodic(context: Context, enabled: Boolean) {
        runCatching {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled) {
                wm.cancelUniqueWork(PERIODIC_WORK_NAME)
                return@runCatching
            }
            val request = PeriodicWorkRequestBuilder<BiometricsSyncWorker>(PERIODIC_INTERVAL_MINUTES, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.NOT_REQUIRED).build())
                .build()
            wm.enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }

    /** One-shot sync right now (ignores the auto-sync toggle because the user asked for it). */
    fun enqueueImmediateSync(context: Context) {
        runCatching {
            val request = OneTimeWorkRequestBuilder<BiometricsSyncWorker>()
                .setInputData(androidx.work.workDataOf(BiometricsSyncWorker.KEY_MANUAL to true))
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(IMMEDIATE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
