package com.ironpulse.app

import com.ironpulse.app.data.BiometricsMergeEngine
import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.app.data.RedditAllStarAnalytics
import com.ironpulse.app.data.WatchTelemetryCodec
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.WatchBiometricsSnapshot
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class BiometricsMergeEngineTest {

    // ==================== 1. computeReadinessScore ====================

    @Test
    fun computeReadinessScore_allNullOrActivityOnly_returnsNull() {
        assertNull(
            BiometricsMergeEngine.computeReadinessScore(
                restingHr = null,
                hrvMs = null,
                sleepHours = null,
                sleepScore = null,
                steps = null,
                activeZoneMinutes = null,
            )
        )

        // Steps and active zone minutes alone without a recovery signal must return null
        assertNull(
            BiometricsMergeEngine.computeReadinessScore(
                restingHr = null,
                hrvMs = null,
                sleepHours = null,
                sleepScore = null,
                steps = 12_500,
                activeZoneMinutes = 45,
            )
        )

        // Out-of-range / non-finite recovery signals are ignored -> returns null
        assertNull(
            BiometricsMergeEngine.computeReadinessScore(
                restingHr = 20,
                hrvMs = Double.NaN,
                sleepHours = 0.0,
                sleepScore = 0,
                steps = 10_000,
                activeZoneMinutes = 30,
            )
        )
    }

    @Test
    fun computeReadinessScore_highAndPoorRecoverySignals_scoredAndClampedAccurately() {
        // High sleep (8h) + high HRV (75ms) + low RHR (54) -> (100*0.35 + 100*0.25 + 92*0.20) / 0.80 = 98
        val highScore = BiometricsMergeEngine.computeReadinessScore(
            restingHr = 54,
            hrvMs = 75.0,
            sleepHours = 8.0,
            sleepScore = null,
            steps = null,
            activeZoneMinutes = null,
        )
        assertNotNull(highScore)
        assertEquals(98, highScore)
        assertTrue(highScore!! >= 80)
        assertTrue(highScore in 0..100)

        // Poor sleep (4.5h) + high RHR (78) + low HRV (25ms) -> (56.25*0.35 + 50*0.25 + 44*0.20) / 0.80 = 51
        val poorScore = BiometricsMergeEngine.computeReadinessScore(
            restingHr = 78,
            hrvMs = 25.0,
            sleepHours = 4.5,
            sleepScore = null,
            steps = null,
            activeZoneMinutes = null,
        )
        assertNotNull(poorScore)
        assertEquals(51, poorScore)
        assertTrue(poorScore!! < 60)
        assertTrue(poorScore < highScore)
        assertTrue(poorScore in 0..100)

        // Extreme high values clamp cleanly at 100
        val maxed = BiometricsMergeEngine.computeReadinessScore(
            restingHr = 35,
            hrvMs = 300.0,
            sleepHours = 12.0,
            sleepScore = 150,
            steps = 50_000,
            activeZoneMinutes = 180,
        )
        assertEquals(100, maxed)

        // Very poor signals stay clamped within 0..100
        val veryPoor = BiometricsMergeEngine.computeReadinessScore(
            restingHr = 130,
            hrvMs = 1.0,
            sleepHours = 0.5,
            sleepScore = null,
            steps = 0,
            activeZoneMinutes = 0,
        )
        assertNotNull(veryPoor)
        assertTrue(veryPoor!! in 0..100)
        assertEquals(15, veryPoor)
    }

    @Test
    fun computeReadinessScore_prefersSleepScoreOverSleepHours_andIgnoresInvalidMetrics() {
        val withSleepScore = BiometricsMergeEngine.computeReadinessScore(
            restingHr = null,
            hrvMs = null,
            sleepHours = 4.0,
            sleepScore = 90,
            steps = null,
            activeZoneMinutes = null,
        )
        assertEquals(90, withSleepScore)

        // Valid RHR survives NaN/Infinity HRV and invalid sleep
        val rhrOnly = BiometricsMergeEngine.computeReadinessScore(
            restingHr = 50,
            hrvMs = Double.POSITIVE_INFINITY,
            sleepHours = Double.NaN,
            sleepScore = -5,
            steps = -100,
            activeZoneMinutes = -10,
        )
        assertEquals(100, rhrOnly)
    }

    // ==================== 2. merge ====================

    @Test
    fun merge_sameDayWatchHealthConnectAndFitbitMcp_mergesMaxTotalsPreservesPartialsAndDeduplicatesLabels() {
        val today = "2026-12-07"
        val watchSnap = FitbitAirSnapshot(
            dateStr = today,
            deviceName = "Pixel Watch 3",
            steps = 7_200,
            liveHeartRate = 76,
            activeCaloriesBurned = 340,
            watchDeviceName = "Pixel Watch 3",
            watchSteps = 7_200,
            watchHeartRate = 76,
            sourceLabel = BiometricsMergeEngine.SOURCE_WATCH,
            syncedAtEpochMs = 1_000L,
            watchSyncedAtEpochMs = 1_000L,
        )
        val hcSnap = FitbitAirSnapshot(
            dateStr = today,
            deviceName = BiometricsMergeEngine.SOURCE_HEALTH_CONNECT,
            steps = 8_400,
            caloriesBurned = 2_200,
            activeCaloriesBurned = 310,
            liveHeartRate = 82,
            sleepHours = 7.6,
            spo2Pct = 98.1,
            weightKg = 80.2,
            sourceLabel = BiometricsMergeEngine.SOURCE_HEALTH_CONNECT,
            syncedAtEpochMs = 2_000L,
            healthConnectSyncedAtEpochMs = 2_000L,
        )
        val mcpSnap = FitbitAirSnapshot(
            dateStr = today,
            deviceName = "Fitbit Air",
            steps = 7_900,
            activeZoneMinutes = 38,
            caloriesBurned = 2_380,
            restingHeartRate = 55,
            hrvMs = 68.0,
            sleepScore = 85,
            sourceLabel = "Fitbit Air (MCP)",
            syncedAtEpochMs = 3_000L,
            mcpSyncedAtEpochMs = 3_000L,
        )

        val afterHc = BiometricsMergeEngine.merge(watchSnap, hcSnap)
        assertEquals("Pixel Watch 3", afterHc.deviceName)
        assertEquals(8_400, afterHc.steps)
        assertEquals(340, afterHc.activeCaloriesBurned)
        assertEquals(82, afterHc.liveHeartRate)

        val mergedAll = BiometricsMergeEngine.merge(afterHc, mcpSnap)
        assertEquals(today, mergedAll.dateStr)
        assertEquals("Fitbit Air", mergedAll.deviceName)
        assertEquals(8_400, mergedAll.steps)
        assertEquals(340, mergedAll.activeCaloriesBurned)
        assertEquals(2_380, mergedAll.caloriesBurned)
        assertEquals(82, mergedAll.liveHeartRate) // preserved when MCP has null liveHeartRate
        assertEquals(7_200, mergedAll.watchSteps)
        assertEquals(76, mergedAll.watchHeartRate)
        assertEquals("Pixel Watch 3", mergedAll.watchDeviceName)
        assertEquals(38, mergedAll.activeZoneMinutes)
        assertEquals(55, mergedAll.restingHeartRate)
        assertEquals(68.0, mergedAll.hrvMs!!, 0.01)
        assertEquals(7.6, mergedAll.sleepHours!!, 0.01)
        assertEquals(85, mergedAll.sleepScore)
        assertEquals(98.1, mergedAll.spo2Pct!!, 0.01)
        assertEquals(80.2, mergedAll.weightKg!!, 0.01)
        assertNotNull(mergedAll.readinessScore)
        assertTrue(mergedAll.readinessScore!! in 0..100)
        assertEquals("Wear OS Watch + Health Connect + Fitbit Air (MCP)", mergedAll.sourceLabel)
        assertEquals(3_000L, mergedAll.syncedAtEpochMs)
        assertEquals(1_000L, mergedAll.watchSyncedAtEpochMs)
        assertEquals(2_000L, mergedAll.healthConnectSyncedAtEpochMs)
        assertEquals(3_000L, mergedAll.mcpSyncedAtEpochMs)

        // Merging a repeat Watch packet must not duplicate sourceLabel segments
        val afterRepeatWatch = BiometricsMergeEngine.merge(
            mergedAll,
            watchSnap.copy(steps = 9_100, liveHeartRate = 88, watchHeartRate = 88, syncedAtEpochMs = 4_000L),
        )
        assertEquals("Wear OS Watch + Health Connect + Fitbit Air (MCP)", afterRepeatWatch.sourceLabel)
        assertEquals(9_100, afterRepeatWatch.steps)
        assertEquals(88, afterRepeatWatch.liveHeartRate)
        assertEquals(55, afterRepeatWatch.restingHeartRate)
        assertEquals(7.6, afterRepeatWatch.sleepHours!!, 0.01)
    }

    @Test
    fun merge_dayRollover_doesNotCarryOverYesterdaysStepsOrRecovery() {
        val yesterday = FitbitAirSnapshot(
            dateStr = "2026-12-06",
            deviceName = "Fitbit Air",
            steps = 15_400,
            caloriesBurned = 2_950,
            activeCaloriesBurned = 680,
            restingHeartRate = 54,
            hrvMs = 72.0,
            sleepHours = 8.1,
            spo2Pct = 98.0,
            weightKg = 80.0,
            sourceLabel = "Fitbit Air (MCP)",
            syncedAtEpochMs = 1_000L,
        )
        val today = FitbitAirSnapshot(
            dateStr = "2026-12-07",
            deviceName = "Pixel Watch 3",
            steps = 380,
            liveHeartRate = 71,
            sourceLabel = BiometricsMergeEngine.SOURCE_WATCH,
            syncedAtEpochMs = 2_000L,
        )

        val merged = BiometricsMergeEngine.merge(yesterday, today)
        assertEquals("2026-12-07", merged.dateStr)
        assertEquals(380, merged.steps)
        assertEquals(71, merged.liveHeartRate)
        assertNull(merged.caloriesBurned)
        assertNull(merged.activeCaloriesBurned)
        assertNull(merged.restingHeartRate)
        assertNull(merged.hrvMs)
        assertNull(merged.sleepHours)
        assertNull(merged.spo2Pct)
        assertNull(merged.weightKg)
        assertEquals(BiometricsMergeEngine.SOURCE_WATCH, merged.sourceLabel)
    }

    // ==================== 3. fromWatchTelemetry ====================

    @Test
    fun fromWatchTelemetry_mergesWatchFieldsAndPreservesExistingSameDayFitbitRecovery() {
        val today = "2026-12-07"
        val existingFitbit = FitbitAirSnapshot(
            dateStr = today,
            deviceName = "Fitbit Air",
            steps = 5_100,
            restingHeartRate = 55,
            hrvMs = 66.0,
            sleepHours = 7.8,
            sleepScore = 84,
            spo2Pct = 97.6,
            weightKg = 79.4,
            sourceLabel = "Fitbit Air (MCP)",
            syncedAtEpochMs = 1_733_550_000_000L,
            mcpSyncedAtEpochMs = 1_733_550_000_000L,
        )
        val watch = WatchBiometricsSnapshot(
            dateStr = today,
            deviceName = "Galaxy Watch 7",
            heartRateBpm = 84,
            stepsToday = 6_850,
            activeCaloriesEst = 308,
            syncedAtEpochMs = 1_733_560_000_000L,
        )

        val merged = BiometricsMergeEngine.fromWatchTelemetry(watch, existingFitbit)
        assertEquals(today, merged.dateStr)
        assertEquals("Fitbit Air", merged.deviceName)
        assertEquals("Galaxy Watch 7", merged.watchDeviceName)
        assertEquals(6_850, merged.steps)
        assertEquals(6_850, merged.watchSteps)
        assertEquals(84, merged.liveHeartRate)
        assertEquals(84, merged.watchHeartRate)
        assertEquals(308, merged.activeCaloriesBurned)
        assertEquals(1_733_560_000_000L, merged.watchSyncedAtEpochMs)
        assertEquals(1_733_560_000_000L, merged.syncedAtEpochMs)
        // Existing Fitbit recovery metrics stay intact
        assertEquals(55, merged.restingHeartRate)
        assertEquals(66.0, merged.hrvMs!!, 0.01)
        assertEquals(7.8, merged.sleepHours!!, 0.01)
        assertEquals(84, merged.sleepScore)
        assertEquals(97.6, merged.spo2Pct!!, 0.01)
        assertEquals(79.4, merged.weightKg!!, 0.01)
        assertEquals("Fitbit Air (MCP) + Wear OS Watch", merged.sourceLabel)
        assertNotNull(merged.readinessScore)

        // Out-of-range watch HR (< 25 or > 240) and negative steps are filtered out safely
        val invalidWatch = WatchBiometricsSnapshot(
            dateStr = today,
            deviceName = "Galaxy Watch 7",
            heartRateBpm = 999,
            stepsToday = -100,
            activeCaloriesEst = -50,
            syncedAtEpochMs = 1_733_570_000_000L,
        )
        val filtered = BiometricsMergeEngine.fromWatchTelemetry(invalidWatch, null)
        assertNull(filtered.liveHeartRate)
        assertNull(filtered.watchHeartRate)
        assertNull(filtered.steps)
        assertNull(filtered.activeCaloriesBurned)
    }

    @Test
    fun fromWatchTelemetry_defaultsBlankDateAndDevice_andIgnoresYesterdaySnapshot() {
        val yesterday = FitbitAirSnapshot(
            dateStr = "2026-12-01",
            steps = 14_000,
            sleepHours = 8.0,
            restingHeartRate = 54,
            sourceLabel = "Fitbit Air (MCP)",
        )
        val watch = WatchBiometricsSnapshot(
            dateStr = "",
            deviceName = "   ",
            heartRateBpm = 72,
            stepsToday = 950,
            activeCaloriesEst = 42,
            syncedAtEpochMs = 0L,
        )

        val result = BiometricsMergeEngine.fromWatchTelemetry(watch, yesterday)
        assertEquals(LocalDate.now().toString(), result.dateStr)
        assertEquals(BiometricsMergeEngine.SOURCE_WATCH, result.deviceName)
        assertEquals(BiometricsMergeEngine.SOURCE_WATCH, result.watchDeviceName)
        assertEquals(950, result.steps)
        assertEquals(72, result.liveHeartRate)
        assertEquals(42, result.activeCaloriesBurned)
        assertTrue(result.watchSyncedAtEpochMs > 0L)
        assertNull(result.sleepHours)
        assertNull(result.restingHeartRate)
    }

    // ==================== 4. mergeAutoWeightMeasurement ====================

    @Test
    fun mergeAutoWeightMeasurement_insertsUpdatesInPlaceAndNeverOverridesManualEntries() {
        val dateKey = "2026-12-07"
        val zone = ZoneId.systemDefault()

        // 1. First sync inserts an auto_weight_ entry rounded to 1 decimal
        val first = BiometricsMergeEngine.mergeAutoWeightMeasurement(
            existing = emptyList(),
            weightKg = 80.24,
            dateKey = dateKey,
            sourceNote = "Auto-synced from Fitbit Air MCP",
            weightUnit = "kg",
        )
        assertNotNull(first)
        assertEquals(1, first!!.size)
        assertEquals("${BiometricsMergeEngine.AUTO_WEIGHT_ID_PREFIX}$dateKey", first[0].id)
        assertEquals(80.2, first[0].bodyWeight!!, 0.001)
        assertEquals("Auto-synced from Fitbit Air MCP", first[0].notes)

        // 2. Repeat same-day sync with effectively identical weight returns null (no duplicates, no churn)
        assertNull(
            BiometricsMergeEngine.mergeAutoWeightMeasurement(
                existing = first,
                weightKg = 80.21,
                dateKey = dateKey,
                sourceNote = "Auto-synced from Fitbit Air MCP",
                weightUnit = "kg",
            )
        )

        // 3. Repeat same-day sync with updated weight updates in-place with zero duplicates
        val updated = BiometricsMergeEngine.mergeAutoWeightMeasurement(
            existing = first,
            weightKg = 80.76,
            dateKey = dateKey,
            sourceNote = "Auto-synced from Health Connect",
            weightUnit = "kg",
        )
        assertNotNull(updated)
        assertEquals(1, updated!!.size)
        assertEquals("${BiometricsMergeEngine.AUTO_WEIGHT_ID_PREFIX}$dateKey", updated[0].id)
        assertEquals(80.8, updated[0].bodyWeight!!, 0.001)
        assertEquals("Auto-synced from Health Connect", updated[0].notes)

        // 4. Manual body-weight measurement on the same day is left untouched (returns null)
        val sameDayEpoch = LocalDate.parse(dateKey).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val manualSameDay = BodyMeasurement(
            id = "manual-1",
            dateEpochMs = sameDayEpoch,
            bodyWeight = 79.9,
            notes = "Morning weigh-in",
        )
        assertNull(
            BiometricsMergeEngine.mergeAutoWeightMeasurement(
                existing = listOf(manualSameDay),
                weightKg = 80.5,
                dateKey = dateKey,
                sourceNote = "Auto-synced",
                weightUnit = "kg",
            )
        )

        // 5. Same-day non-weight measurement (e.g. waist only) does not block auto-weight
        val waistOnly = BodyMeasurement(
            id = "manual-waist",
            dateEpochMs = sameDayEpoch,
            bodyWeight = null,
            waistCm = 82.5,
        )
        val withWaist = BiometricsMergeEngine.mergeAutoWeightMeasurement(
            existing = listOf(waistOnly),
            weightKg = 80.5,
            dateKey = dateKey,
            sourceNote = "Auto-synced",
            weightUnit = "kg",
        )
        assertNotNull(withWaist)
        assertEquals(2, withWaist!!.size)

        // 6. Manual entry on a different day is preserved and sorted newest-first
        val previousDayEpoch = LocalDate.parse("2026-12-06").atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
        val manualYesterday = BodyMeasurement(
            id = "manual-yesterday",
            dateEpochMs = previousDayEpoch,
            bodyWeight = 81.0,
        )
        val twoDays = BiometricsMergeEngine.mergeAutoWeightMeasurement(
            existing = listOf(manualYesterday),
            weightKg = 80.4,
            dateKey = dateKey,
            sourceNote = "Auto-synced",
            weightUnit = "kg",
        )
        assertNotNull(twoDays)
        assertEquals(2, twoDays!!.size)
        assertEquals("${BiometricsMergeEngine.AUTO_WEIGHT_ID_PREFIX}$dateKey", twoDays[0].id)
        assertEquals("manual-yesterday", twoDays[1].id)
    }

    @Test
    fun mergeAutoWeightMeasurement_convertsKgToLb_andRejectsInvalidValues() {
        val converted = BiometricsMergeEngine.mergeAutoWeightMeasurement(
            existing = emptyList(),
            weightKg = 80.0,
            dateKey = "2026-12-07",
            sourceNote = "Auto-synced",
            weightUnit = "lb",
        )
        assertNotNull(converted)
        // 80.0 * 2.20462 = 176.3696 -> 176.4 lb
        assertEquals(176.4, converted!![0].bodyWeight!!, 0.01)

        // Null, non-finite, out-of-range (< 20 or > 400 kg), and bad date strings return null
        val invalidWeights = listOf(
            null,
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
            -10.0,
            0.0,
            19.9,
            400.1,
            500.0,
        )
        for (bad in invalidWeights) {
            assertNull(
                "Expected null for invalid weight=$bad",
                BiometricsMergeEngine.mergeAutoWeightMeasurement(
                    existing = emptyList(),
                    weightKg = bad,
                    dateKey = "2026-12-07",
                    sourceNote = "Auto-synced",
                )
            )
        }

        assertNull(
            BiometricsMergeEngine.mergeAutoWeightMeasurement(
                existing = emptyList(),
                weightKg = 80.0,
                dateKey = "not-a-date",
                sourceNote = "Auto-synced",
            )
        )
    }

    // ==================== 5. computeWearableActivityAdjustment ====================

    @Test
    fun computeWearableActivityAdjustment_handlesActiveKcalStepFallbackWaterBonusesAndStaleDates() {
        val today = "2026-12-07"

        // Null snapshot -> zero adjustments
        assertEquals(
            Triple(0, 0, 0),
            BiometricsMergeEngine.computeWearableActivityAdjustment(null, today),
        )

        // Stale yesterday snapshot is ignored even with huge steps / active kcal
        val yesterday = FitbitAirSnapshot(
            dateStr = "2026-12-06",
            steps = 20_000,
            activeCaloriesBurned = 1_200,
        )
        assertEquals(
            Triple(0, 0, 0),
            BiometricsMergeEngine.computeWearableActivityAdjustment(yesterday, today),
        )

        // Below baseline (<= 6,000 steps and <= 300 active kcal) -> 0 calorie bonus, 0 water bonus
        val sedentary = FitbitAirSnapshot(
            dateStr = today,
            steps = 4_200,
            activeCaloriesBurned = 220,
        )
        assertEquals(
            Triple(0, 0, 4_200),
            BiometricsMergeEngine.computeWearableActivityAdjustment(sedentary, today),
        )

        // Active kcal above 300 baseline: (500 - 300) * 0.5 = 100 kcal; >= 400 active kcal -> +250 ml water
        val activeMedium = FitbitAirSnapshot(
            dateStr = today,
            steps = 4_000,
            activeCaloriesBurned = 500,
        )
        assertEquals(
            Triple(100, 250, 4_000),
            BiometricsMergeEngine.computeWearableActivityAdjustment(activeMedium, today),
        )

        // Very high active kcal caps calorie bonus at +500 kcal and water bonus at +500 ml (>= 600 active kcal)
        val activeExtreme = FitbitAirSnapshot(
            dateStr = today,
            steps = 5_000,
            activeCaloriesBurned = 1_800,
        )
        assertEquals(
            Triple(500, 500, 5_000),
            BiometricsMergeEngine.computeWearableActivityAdjustment(activeExtreme, today),
        )

        // Step-only fallback (no activeCaloriesBurned): (11,000 - 6,000) * 0.04 = 200 kcal; >= 8k steps -> +250 ml
        val stepsOnlyMid = FitbitAirSnapshot(
            dateStr = today,
            steps = 11_000,
            activeCaloriesBurned = null,
        )
        assertEquals(
            Triple(200, 250, 11_000),
            BiometricsMergeEngine.computeWearableActivityAdjustment(stepsOnlyMid, today),
        )

        // Step-only high (>= 12k steps -> +500 ml water, calorie bonus capped at +500 kcal)
        val stepsOnlyHigh = FitbitAirSnapshot(
            dateStr = today,
            steps = 25_000,
            activeCaloriesBurned = null,
        )
        assertEquals(
            Triple(500, 500, 25_000),
            BiometricsMergeEngine.computeWearableActivityAdjustment(stepsOnlyHigh, today),
        )

        // Uses maxOf(steps, watchSteps)
        val watchHigherSteps = FitbitAirSnapshot(
            dateStr = today,
            steps = 3_000,
            watchSteps = 9_000,
            activeCaloriesBurned = null,
        )
        assertEquals(
            Triple(120, 250, 9_000),
            BiometricsMergeEngine.computeWearableActivityAdjustment(watchHigherSteps, today),
        )
    }

    // ==================== 6. NutritionEngine.calculateTargets with Wearable Biometrics ====================

    @Test
    fun nutritionEngine_wearableActivityFlagCustomTargetAndStaleSnapshotBehavior() {
        val today = "2026-12-07"
        val baseSettings = AppSettings(
            userAge = 28,
            userHeightCm = 178,
            userGender = "male",
            startingBodyWeight = 80.0,
            weightUnit = "kg",
            weeklyWorkoutGoal = 4,
            fitnessGoal = "muscle_building",
            waterGoalMl = 2_750,
            useWearableActivityInTdee = true,
            customCalorieTarget = null,
        )
        val activeToday = FitbitAirSnapshot(
            dateStr = today,
            steps = 13_000,
            activeCaloriesBurned = 700,
        )

        val baseline = NutritionEngine.calculateTargets(
            settings = baseSettings,
            biometrics = null,
            todayDateKey = today,
        )
        val withWearable = NutritionEngine.calculateTargets(
            settings = baseSettings,
            biometrics = activeToday,
            todayDateKey = today,
        )

        // stepBonus = (13000 - 6000) * 0.04 = 280; activeBonus = (700 - 300) * 0.5 = 200 -> bonus = 280 kcal; water +500 ml
        assertEquals(280, withWearable.wearableActivityBonusKcal)
        assertEquals(baseline.targetCalories + 280, withWearable.targetCalories)
        assertEquals(baseline.waterTargetMl + 500, withWearable.waterTargetMl)
        assertEquals(13_000, withWearable.wearableStepsToday)
        assertEquals(700, withWearable.wearableActiveCalories)

        // Custom calorie target is never altered by wearable activity bonus
        val withCustomTarget = NutritionEngine.calculateTargets(
            settings = baseSettings.copy(customCalorieTarget = 2_400),
            biometrics = activeToday,
            todayDateKey = today,
        )
        assertEquals(2_400, withCustomTarget.targetCalories)
        assertEquals(0, withCustomTarget.wearableActivityBonusKcal)
        assertEquals(13_000, withCustomTarget.wearableStepsToday)
        assertEquals(700, withCustomTarget.wearableActiveCalories)

        // useWearableActivityInTdee = false completely ignores wearable biometrics
        val wearableDisabled = NutritionEngine.calculateTargets(
            settings = baseSettings.copy(useWearableActivityInTdee = false),
            biometrics = activeToday,
            todayDateKey = today,
        )
        assertEquals(baseline.targetCalories, wearableDisabled.targetCalories)
        assertEquals(baseline.waterTargetMl, wearableDisabled.waterTargetMl)
        assertEquals(0, wearableDisabled.wearableActivityBonusKcal)
        assertNull(wearableDisabled.wearableStepsToday)
        assertNull(wearableDisabled.wearableActiveCalories)

        // Stale yesterday snapshot is ignored for today's targets
        val staleTargets = NutritionEngine.calculateTargets(
            settings = baseSettings,
            biometrics = activeToday.copy(dateStr = "2026-12-06"),
            todayDateKey = today,
        )
        assertEquals(baseline.targetCalories, staleTargets.targetCalories)
        assertEquals(baseline.waterTargetMl, staleTargets.waterTargetMl)
        assertEquals(0, staleTargets.wearableActivityBonusKcal)
        assertNull(staleTargets.wearableStepsToday)
        assertNull(staleTargets.wearableActiveCalories)
    }

    // ==================== 7. RedditAllStarAnalytics.computeAdaptiveExpenditure with Biometrics ====================

    @Test
    fun adaptiveExpenditure_appendsWearableAveragesAndHandlesEmptyAndSingleDayHistory() {
        val now = System.currentTimeMillis()
        val dayMs = 86_400_000L
        val settings = AppSettings(
            userAge = 28,
            userHeightCm = 178,
            startingBodyWeight = 80.0,
            weightUnit = "kg",
            fitnessGoal = "fat_loss",
            weeklyWorkoutGoal = 4,
        )

        // Empty history -> no crash and no wearable note
        val emptyInsight = RedditAllStarAnalytics.computeAdaptiveExpenditure(
            settings = settings,
            measurements = emptyList(),
            nutritionLogs = emptyList(),
            biometricsHistory = emptyList(),
        )
        assertFalse(emptyInsight.hasEnoughData)
        assertFalse(emptyInsight.detail.contains("Wearable avg"))

        // Single-day history (even with insufficient weight/meal data) appends 1d wearable note cleanly
        val singleDayHistory = listOf(
            FitbitAirSnapshot(
                dateStr = "2026-12-07",
                steps = null,
                watchSteps = 10_500,
                activeCaloriesBurned = 480,
            )
        )
        val singleDayInsight = RedditAllStarAnalytics.computeAdaptiveExpenditure(
            settings = settings,
            measurements = emptyList(),
            nutritionLogs = emptyList(),
            biometricsHistory = singleDayHistory,
        )
        assertFalse(singleDayInsight.hasEnoughData)
        assertTrue(
            "Expected 1d wearable summary, got: ${singleDayInsight.detail}",
            singleDayInsight.detail.contains("Wearable avg (1d): 10,500 steps/day • 480 active kcal/day."),
        )

        // Zero-only wearable history produces no wearable note and never crashes
        val zeroHistory = listOf(
            FitbitAirSnapshot(dateStr = "2026-12-07", steps = 0, activeCaloriesBurned = 0)
        )
        val zeroInsight = RedditAllStarAnalytics.computeAdaptiveExpenditure(
            settings = settings,
            measurements = emptyList(),
            nutritionLogs = emptyList(),
            biometricsHistory = zeroHistory,
        )
        assertFalse(zeroInsight.detail.contains("Wearable avg"))

        // Full multi-day insight (> 7 days in history) averages only the newest 7 days
        val weights = listOf(
            BodyMeasurement("w1", now - 10 * dayMs, bodyWeight = 81.0),
            BodyMeasurement("w2", now - 7 * dayMs, bodyWeight = 80.4),
            BodyMeasurement("w3", now - 3 * dayMs, bodyWeight = 79.8),
            BodyMeasurement("w4", now, bodyWeight = 79.2),
        )
        val meals = (1..7).map { d ->
            NutritionLogEntry(
                id = "m$d",
                dateKey = "2026-12-0$d",
                name = "Daily Food",
                calories = 2_500,
                proteinGrams = 180.0,
            )
        }
        val nineDays = listOf(
            // Older days outside the 7-day window must be excluded from the average
            FitbitAirSnapshot(dateStr = "2026-11-29", steps = 1_000, activeCaloriesBurned = 50),
            FitbitAirSnapshot(dateStr = "2026-11-30", steps = 1_000, activeCaloriesBurned = 50),
        ) + (1..7).map { d ->
            FitbitAirSnapshot(
                dateStr = "2026-12-0$d",
                steps = 10_000,
                activeCaloriesBurned = 500,
            )
        }
        val fullInsight = RedditAllStarAnalytics.computeAdaptiveExpenditure(
            settings = settings,
            measurements = weights,
            nutritionLogs = meals,
            biometricsHistory = nineDays,
        )
        assertTrue(fullInsight.hasEnoughData)
        assertTrue(
            "Expected 7d wearable summary, got: ${fullInsight.detail}",
            fullInsight.detail.contains("Wearable avg (7d): 10,000 steps/day • 500 active kcal/day."),
        )
    }

    // ==================== 8. WatchTelemetryCodec ====================

    @Test
    fun watchTelemetryCodec_roundTripsJsonHandlesCorruptPayloadsAndValidatesHeartRateRange() {
        val serializer = Json { encodeDefaults = true }
        val original = WatchBiometricsSnapshot(
            dateStr = "2026-12-07",
            deviceName = "Pixel Watch 3",
            heartRateBpm = 74,
            stepsToday = 9_120,
            activeCaloriesEst = 410,
            syncedAtEpochMs = 1_733_560_000_123L,
        )

        val encoded = serializer.encodeToString(original)
        val decoded = WatchTelemetryCodec.decode(encoded)
        assertEquals(original, decoded)

        // Unknown keys & explicit nulls on defaulted fields decode cleanly
        val withExtras = WatchTelemetryCodec.decode(
            """{"dateStr":"2026-12-07","deviceName":null,"heartRateBpm":82,"stepsToday":4200,"extraField":true}"""
        )
        assertNotNull(withExtras)
        assertEquals("2026-12-07", withExtras!!.dateStr)
        assertEquals("Wear OS Watch", withExtras.deviceName)
        assertEquals(82, withExtras.heartRateBpm)
        assertEquals(4_200, withExtras.stepsToday)

        // Corrupt / truncated / empty / non-object JSON returns null cleanly
        assertNull(WatchTelemetryCodec.decode(""))
        assertNull(WatchTelemetryCodec.decode("   "))
        assertNull(WatchTelemetryCodec.decode("not valid json"))
        assertNull(WatchTelemetryCodec.decode("""{"dateStr":"2026-12-07","stepsToday":12"""))
        assertNull(WatchTelemetryCodec.decode("[1, 2, 3]"))

        // Heart-rate-only text messages accept valid physiological bounds (25..240) and reject out-of-range
        val validHr = WatchTelemetryCodec.fromHeartRateText(" 142 ")
        assertNotNull(validHr)
        assertEquals(142, validHr!!.heartRateBpm)
        assertTrue(validHr.syncedAtEpochMs > 0L)
        assertEquals(25, WatchTelemetryCodec.fromHeartRateText("25")?.heartRateBpm)
        assertEquals(240, WatchTelemetryCodec.fromHeartRateText("240")?.heartRateBpm)

        assertNull(WatchTelemetryCodec.fromHeartRateText("24"))
        assertNull(WatchTelemetryCodec.fromHeartRateText("0"))
        assertNull(WatchTelemetryCodec.fromHeartRateText("-10"))
        assertNull(WatchTelemetryCodec.fromHeartRateText("241"))
        assertNull(WatchTelemetryCodec.fromHeartRateText("300"))
        assertNull(WatchTelemetryCodec.fromHeartRateText(""))
        assertNull(WatchTelemetryCodec.fromHeartRateText("bpm"))
    }
}
