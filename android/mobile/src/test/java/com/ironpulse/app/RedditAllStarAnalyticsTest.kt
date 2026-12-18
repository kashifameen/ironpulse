package com.ironpulse.app

import com.ironpulse.app.data.RedditAllStarAnalytics
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.NutritionLogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class RedditAllStarAnalyticsTest {

    @Test
    fun `smooths volatile scale weights into stable EMA trend`() {
        val day = 86_400_000L
        val logs = listOf(
            BodyMeasurement("1", 1 * day, bodyWeight = 80.0),
            BodyMeasurement("2", 2 * day, bodyWeight = 81.2), // sudden water spike
            BodyMeasurement("3", 3 * day, bodyWeight = 79.8),
            BodyMeasurement("4", 4 * day, bodyWeight = 79.4),
        )
        val trend = RedditAllStarAnalytics.computeWeightTrend(logs)
        assertEquals(4, trend.size)
        // Day 2 trend should absorb spike smoothly (80.3 instead of jumping to 81.2)
        assertEquals(80.3, trend[1].trendWeight, 0.05)
        assertTrue(trend.last().trendWeight < trend[1].trendWeight)
    }

    @Test
    fun `estimates adaptive TDEE higher when losing weight on high intake`() {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val settings = AppSettings(
            userAge = 28,
            userHeightCm = 178,
            startingBodyWeight = 80.0,
            weightUnit = "kg",
            fitnessGoal = "fat_loss",
            weeklyWorkoutGoal = 4,
        )
        val weights = listOf(
            BodyMeasurement("a", now - 10 * day, bodyWeight = 81.0),
            BodyMeasurement("b", now - 7 * day, bodyWeight = 80.5),
            BodyMeasurement("c", now - 3 * day, bodyWeight = 79.8),
            BodyMeasurement("d", now, bodyWeight = 79.2),
        )
        val meals = (1..7).map { d ->
            NutritionLogEntry(
                id = "m$d",
                dateKey = "2026-12-0$d",
                name = "Daily Food",
                calories = 2600,
                proteinGrams = 180.0,
            )
        }
        val insight = RedditAllStarAnalytics.computeAdaptiveExpenditure(settings, weights, meals)
        assertTrue(insight.hasEnoughData)
        assertTrue(insight.weeklyWeightDelta < 0.0)
        assertTrue(insight.estimatedRealTdee > insight.formulaTdee)
    }

    // ---- Adaptive target ignores scale noise (same rule as the website) ----

    private val utc = ZoneOffset.UTC
    private fun weighIn(id: String, date: String, kg: Double, hour: Int = 8) = BodyMeasurement(
        id, LocalDate.parse(date).atTime(hour, 0).toInstant(utc).toEpochMilli(), bodyWeight = kg,
    )
    private val noiseSettings = AppSettings(
        userAge = 30, userHeightCm = 180, startingBodyWeight = 80.0, weightUnit = "kg",
        fitnessGoal = "fat_loss", weeklyWorkoutGoal = 4,
    )
    private val twoWeeksAt2600 = (1..14).map { d ->
        NutritionLogEntry(id = "f$d", dateKey = "2026-12-${"%02d".format(d)}", name = "Day", calories = 2600, proteinGrams = 150.0)
    }
    private fun adaptive(weights: List<BodyMeasurement>) = RedditAllStarAnalytics.computeAdaptiveExpenditure(
        settings = noiseSettings, measurements = weights, nutritionLogs = twoWeeksAt2600,
        todayKey = "2026-12-15", zone = utc,
    )

    @Test
    fun `weight trend keeps one weigh-in a day, the latest`() {
        val trend = RedditAllStarAnalytics.computeWeightTrend(
            listOf(
                weighIn("a", "2026-12-05", 88.0, hour = 7), // typo
                weighIn("b", "2026-12-05", 81.0, hour = 9), // corrected later that morning
                weighIn("c", "2026-12-01", 80.0),
            ),
            utc,
        )
        assertEquals(listOf(80.0, 81.0), trend.map { it.rawWeight })
    }

    @Test
    fun `an overnight kilo is water, not a reason to cut the target`() {
        val insight = adaptive(listOf(weighIn("a", "2026-12-13", 80.0), weighIn("b", "2026-12-14", 81.0)))
        assertFalse(insight.hasEnoughData)
        assertEquals(insight.formulaTdee, insight.estimatedRealTdee)
        assertTrue(insight.detail, insight.detail.contains("a weigh-in at least a week before your latest one"))
    }

    @Test
    fun `a corrected typo on one day does not count twice`() {
        val insight = adaptive(
            listOf(
                weighIn("a", "2026-12-14", 88.0, hour = 7),
                weighIn("b", "2026-12-14", 81.0, hour = 9),
                weighIn("c", "2026-12-09", 82.0),
            ),
        )
        assertFalse(insight.hasEnoughData)
        assertEquals(81.0, insight.latestRawWeight!!, 0.001)
    }

    @Test
    fun `old or far-apart weigh-ins say nothing about this month's food`() {
        val stale = adaptive(listOf(weighIn("a", "2026-10-01", 80.0), weighIn("b", "2026-10-10", 80.0)))
        assertFalse(stale.hasEnoughData)
        assertTrue(stale.detail, stale.detail.contains("a weigh-in in the last two weeks"))
        val farApart = adaptive(listOf(weighIn("a", "2026-08-01", 90.0), weighIn("b", "2026-12-14", 80.0)))
        assertFalse(farApart.hasEnoughData)
    }

    @Test
    fun `weigh-ins a week apart with steady weight give the blended intake`() {
        val insight = adaptive(listOf(weighIn("a", "2026-12-07", 80.0), weighIn("b", "2026-12-14", 80.0)))
        assertTrue(insight.hasEnoughData)
        assertEquals(0.0, insight.weeklyWeightDelta, 0.001)
        // Weight held on 2,600 kcal: real burn 2,600, trusted 85% against the formula
        val expected = Math.round(2600 * 0.85 + insight.formulaTdee * 0.15).toInt().coerceIn(1400, 4800)
        assertEquals(expected, insight.estimatedRealTdee)
        assertEquals((expected - 500).coerceAtLeast(1400), insight.suggestedCalories)
    }

    @Test
    fun `projects 5 week weight accurately from daily calorie deficit`() {
        val proj = RedditAllStarAnalytics.projectWeightIn5Weeks(
            currentWeight = 80.0,
            todayCalories = 2000,
            estimatedTdee = 2500,
            weightUnit = "kg",
        )
        assertNotNull(proj)
        // -500 * 35 / 7700 = -2.27 kg -> -2.3 kg -> 77.7 kg
        assertEquals(77.7, proj!!.projectedWeight, 0.15)
    }

    @Test
    fun `evaluates strength level tiers and annual vs all-time PRs`() {
        val now = System.currentTimeMillis()
        val oldYear = now - (400L * 86_400_000L)
        val history = listOf(
            CompletedWorkout(
                id = "w1",
                name = "Chest",
                startedAtEpochMs = oldYear,
                finishedAtEpochMs = oldYear + 3600_000L,
                durationSeconds = 3600,
                totalVolume = 1000.0,
                completedSets = 1,
                prCount = 1,
                exercises = listOf(
                    ActiveExerciseLog(
                        exerciseId = "Barbell_Bench_Press",
                        exerciseName = "Barbell Bench Press",
                        sets = listOf(LoggedSet("s1", 1, weight = 100.0, reps = 5, completed = true)), // e1RM ~ 116.7kg -> 1.46x BW = Advanced
                    )
                ),
            ),
            CompletedWorkout(
                id = "w2",
                name = "Chest This Year",
                startedAtEpochMs = now,
                finishedAtEpochMs = now + 3600_000L,
                durationSeconds = 3600,
                totalVolume = 900.0,
                completedSets = 1,
                prCount = 0,
                exercises = listOf(
                    ActiveExerciseLog(
                        exerciseId = "Barbell_Bench_Press",
                        exerciseName = "Barbell Bench Press",
                        sets = listOf(LoggedSet("s2", 1, weight = 90.0, reps = 5, completed = true)),
                    )
                ),
            ),
        )
        val levels = RedditAllStarAnalytics.evaluateStrengthLevels(history, 80.0, "kg", "male")
        assertEquals(1, levels.size)
        assertEquals("Bench Press", levels[0].liftLabel)
        assertEquals("Advanced", levels[0].tier)
        assertTrue(levels[0].allTimeBestE1Rm > levels[0].annualBestE1Rm)
        assertTrue(levels[0].annualBestE1Rm > 0.0)
    }

    @Test
    fun `evaluates Cronometer-style math expressions safely`() {
        assertEquals(225.0, RedditAllStarAnalytics.evaluateMathExpression("150 + 75")!!, 0.01)
        assertEquals(170.0, RedditAllStarAnalytics.evaluateMathExpression("2*85")!!, 0.01)
        assertEquals(235.0, RedditAllStarAnalytics.evaluateMathExpression("100 + 45*3")!!, 0.01)
        assertEquals(125.0, RedditAllStarAnalytics.evaluateMathExpression("250/2")!!, 0.01)
    }
}
