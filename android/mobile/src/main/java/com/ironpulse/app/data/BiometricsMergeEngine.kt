package com.ironpulse.app.data

import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.WatchBiometricsSnapshot
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin (no Android dependencies) merge logic for combining biometrics from the
 * Wear OS watch, Health Connect and the Fitbit Air MCP server into one daily snapshot.
 * 100% JVM unit-testable.
 */
object BiometricsMergeEngine {

    const val AUTO_WEIGHT_ID_PREFIX = "auto_weight_"
    const val SOURCE_WATCH = "Wear OS Watch"
    const val SOURCE_HEALTH_CONNECT = "Health Connect"

    private const val SOURCE_SEPARATOR = " + "

    /**
     * 0..100 readiness estimate. Needs at least one recovery signal (sleep, HRV or resting HR);
     * steps / active-zone minutes alone are not enough. Missing signals are skipped and the
     * remaining weights re-normalised.
     */
    fun computeReadinessScore(
        restingHr: Int?,
        hrvMs: Double?,
        sleepHours: Double?,
        sleepScore: Int?,
        steps: Int?,
        activeZoneMinutes: Int?,
    ): Int? {
        val sleepComponent: Double? = when {
            sleepScore != null && sleepScore > 0 -> sleepScore.toDouble().coerceIn(0.0, 100.0)
            sleepHours != null && sleepHours.isFinite() && sleepHours > 0.0 ->
                (sleepHours / 8.0 * 100.0).coerceIn(0.0, 100.0)
            else -> null
        }
        val hrvComponent: Double? = hrvMs
            ?.takeIf { it.isFinite() && it > 0.0 }
            ?.let { (25.0 + it).coerceIn(0.0, 100.0) }
        val rhrComponent: Double? = restingHr
            ?.takeIf { it in 30..140 }
            ?.let { (100.0 - (it - 50) * 2.0).coerceIn(30.0, 100.0) }

        if (sleepComponent == null && hrvComponent == null && rhrComponent == null) return null

        val stepsComponent: Double? = steps
            ?.takeIf { it >= 0 }
            ?.let { (it / 10_000.0 * 100.0).coerceIn(0.0, 100.0) }
        val azmComponent: Double? = activeZoneMinutes
            ?.takeIf { it >= 0 }
            ?.let { (it / 30.0 * 100.0).coerceIn(0.0, 100.0) }

        val parts = listOf(
            sleepComponent to 0.35,
            hrvComponent to 0.25,
            rhrComponent to 0.20,
            stepsComponent to 0.10,
            azmComponent to 0.10,
        )
        var weighted = 0.0
        var weightSum = 0.0
        for ((value, weight) in parts) {
            if (value != null) {
                weighted += value * weight
                weightSum += weight
            }
        }
        if (weightSum <= 0.0) return null
        return (weighted / weightSum).roundToInt().coerceIn(0, 100)
    }

    private fun maxOfNullable(a: Int?, b: Int?): Int? = when {
        a == null -> b
        b == null -> a
        else -> maxOf(a, b)
    }

    private fun deviceRank(name: String?): Int {
        val n = name?.lowercase().orEmpty()
        return when {
            n.isBlank() -> -1
            n.contains("health connect") -> 0
            n.contains("wear os") || n.contains("watch") -> 1
            else -> 2
        }
    }

    internal fun mergeSourceLabels(vararg labels: String?): String {
        val parts = labels
            .filterNotNull()
            .flatMap { it.split(SOURCE_SEPARATOR) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        return parts.take(3).joinToString(SOURCE_SEPARATOR)
    }

    /**
     * Field-wise merge of two snapshots for the same day. Incoming non-null values win for
     * point-in-time metrics; cumulative daily totals (steps, calories) take the larger value.
     * If [existing] is for a different day it is ignored.
     */
    fun merge(existing: FitbitAirSnapshot?, incoming: FitbitAirSnapshot): FitbitAirSnapshot {
        val base = existing?.takeIf {
            it.dateStr.isBlank() || incoming.dateStr.isBlank() || it.dateStr == incoming.dateStr
        }
        if (base == null) {
            val score = computeReadinessScore(
                incoming.restingHeartRate, incoming.hrvMs, incoming.sleepHours,
                incoming.sleepScore, incoming.steps, incoming.activeZoneMinutes,
            )
            return incoming.copy(readinessScore = score ?: incoming.readinessScore)
        }

        val steps = maxOfNullable(base.steps, incoming.steps)
        val azm = incoming.activeZoneMinutes ?: base.activeZoneMinutes
        val rhr = incoming.restingHeartRate ?: base.restingHeartRate
        val hrv = incoming.hrvMs ?: base.hrvMs
        val sleepHours = incoming.sleepHours ?: base.sleepHours
        val sleepScore = incoming.sleepScore ?: base.sleepScore
        val computedReadiness = computeReadinessScore(rhr, hrv, sleepHours, sleepScore, steps, azm)

        val deviceName = if (deviceRank(incoming.deviceName) >= deviceRank(base.deviceName)) {
            incoming.deviceName
        } else {
            base.deviceName
        }

        return FitbitAirSnapshot(
            dateStr = incoming.dateStr.ifBlank { base.dateStr },
            deviceName = deviceName.ifBlank { incoming.deviceName },
            steps = steps,
            activeZoneMinutes = azm,
            caloriesBurned = maxOfNullable(base.caloriesBurned, incoming.caloriesBurned),
            restingHeartRate = rhr,
            hrvMs = hrv,
            sleepHours = sleepHours,
            sleepScore = sleepScore,
            spo2Pct = incoming.spo2Pct ?: base.spo2Pct,
            weightKg = incoming.weightKg ?: base.weightKg,
            readinessScore = computedReadiness ?: incoming.readinessScore ?: base.readinessScore,
            sourceLabel = mergeSourceLabels(base.sourceLabel, incoming.sourceLabel)
                .ifBlank { incoming.sourceLabel },
            syncedAtEpochMs = maxOf(base.syncedAtEpochMs, incoming.syncedAtEpochMs),
            liveHeartRate = incoming.liveHeartRate ?: base.liveHeartRate,
            activeCaloriesBurned = maxOfNullable(base.activeCaloriesBurned, incoming.activeCaloriesBurned),
            watchDeviceName = incoming.watchDeviceName ?: base.watchDeviceName,
            watchSteps = maxOfNullable(base.watchSteps, incoming.watchSteps),
            watchHeartRate = incoming.watchHeartRate ?: base.watchHeartRate,
            watchSyncedAtEpochMs = maxOf(base.watchSyncedAtEpochMs, incoming.watchSyncedAtEpochMs),
            healthConnectSyncedAtEpochMs = maxOf(
                base.healthConnectSyncedAtEpochMs, incoming.healthConnectSyncedAtEpochMs,
            ),
            mcpSyncedAtEpochMs = maxOf(base.mcpSyncedAtEpochMs, incoming.mcpSyncedAtEpochMs),
        )
    }

    /** Folds a live Wear OS telemetry packet into today's snapshot (or starts a new one). */
    fun fromWatchTelemetry(
        watch: WatchBiometricsSnapshot,
        existingToday: FitbitAirSnapshot?,
    ): FitbitAirSnapshot {
        val dateStr = watch.dateStr.ifBlank { LocalDate.now().toString() }
        val syncedAt = if (watch.syncedAtEpochMs > 0L) watch.syncedAtEpochMs else System.currentTimeMillis()
        val base = existingToday?.takeIf { it.dateStr.isBlank() || it.dateStr == dateStr }
        val deviceName = watch.deviceName.ifBlank { SOURCE_WATCH }

        val validHr = watch.heartRateBpm?.takeIf { it in 25..240 }
        val validSteps = watch.stepsToday?.takeIf { it >= 0 }
        val validActive = watch.activeCaloriesEst?.takeIf { it >= 0 }

        val incoming = FitbitAirSnapshot(
            dateStr = dateStr,
            deviceName = deviceName,
            steps = validSteps,
            sourceLabel = SOURCE_WATCH,
            syncedAtEpochMs = syncedAt,
            liveHeartRate = validHr,
            activeCaloriesBurned = validActive,
            watchDeviceName = deviceName,
            watchSteps = validSteps,
            watchHeartRate = validHr,
            watchSyncedAtEpochMs = syncedAt,
        )
        return merge(base, incoming)
    }

    /**
     * Returns an updated newest-first measurement list with an auto-synced weight entry for
     * [dateKey], or `null` when nothing should change (invalid weight, a manual entry already
     * exists that day, or the existing auto entry is already within 50 g).
     *
     * [weightUnit] converts the incoming kilograms to the user's unit ("kg" or "lb").
     */
    fun mergeAutoWeightMeasurement(
        existing: List<BodyMeasurement>,
        weightKg: Double?,
        dateKey: String,
        sourceNote: String,
        weightUnit: String = "kg",
    ): List<BodyMeasurement>? {
        if (weightKg == null || !weightKg.isFinite() || weightKg !in 20.0..400.0) return null
        val date = runCatching { LocalDate.parse(dateKey) }.getOrNull() ?: return null
        val zone = ZoneId.systemDefault()
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val sameDay = existing.filter { it.dateEpochMs in dayStart until dayEnd && it.bodyWeight != null }
        if (sameDay.any { !it.id.startsWith(AUTO_WEIGHT_ID_PREFIX) }) return null // never override manual entries

        val isLb = weightUnit.equals("lb", ignoreCase = true)
        val value = ((if (isLb) weightKg * 2.20462 else weightKg) * 10.0).roundToInt() / 10.0

        val autoId = AUTO_WEIGHT_ID_PREFIX + dateKey
        val current = existing.firstOrNull { it.id == autoId }
        if (current != null && current.bodyWeight != null && abs(current.bodyWeight!! - value) < 0.05) return null

        val epoch = if (date == LocalDate.now()) {
            System.currentTimeMillis()
        } else {
            date.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
        }
        val entry = BodyMeasurement(
            id = autoId,
            dateEpochMs = epoch,
            bodyWeight = value,
            notes = sourceNote,
        )
        return (existing.filterNot { it.id == autoId } + entry).sortedByDescending { it.dateEpochMs }
    }

    /**
     * Bounded wearable activity adjustment for the day's nutrition targets.
     * Returns `(calorieBonusKcal, waterBonusMl, effectiveSteps)`. Only counts data for
     * [todayDateKey]; stale snapshots yield `(0, 0, 0)`.
     */
    fun computeWearableActivityAdjustment(
        biometrics: FitbitAirSnapshot?,
        todayDateKey: String,
    ): Triple<Int, Int, Int> {
        if (biometrics == null) return Triple(0, 0, 0)
        if (biometrics.dateStr.isNotBlank() && biometrics.dateStr != todayDateKey) return Triple(0, 0, 0)

        val steps = (maxOfNullable(biometrics.steps, biometrics.watchSteps) ?: 0).coerceAtLeast(0)
        val activeKcal = (biometrics.activeCaloriesBurned ?: 0).coerceAtLeast(0)

        // The base TDEE already contains an activity multiplier, so only reward effort above a baseline.
        val stepBonus = (steps - 6_000).coerceAtLeast(0) * 0.04
        val activeBonus = (activeKcal - 300).coerceAtLeast(0) * 0.5
        val rawBonus = maxOf(stepBonus, activeBonus).coerceIn(0.0, 500.0)
        val calorieBonus = ((rawBonus / 10.0).roundToInt() * 10).coerceIn(0, 500)

        val waterFromSteps = when {
            steps >= 12_000 -> 500
            steps >= 8_000 -> 250
            else -> 0
        }
        val waterFromActive = when {
            activeKcal >= 600 -> 500
            activeKcal >= 400 -> 250
            else -> 0
        }
        val waterBonus = maxOf(waterFromSteps, waterFromActive)

        return Triple(calorieBonus, waterBonus, steps)
    }
}
