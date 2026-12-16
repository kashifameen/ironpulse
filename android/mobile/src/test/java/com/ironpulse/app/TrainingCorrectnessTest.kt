package com.ironpulse.app

import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.data.RedditAllStarAnalytics
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.SetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainingCorrectnessTest {

    private val bench = Exercise(id = "bench", name = "Bench", mechanic = "compound", equipment = "barbell")
    private val dbCurl = Exercise(id = "curl", name = "DB Curl", mechanic = "isolation", equipment = "dumbbell")
    private val pullup = Exercise(id = "pullup", name = "Pull-up", mechanic = "compound", equipment = "body only")

    private fun set(w: Double, r: Int, type: SetType = SetType.NORMAL, id: String = "$w-$r-$type") =
        LoggedSet(id, 1, type, w, r, completed = true)

    /** Sessions newest-first, like history. */
    private fun history(exId: String, vararg sessions: List<LoggedSet>): List<CompletedWorkout> =
        sessions.mapIndexed { i, sets ->
            CompletedWorkout(
                id = "w$i", name = "W", startedAtEpochMs = 1_000_000L - i * 1000L, finishedAtEpochMs = 1_000_000L - i * 1000L,
                durationSeconds = 60, totalVolume = 0.0, completedSets = sets.size, prCount = 0,
                exercises = listOf(ActiveExerciseLog(exerciseId = exId, exerciseName = exId, sets = sets)),
            )
        }

    // ---- progression input ----

    @Test
    fun dropSetsDoNotBlockAWeightIncrease() {
        val h = history("bench", listOf(set(80.0, 10), set(80.0, 10), set(50.0, 6, SetType.DROPSET)))
        val rec = ProgressiveOverloadEngine.recommend("bench", bench, "8-10", h, "kg")
        assertEquals(82.5, rec.recommendedWeight, 0.001)
    }

    @Test
    fun firstSessionHasNoMadeUpLoad() {
        val rec = ProgressiveOverloadEngine.recommend("curl", dbCurl, "8-12", emptyList(), "kg")
        assertFalse(rec.hasHistory)
        assertEquals(0.0, rec.recommendedWeight, 0.0)
    }

    // ---- deload spiral ----

    @Test
    fun deloadSessionIsFollowedByReturnToPreDeloadWeight() {
        // oldest → newest: 100, 100, 100 (stall → deload to 90), 90 (the deload)
        val h = history("bench", listOf(set(90.0, 5)), listOf(set(100.0, 5)), listOf(set(100.0, 5)), listOf(set(100.0, 5)))
        val rec = ProgressiveOverloadEngine.recommend("bench", bench, "5-8", h, "kg")
        assertFalse("must not deload again right after a deload", rec.isDeload)
        assertEquals(100.0, rec.recommendedWeight, 0.001)
    }

    @Test
    fun noSecondDeloadWhileDeloadIsInTheLastThreeSessions() {
        // oldest → newest: 100,100,100, 90 (deload), 100, 100 — window [90,100,100] contains the deload
        val h = history(
            "bench",
            listOf(set(100.0, 5)), listOf(set(100.0, 5)), listOf(set(90.0, 5)),
            listOf(set(100.0, 5)), listOf(set(100.0, 5)), listOf(set(100.0, 5)),
        )
        val rec = ProgressiveOverloadEngine.recommend("bench", bench, "5-8", h, "kg")
        assertFalse(rec.isDeload)
    }

    @Test
    fun deloadRoundsToLoadableLbPlates() {
        val h = history("bench", listOf(set(135.0, 5)), listOf(set(135.0, 5)), listOf(set(135.0, 5)))
        val rec = ProgressiveOverloadEngine.recommend("bench", bench, "5-8", h, "lb")
        assertTrue(rec.isDeload)
        assertEquals(120.0, rec.recommendedWeight, 0.001) // 121.5 → nearest 5 lb
    }

    @Test
    fun incrementsFollowEquipmentAndUnit() {
        assertEquals(2.5, ProgressiveOverloadEngine.loadIncrement(bench, "kg"), 0.0)
        assertEquals(5.0, ProgressiveOverloadEngine.loadIncrement(bench, "lb"), 0.0)
        assertEquals(2.0, ProgressiveOverloadEngine.loadIncrement(dbCurl, "kg"), 0.0)
        assertEquals(5.0, ProgressiveOverloadEngine.loadIncrement(dbCurl, "lb"), 0.0)
    }

    @Test
    fun bodyweightExerciseProgressesReps() {
        val h = history("pullup", listOf(set(0.0, 12), set(0.0, 12)))
        val rec = ProgressiveOverloadEngine.recommend("pullup", pullup, "8-12", h, "kg")
        assertEquals(0.0, rec.recommendedWeight, 0.0)
        assertTrue(rec.recommendedReps > 12)
    }

    // ---- PRs ----

    @Test
    fun firstEverSessionHasNoPrs() {
        val marked = ProgressiveOverloadEngine.markPrs(listOf(set(60.0, 8, id = "a"), set(62.5, 8, id = "b")), historicalBestE1Rm = null)
        assertTrue(marked.none { it.isPr })
    }

    @Test
    fun onlyTheBestSetBeatingHistoryIsAPr() {
        val hist = ProgressiveOverloadEngine.estimate1Rm(100.0, 5)
        val marked = ProgressiveOverloadEngine.markPrs(
            listOf(set(102.5, 5, id = "a"), set(105.0, 5, id = "b"), set(102.5, 5, id = "c")),
            hist,
        )
        assertEquals(listOf("b"), marked.filter { it.isPr }.map { it.id })
    }

    @Test
    fun warmupsAndUnfinishedSetsNeverPr() {
        val marked = ProgressiveOverloadEngine.markPrs(
            listOf(set(200.0, 5, SetType.WARMUP, id = "w"), LoggedSet("u", 2, SetType.NORMAL, 300.0, 5, completed = false)),
            historicalBestE1Rm = 50.0,
        )
        assertTrue(marked.none { it.isPr })
    }

    @Test
    fun editingASetDownRemovesItsPr() {
        val hist = ProgressiveOverloadEngine.estimate1Rm(100.0, 5)
        val pr = ProgressiveOverloadEngine.markPrs(listOf(set(110.0, 5, id = "a")), hist)
        assertTrue(pr.single().isPr)
        val fixed = ProgressiveOverloadEngine.markPrs(listOf(pr.single().copy(weight = 90.0)), hist)
        assertFalse(fixed.single().isPr)
    }

    @Test
    fun historicalBestIgnoresWarmups() {
        val h = history("bench", listOf(set(140.0, 5, SetType.WARMUP), set(100.0, 5)))
        assertEquals(ProgressiveOverloadEngine.estimate1Rm(100.0, 5), ProgressiveOverloadEngine.bestE1RmByExercise(h)["bench"]!!, 0.001)
    }

    // ---- input & formatting ----

    @Test
    fun weightInputParsesDecimalsMathAndCommas() {
        assertEquals(0.5, RedditAllStarAnalytics.evaluateMathExpression("0.5")!!, 0.0)
        assertEquals(125.0, RedditAllStarAnalytics.evaluateMathExpression("100+25")!!, 0.0)
        assertEquals(102.5, RedditAllStarAnalytics.evaluateMathExpression("102,5")!!, 0.0)
    }

    @Test
    fun formatWeightIsLocaleIndependent() {
        val prev = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.GERMANY)
            assertEquals("102.5", ProgressiveOverloadEngine.formatWeight(102.5))
            assertEquals("100", ProgressiveOverloadEngine.formatWeight(100.0))
            assertEquals("22.25", ProgressiveOverloadEngine.formatWeight(22.25))
        } finally {
            java.util.Locale.setDefault(prev)
        }
    }

    @Test
    fun warmupsRoundToFiveInPounds() {
        val w = ProgressiveOverloadEngine.generateWarmupSets(workingWeight = 225.0, barWeight = 45.0, step = 5.0)
        assertTrue(w.all { it.weight % 5.0 == 0.0 })
    }
}
