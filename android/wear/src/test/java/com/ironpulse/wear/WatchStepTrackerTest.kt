package com.ironpulse.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchStepTrackerTest {

    @Test
    fun computeDailySteps_firstReadingOfDay_setsBaselineAndStartsAtZero() {
        val state = WatchStepTracker.computeDailySteps(
            rawCounter = 12_345f,
            todayDateStr = "2026-12-07",
            savedDateStr = null,
            savedBaseline = 12_345f,
            savedAccumulated = 0,
        )

        assertEquals("2026-12-07", state.dateStr)
        assertEquals(12_345f, state.baseline, 0.001f)
        assertEquals(0, state.accumulated)
        assertEquals(0, state.stepsToday)
    }

    @Test
    fun computeDailySteps_subsequentSameDayReadings_accumulateDeltaAccurately() {
        val initial = WatchStepTracker.computeDailySteps(
            rawCounter = 10_000f,
            todayDateStr = "2026-12-07",
            savedDateStr = null,
            savedBaseline = 10_000f,
            savedAccumulated = 0,
        )

        // Equal reading yields 0 delta
        val unchanged = WatchStepTracker.computeDailySteps(
            rawCounter = 10_000f,
            todayDateStr = "2026-12-07",
            savedDateStr = initial.dateStr,
            savedBaseline = initial.baseline,
            savedAccumulated = initial.accumulated,
        )
        assertEquals(0, unchanged.stepsToday)
        assertEquals(10_000f, unchanged.baseline, 0.001f)

        // Walk 2,450 steps
        val midMorning = WatchStepTracker.computeDailySteps(
            rawCounter = 12_450f,
            todayDateStr = "2026-12-07",
            savedDateStr = unchanged.dateStr,
            savedBaseline = unchanged.baseline,
            savedAccumulated = unchanged.accumulated,
        )
        assertEquals(2_450, midMorning.stepsToday)
        assertEquals(12_450f, midMorning.baseline, 0.001f)
        assertEquals(2_450, midMorning.accumulated)

        // Walk further to 18,320.8 cumulative counter (truncates fractional step to Int)
        val afternoon = WatchStepTracker.computeDailySteps(
            rawCounter = 18_320.8f,
            todayDateStr = "2026-12-07",
            savedDateStr = midMorning.dateStr,
            savedBaseline = midMorning.baseline,
            savedAccumulated = midMorning.accumulated,
        )
        assertEquals(8_320, afternoon.stepsToday)
        assertEquals(18_320.8f, afternoon.baseline, 0.001f)

        // Prior accumulated steps add cleanly to delta
        val withAccumulated = WatchStepTracker.computeDailySteps(
            rawCounter = 11_250f,
            todayDateStr = "2026-12-07",
            savedDateStr = "2026-12-07",
            savedBaseline = 10_000f,
            savedAccumulated = 3_000,
        )
        assertEquals(4_250, withAccumulated.stepsToday)
        assertEquals(4_250, withAccumulated.accumulated)
    }

    @Test
    fun computeDailySteps_midnightDateRollover_resetsDailyStepsAndSetsNewBaseline() {
        val rolledOver = WatchStepTracker.computeDailySteps(
            rawCounter = 24_680f,
            todayDateStr = "2026-12-08",
            savedDateStr = "2026-12-07",
            savedBaseline = 10_000f,
            savedAccumulated = 4_200,
        )

        assertEquals("2026-12-08", rolledOver.dateStr)
        assertEquals(24_680f, rolledOver.baseline, 0.001f)
        assertEquals(0, rolledOver.accumulated)
        assertEquals(0, rolledOver.stepsToday)

        // Subsequent steps on the new day count from the new baseline only
        val nextDayWalk = WatchStepTracker.computeDailySteps(
            rawCounter = 25_180f,
            todayDateStr = "2026-12-08",
            savedDateStr = rolledOver.dateStr,
            savedBaseline = rolledOver.baseline,
            savedAccumulated = rolledOver.accumulated,
        )
        assertEquals("2026-12-08", nextDayWalk.dateStr)
        assertEquals(500, nextDayWalk.stepsToday)
        assertEquals(500, nextDayWalk.accumulated)
    }

    @Test
    fun computeDailySteps_midDayReboot_preservesPreRebootStepsWithoutDoubleCounting() {
        // Morning start -> walk 3,200 steps -> watch reboots mid-day!
        val start = WatchStepTracker.computeDailySteps(10_000f, "2026-12-07", null, 10_000f, 0)
        val beforeReboot = WatchStepTracker.computeDailySteps(13_200f, "2026-12-07", start.dateStr, start.baseline, start.accumulated)
        assertEquals(3_200, beforeReboot.stepsToday)

        // First callback after reboot already has 420 raw steps
        val rebootWithInitialSteps = WatchStepTracker.computeDailySteps(
            rawCounter = 420f,
            todayDateStr = "2026-12-07",
            savedDateStr = beforeReboot.dateStr,
            savedBaseline = beforeReboot.baseline,
            savedAccumulated = beforeReboot.accumulated,
        )
        assertEquals(420f, rebootWithInitialSteps.baseline, 0.001f)
        assertEquals(3_620, rebootWithInitialSteps.accumulated)
        assertEquals(3_620, rebootWithInitialSteps.stepsToday)

        // Walking another 430 steps (rawCounter -> 850) must NOT double-count the initial 420!
        val afterWalkingPostReboot = WatchStepTracker.computeDailySteps(
            rawCounter = 850f,
            todayDateStr = "2026-12-07",
            savedDateStr = rebootWithInitialSteps.dateStr,
            savedBaseline = rebootWithInitialSteps.baseline,
            savedAccumulated = rebootWithInitialSteps.accumulated,
        )
        assertEquals(4_050, afterWalkingPostReboot.stepsToday)
        assertEquals(850f, afterWalkingPostReboot.baseline, 0.001f)
        assertEquals(4_050, afterWalkingPostReboot.accumulated)
    }

    @Test
    fun computeDailySteps_multipleMidDayReboots_preserveStepsWithoutLosingAccumulatedCount() {
        // Reboot #1: had 1,800 accumulated steps before reboot, counter resets to 0
        val reboot1 = WatchStepTracker.computeDailySteps(
            rawCounter = 0f,
            todayDateStr = "2026-12-07",
            savedDateStr = "2026-12-07",
            savedBaseline = 8_000f,
            savedAccumulated = 1_800,
        )
        assertEquals(1_800, reboot1.stepsToday)
        assertEquals(1_800, reboot1.accumulated)

        // Walk 700 steps after reboot #1 -> total 2,500
        val walk1 = WatchStepTracker.computeDailySteps(
            rawCounter = 700f,
            todayDateStr = "2026-12-07",
            savedDateStr = reboot1.dateStr,
            savedBaseline = reboot1.baseline,
            savedAccumulated = reboot1.accumulated,
        )
        assertEquals(2_500, walk1.stepsToday)

        // Reboot #2: counter resets to 120 -> total 2,620
        val reboot2 = WatchStepTracker.computeDailySteps(
            rawCounter = 120f,
            todayDateStr = "2026-12-07",
            savedDateStr = walk1.dateStr,
            savedBaseline = walk1.baseline,
            savedAccumulated = walk1.accumulated,
        )
        assertEquals(2_620, reboot2.stepsToday)
        assertEquals(2_620, reboot2.accumulated)
        assertEquals(120f, reboot2.baseline, 0.001f)

        // Reboot #3: counter drops from 120 to 0 -> total stays 2,620
        val reboot3 = WatchStepTracker.computeDailySteps(
            rawCounter = 0f,
            todayDateStr = "2026-12-07",
            savedDateStr = reboot2.dateStr,
            savedBaseline = reboot2.baseline,
            savedAccumulated = reboot2.accumulated,
        )
        assertEquals(2_620, reboot3.stepsToday)
        assertEquals(2_620, reboot3.accumulated)

        // Post-reboot #3 steps keep climbing cleanly
        val walk3 = WatchStepTracker.computeDailySteps(
            rawCounter = 380f,
            todayDateStr = "2026-12-07",
            savedDateStr = reboot3.dateStr,
            savedBaseline = reboot3.baseline,
            savedAccumulated = reboot3.accumulated,
        )
        assertEquals(3_000, walk3.stepsToday)
    }

    @Test
    fun computeDailySteps_negativeNaNAndInfinityInputs_neverCrashOrProduceNegativeSteps() {
        // Negative raw counter on same day preserves saved accumulated safely
        val negativeSameDay = WatchStepTracker.computeDailySteps(
            rawCounter = -500f,
            todayDateStr = "2026-12-07",
            savedDateStr = "2026-12-07",
            savedBaseline = 1_000f,
            savedAccumulated = 400,
        )
        assertEquals(400, negativeSameDay.stepsToday)

        // Negative raw counter on new day starts at 0
        val negativeNewDay = WatchStepTracker.computeDailySteps(
            rawCounter = -250f,
            todayDateStr = "2026-12-07",
            savedDateStr = null,
            savedBaseline = 0f,
            savedAccumulated = 0,
        )
        assertEquals(0, negativeNewDay.stepsToday)

        // NaN raw counter on same day preserves accumulated steps safely
        val nanSameDay = WatchStepTracker.computeDailySteps(
            rawCounter = Float.NaN,
            todayDateStr = "2026-12-07",
            savedDateStr = "2026-12-07",
            savedBaseline = 1_000f,
            savedAccumulated = 600,
        )
        assertEquals(600, nanSameDay.stepsToday)

        // NaN raw counter on new day returns 0 without crashing
        val nanNewDay = WatchStepTracker.computeDailySteps(
            rawCounter = Float.NaN,
            todayDateStr = "2026-12-07",
            savedDateStr = "2026-12-06",
            savedBaseline = 1_000f,
            savedAccumulated = 600,
        )
        assertEquals(0, nanNewDay.stepsToday)

        // Negative infinity on same day preserves saved accumulated without going negative
        val negInfSameDay = WatchStepTracker.computeDailySteps(
            rawCounter = Float.NEGATIVE_INFINITY,
            todayDateStr = "2026-12-07",
            savedDateStr = "2026-12-07",
            savedBaseline = 1_000f,
            savedAccumulated = 500,
        )
        assertEquals(500, negInfSameDay.stepsToday)

        // Positive infinity on new day and same day (even with savedAccumulated > 0) never overflows!
        val posInfNewDay = WatchStepTracker.computeDailySteps(
            rawCounter = Float.POSITIVE_INFINITY,
            todayDateStr = "2026-12-07",
            savedDateStr = null,
            savedBaseline = 0f,
            savedAccumulated = 0,
        )
        assertEquals(0, posInfNewDay.stepsToday)

        val posInfSameDay = WatchStepTracker.computeDailySteps(
            rawCounter = Float.POSITIVE_INFINITY,
            todayDateStr = "2026-12-07",
            savedDateStr = "2026-12-07",
            savedBaseline = 1_000f,
            savedAccumulated = 1_200,
        )
        assertEquals(1_200, posInfSameDay.stepsToday)
    }

    @Test
    fun estimateActiveCalories_handlesNullZeroNegativeAndScalesPositiveSteps() {
        assertNull(WatchStepTracker.estimateActiveCalories(null))
        assertNull(WatchStepTracker.estimateActiveCalories(0))
        assertNull(WatchStepTracker.estimateActiveCalories(-1))
        assertNull(WatchStepTracker.estimateActiveCalories(-5_000))

        // Small positive step count truncates cleanly to 0
        assertEquals(0, WatchStepTracker.estimateActiveCalories(10))
        assertEquals((100 * 0.045).toInt(), WatchStepTracker.estimateActiveCalories(100))
        assertEquals(45, WatchStepTracker.estimateActiveCalories(1_000))
        assertEquals(378, WatchStepTracker.estimateActiveCalories(8_420))
        assertEquals(450, WatchStepTracker.estimateActiveCalories(10_000))
        assertEquals(900, WatchStepTracker.estimateActiveCalories(20_000))
    }
}
