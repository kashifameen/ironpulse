package com.ironpulse.app

import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.data.RecoveryState
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.SetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressiveOverloadEngineTest {

    private val bench = Exercise(
        id = "Barbell_Bench_Press_-_Medium_Grip",
        name = "Barbell Bench Press",
        mechanic = "compound",
        equipment = "barbell",
        primaryMuscles = listOf("chest"),
    )

    private fun sessionWith(
        id: String,
        hoursAgo: Long,
        sets: List<LoggedSet>,
    ): CompletedWorkout {
        val now = System.currentTimeMillis()
        val ts = now - hoursAgo * 3600_000L
        return CompletedWorkout(
            id = id,
            name = "Chest Day",
            startedAtEpochMs = ts,
            finishedAtEpochMs = ts,
            durationSeconds = 2400,
            totalVolume = sets.sumOf { it.weight * it.reps },
            completedSets = sets.size,
            prCount = 0,
            exercises = listOf(
                ActiveExerciseLog(
                    exerciseId = bench.id,
                    exerciseName = bench.name,
                    primaryMuscles = listOf("chest"),
                    sets = sets,
                )
            ),
        )
    }

    @Test
    fun bumpsWeightWhenAllSetsHitTopOfRepRange() {
        val history = listOf(
            sessionWith(
                "s1", 72,
                listOf(
                    LoggedSet("1", 1, SetType.NORMAL, 80.0, 10, rpe = 8.0, completed = true),
                    LoggedSet("2", 2, SetType.NORMAL, 80.0, 10, rpe = 8.5, completed = true),
                    LoggedSet("3", 3, SetType.NORMAL, 80.0, 10, rpe = 8.5, completed = true),
                ),
            )
        )
        val rec = ProgressiveOverloadEngine.recommend(bench.id, bench, "8-10", history, "kg")
        assertTrue(rec.hasHistory)
        assertEquals(82.5, rec.recommendedWeight, 0.01)
        assertEquals(8, rec.recommendedReps)
        assertTrue(rec.badge.contains("+2.5"))
    }

    @Test
    fun pushesOneMoreRepWhenMidRange() {
        val history = listOf(
            sessionWith(
                "s1", 72,
                listOf(
                    LoggedSet("1", 1, SetType.NORMAL, 80.0, 8, rpe = 8.0, completed = true),
                    LoggedSet("2", 2, SetType.NORMAL, 80.0, 8, rpe = 8.5, completed = true),
                ),
            )
        )
        val rec = ProgressiveOverloadEngine.recommend(bench.id, bench, "8-10", history, "kg")
        assertEquals(80.0, rec.recommendedWeight, 0.01)
        assertEquals(9, rec.recommendedReps)
        assertTrue(rec.badge.contains("+1 Rep"))
    }

    @Test
    fun consolidatesWhenRpeTooHigh() {
        val history = listOf(
            sessionWith(
                "s1", 72,
                listOf(
                    LoggedSet("1", 1, SetType.NORMAL, 80.0, 10, rpe = 10.0, completed = true),
                    LoggedSet("2", 2, SetType.NORMAL, 80.0, 10, rpe = 9.5, completed = true),
                ),
            )
        )
        val rec = ProgressiveOverloadEngine.recommend(bench.id, bench, "8-10", history, "kg")
        assertEquals(80.0, rec.recommendedWeight, 0.01)
        assertEquals("Consolidate", rec.badge)
        assertFalse(rec.isDeload)
    }

    @Test
    fun detectsStallAndSuggestsDeloadAfterThreeFlatSessions() {
        val history = listOf(
            sessionWith("s3", 48, listOf(LoggedSet("1", 1, SetType.NORMAL, 100.0, 5, completed = true))),
            sessionWith("s2", 120, listOf(LoggedSet("1", 1, SetType.NORMAL, 100.0, 5, completed = true))),
            sessionWith("s1", 192, listOf(LoggedSet("1", 1, SetType.NORMAL, 100.0, 5, completed = true))),
        )
        val rec = ProgressiveOverloadEngine.recommend(bench.id, bench, "5-8", history, "kg")
        assertTrue(rec.isDeload)
        assertEquals(90.0, rec.recommendedWeight, 0.01)
    }

    @Test
    fun generatesThreeRampedWarmupSets() {
        val warmups = ProgressiveOverloadEngine.generateWarmupSets(workingWeight = 100.0, barWeight = 20.0)
        assertEquals(3, warmups.size)
        assertTrue(warmups.all { it.setType == SetType.WARMUP })
        assertEquals(50.0, warmups[0].weight, 0.01)
        assertEquals(70.0, warmups[1].weight, 0.01)
        assertEquals(85.0, warmups[2].weight, 0.01)
    }

    @Test
    fun computesMuscleRecoveryStateFromHoursElapsed() {
        val now = System.currentTimeMillis()
        val recent = sessionWith("s1", 10, listOf(LoggedSet("1", 1, SetType.NORMAL, 80.0, 8, completed = true)))
        val map = ProgressiveOverloadEngine.muscleRecoveryMap(listOf(recent), mapOf(bench.id to bench), now)
        assertEquals(RecoveryState.FATIGUED, map["chest"])
    }
}
