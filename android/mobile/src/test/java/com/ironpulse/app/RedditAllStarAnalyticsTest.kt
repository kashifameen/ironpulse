package com.ironpulse.app

import com.ironpulse.app.data.AdaptiveExpenditureInsight
import com.ironpulse.app.data.NutritionEngine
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
import kotlin.math.roundToInt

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

    // ---- Adaptive target ignores scale noise (the website's rule, web-tests/logic.test.js) ----

    private val utc = ZoneOffset.UTC
    private val cutSettings = AppSettings(
        userAge = 28,
        userHeightCm = 178,
        startingBodyWeight = 80.0,
        weightUnit = "kg",
        fitnessGoal = "fat_loss",
        weeklyWorkoutGoal = 4,
    )

    /** A weigh-in on [date] (YYYY-MM-DD) at [hour] o'clock UTC. */
    private fun weighIn(date: String, kg: Double, hour: Int = 8) = BodyMeasurement(
        id = "$date-$hour-$kg",
        dateEpochMs = LocalDate.parse(date).atTime(hour, 0).toInstant(utc).toEpochMilli(),
        bodyWeight = kg,
    )

    /** Fourteen full days at 2,600 kcal, 1 to 14 December 2026. */
    private val decemberFood = (1..14).map { d ->
        NutritionLogEntry(id = "f$d", dateKey = "2026-12-%02d".format(d), name = "Daily Food", calories = 2600)
    }

    /** Asks on 15 December (or [todayKey]); weigh-ins are given newest first, as the app keeps them. */
    private fun ask(vararg weighIns: BodyMeasurement, todayKey: String = "2026-12-15"): AdaptiveExpenditureInsight =
        RedditAllStarAnalytics.computeAdaptiveExpenditure(
            settings = cutSettings,
            measurements = weighIns.toList(),
            nutritionLogs = decemberFood,
            todayKey = todayKey,
            zone = utc,
        )

    private fun formulaTargets(latest: BodyMeasurement) =
        NutritionEngine.calculateTargets(settings = cutSettings, latestMeasurement = latest)

    @Test
    fun `a kilo up overnight is not enough data and keeps the formula target`() {
        val today = weighIn("2026-12-14", 81.0)
        val overnight = ask(today, weighIn("2026-12-13", 80.0))
        val formula = formulaTargets(today)

        assertFalse(overnight.hasEnoughData)
        assertEquals(formula.tdee, overnight.estimatedRealTdee)
        assertEquals(formula.targetCalories, overnight.suggestedCalories)
        assertEquals(0.0, overnight.weeklyWeightDelta, 0.0)
        // The old rule read this as a 7,700 kcal surplus in a day and cut the target to the 1,400 floor.
        assertTrue(overnight.suggestedCalories > 1400)
        assertTrue(overnight.detail, overnight.detail.contains("one to four weeks apart"))
        assertTrue(overnight.detail, overnight.detail.contains("So far: 2 weigh-ins, 14 days."))
    }

    @Test
    fun `two weigh-ins on one day count once and the later one wins`() {
        val trend = RedditAllStarAnalytics.computeWeightTrend(
            listOf(
                weighIn("2026-12-05", 81.0, hour = 9),
                weighIn("2026-12-05", 88.0, hour = 7), // typo, corrected two hours later
                weighIn("2026-12-01", 80.0),
            ),
            utc,
        )
        assertEquals(listOf(80.0, 81.0), trend.map { it.rawWeight })
        assertEquals(80.25, trend.last().trendWeight, 0.001)

        // Saved in the same instant: the one listed first (the app keeps newest first) wins.
        val sameInstant = RedditAllStarAnalytics.computeWeightTrend(
            listOf(weighIn("2026-12-05", 81.0), weighIn("2026-12-05", 88.0)),
            utc,
        )
        assertEquals(listOf(81.0), sameInstant.map { it.rawWeight })

        // The corrected typo must not pass as a second weigh-in for the adaptive target either.
        val typo = ask(
            weighIn("2026-12-14", 81.0, hour = 9),
            weighIn("2026-12-14", 88.0, hour = 7),
            weighIn("2026-12-09", 82.0),
        )
        assertFalse(typo.hasEnoughData)
        assertTrue(typo.detail, typo.detail.contains("So far: 2 weigh-ins"))
    }

    @Test
    fun `stale or far-apart weigh-ins are not enough data`() {
        // Old weigh-ins say nothing about this month's food.
        assertFalse(ask(weighIn("2026-10-10", 80.0), weighIn("2026-10-01", 80.0)).hasEnoughData)
        // More than four weeks between the two.
        assertFalse(ask(weighIn("2026-12-14", 80.0), weighIn("2026-08-01", 90.0)).hasEnoughData)

        // The edges: latest at most 14 days old, baseline 7 to 28 days before it.
        val week = arrayOf(weighIn("2026-12-14", 80.0), weighIn("2026-12-07", 80.0))
        assertTrue(ask(*week, todayKey = "2026-12-28").hasEnoughData)
        assertFalse(ask(*week, todayKey = "2026-12-29").hasEnoughData)
        assertFalse(ask(weighIn("2026-12-14", 80.0), weighIn("2026-12-08", 80.0)).hasEnoughData)
        assertTrue(ask(weighIn("2026-12-14", 80.0), weighIn("2026-11-16", 80.0)).hasEnoughData)
        assertFalse(ask(weighIn("2026-12-14", 80.0), weighIn("2026-11-15", 80.0)).hasEnoughData)

        // Food still needs three full days besides today.
        val twoDays = RedditAllStarAnalytics.computeAdaptiveExpenditure(
            cutSettings, week.toList(), decemberFood.take(2), todayKey = "2026-12-15", zone = utc,
        )
        assertFalse(twoDays.hasEnoughData)
    }

    @Test
    fun `weigh-ins a week apart with steady weight give the average intake blended with the formula`() {
        val latest = weighIn("2026-12-14", 80.0)
        val week = ask(latest, weighIn("2026-12-07", 80.0))
        val formula = formulaTargets(latest)

        assertTrue(week.hasEnoughData)
        assertEquals(0.0, week.weeklyWeightDelta, 0.0)
        // Weight held on 2,600 kcal, so the real burn is 2,600; 85% trust in that against the formula.
        val expected = (2600 * 0.85 + formula.tdee * 0.15).roundToInt()
        assertEquals(expected, week.estimatedRealTdee)
        assertEquals(expected - 500, week.suggestedCalories)
    }

    @Test
    fun `the baseline is the earliest weigh-in one to four weeks before the latest`() {
        // Trend: 90 -> 88 (20 Nov) -> 86 (7 Dec) -> 84.5 (14 Dec). 1 October is too old to be the baseline.
        val insight = ask(
            weighIn("2026-12-14", 80.0),
            weighIn("2026-12-07", 80.0),
            weighIn("2026-11-20", 82.0),
            weighIn("2026-10-01", 90.0),
        )
        assertTrue(insight.hasEnoughData)
        // -3.5 kg over the 24 days from 20 November, not -1.5 kg over the last 7.
        assertEquals(-1.02, insight.weeklyWeightDelta, 0.001)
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
