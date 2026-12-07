package com.ironpulse.wear

import android.content.Context
import android.content.SharedPreferences
import com.ironpulse.shared.WatchBiometricsSnapshot
import java.time.LocalDate

/** Result of a daily step computation (pure value, easily unit-testable). */
data class StepBaselineState(
    val dateStr: String,
    val baseline: Float,
    val accumulated: Int,
    val stepsToday: Int,
)

/**
 * Crash-proof daily step counter backed by SharedPreferences.
 *
 * TYPE_STEP_COUNTER reports cumulative steps since boot, so we keep a per-day baseline.
 * Latest HR / steps / sync time are persisted so [WearCommandListenerService] can answer
 * phone pull requests even when the watch UI is closed.
 */
class WatchStepTracker(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val lastHeartRateBpm: Int?
        get() = runCatching { prefs.getInt(KEY_LAST_HR, -1).takeIf { it > 0 } }.getOrNull()

    val lastStepsToday: Int?
        get() = runCatching {
            if (!prefs.contains(KEY_LAST_STEPS)) return@runCatching null
            // Stale steps from a previous day must not be reported as today's.
            if (prefs.getString(KEY_DATE, null) != LocalDate.now().toString()) return@runCatching 0
            prefs.getInt(KEY_LAST_STEPS, 0)
        }.getOrNull()

    val lastSyncedEpochMs: Long
        get() = runCatching { prefs.getLong(KEY_LAST_SYNCED, 0L) }.getOrDefault(0L)

    /** Feed a raw TYPE_STEP_COUNTER reading. Returns today's step count (0 on failure). */
    fun onStepCounter(rawCounter: Float): Int = runCatching {
        val today = LocalDate.now().toString()
        val state = computeDailySteps(
            rawCounter = rawCounter,
            todayDateStr = today,
            savedDateStr = prefs.getString(KEY_DATE, null),
            savedBaseline = prefs.getFloat(KEY_BASELINE, rawCounter),
            savedAccumulated = prefs.getInt(KEY_ACCUMULATED, 0),
        )
        prefs.edit()
            .putString(KEY_DATE, state.dateStr)
            .putFloat(KEY_BASELINE, state.baseline)
            .putInt(KEY_ACCUMULATED, state.accumulated)
            .putInt(KEY_LAST_STEPS, state.stepsToday)
            .apply()
        state.stepsToday
    }.getOrDefault(0)

    /** Feed a TYPE_STEP_DETECTOR event (one step each); used only as fallback sensor. */
    fun onStepDetected(count: Int = 1): Int = runCatching {
        val today = LocalDate.now().toString()
        val sameDay = prefs.getString(KEY_DATE, null) == today
        val current = if (sameDay) prefs.getInt(KEY_LAST_STEPS, 0) else 0
        val next = current + count
        prefs.edit()
            .putString(KEY_DATE, today)
            .putFloat(KEY_BASELINE, 0f)
            .putInt(KEY_ACCUMULATED, next)
            .putInt(KEY_LAST_STEPS, next)
            .apply()
        next
    }.getOrDefault(0)

    fun saveHeartRate(bpm: Int) {
        runCatching { prefs.edit().putInt(KEY_LAST_HR, bpm).apply() }
    }

    fun markSynced(epochMs: Long = System.currentTimeMillis()) {
        runCatching { prefs.edit().putLong(KEY_LAST_SYNCED, epochMs).apply() }
    }

    /** Builds the latest snapshot from persisted values. */
    fun buildSnapshot(deviceName: String, nowMs: Long = System.currentTimeMillis()): WatchBiometricsSnapshot {
        val steps = lastStepsToday
        return WatchBiometricsSnapshot(
            dateStr = LocalDate.now().toString(),
            deviceName = deviceName,
            heartRateBpm = lastHeartRateBpm,
            stepsToday = steps,
            activeCaloriesEst = estimateActiveCalories(steps),
            syncedAtEpochMs = nowMs,
        )
    }

    companion object {
        private const val PREFS_NAME = "ironpulse_watch_steps"
        private const val KEY_DATE = "date"
        private const val KEY_BASELINE = "baseline"
        private const val KEY_ACCUMULATED = "accumulated"
        private const val KEY_LAST_STEPS = "lastStepsToday"
        private const val KEY_LAST_HR = "lastHeartRateBpm"
        private const val KEY_LAST_SYNCED = "lastSyncedEpochMs"

        /** Rough active-calorie estimate; null when no steps yet. */
        fun estimateActiveCalories(stepsToday: Int?): Int? =
            if (stepsToday != null && stepsToday > 0) (stepsToday * 0.045).toInt() else null

        /**
         * Pure daily-step calculation using a rolling sensor watermark:
         *  - Invalid sensor glitch (NaN / Infinite / negative): preserve prior same-day total (or 0 on new day).
         *  - New date: baseline = raw, accumulated = 0, steps = 0.
         *  - Reboot mid-day (raw < baseline): accumulated already holds all steps before reboot;
         *    add post-reboot raw steps and advance baseline = raw so subsequent readings never double-count
         *    and multiple mid-day reboots stay 100% accurate.
         *  - Normal increment (raw >= baseline): add (raw - baseline) into rolling accumulated total
         *    and advance baseline = raw.
         */
        fun computeDailySteps(
            rawCounter: Float,
            todayDateStr: String,
            savedDateStr: String?,
            savedBaseline: Float,
            savedAccumulated: Int,
        ): StepBaselineState {
            val safeSavedAccum = savedAccumulated.coerceIn(0, 500_000)
            val safeSavedBase = if (savedBaseline.isFinite() && savedBaseline >= 0f) savedBaseline else 0f

            if (!rawCounter.isFinite() || rawCounter < 0f) {
                return if (todayDateStr != savedDateStr) {
                    StepBaselineState(todayDateStr, 0f, 0, 0)
                } else {
                    StepBaselineState(todayDateStr, safeSavedBase, safeSavedAccum, safeSavedAccum)
                }
            }
            if (todayDateStr != savedDateStr) {
                return StepBaselineState(todayDateStr, rawCounter, 0, 0)
            }
            if (rawCounter < safeSavedBase) {
                val postReboot = rawCounter.toLong().coerceIn(0L, 500_000L)
                val total = (safeSavedAccum.toLong() + postReboot).coerceIn(0L, 500_000L).toInt()
                return StepBaselineState(todayDateStr, rawCounter, total, total)
            }
            val delta = (rawCounter - safeSavedBase).toLong().coerceIn(0L, 500_000L)
            val total = (safeSavedAccum.toLong() + delta).coerceIn(0L, 500_000L).toInt()
            return StepBaselineState(todayDateStr, rawCounter, total, total)
        }
    }
}
