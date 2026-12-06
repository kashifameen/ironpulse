package com.ironpulse.app

import com.ironpulse.app.data.RedditAllStarAnalytics
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.NutritionLogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
