package com.ironpulse.app

import android.app.Application
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.data.TrainingInsights
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.SetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** The training bugs found in the phone app review, one test each. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrainingReviewFixesTest {

    private val bench = Exercise(id = "bench", name = "Bench", mechanic = "compound", equipment = "barbell")
    private val pushup = Exercise(id = "pushup", name = "Push-up", mechanic = "compound", equipment = "body only")
    private val incline = Exercise(id = "incline", name = "Incline Press", mechanic = "compound", equipment = "barbell")

    private fun set(w: Double, r: Int) = LoggedSet("$w-$r-${Math.random()}", 1, SetType.NORMAL, w, r, completed = true)

    /** Sessions newest-first, like history. */
    private fun history(exId: String, vararg sessions: List<LoggedSet>): List<CompletedWorkout> =
        sessions.mapIndexed { i, sets ->
            CompletedWorkout(
                id = "w$i", name = "W", startedAtEpochMs = 1_000_000L - i * 1000L, finishedAtEpochMs = 1_000_000L - i * 1000L,
                durationSeconds = 60, totalVolume = 0.0, completedSets = sets.size, prCount = 0,
                exercises = listOf(ActiveExerciseLog(exerciseId = exId, exerciseName = exId, sets = sets)),
            )
        }

    @Test
    fun addingRepsAtTheSameWeightIsProgressNotAPlateau() {
        // oldest → newest: 100×[12,10,8], 100×[12,11,10], 100×[12,12,12]. The first set never moved,
        // so the best e1RM is flat, but this is textbook double progression.
        val h = history(
            "bench",
            listOf(set(100.0, 12), set(100.0, 12), set(100.0, 12)),
            listOf(set(100.0, 12), set(100.0, 11), set(100.0, 10)),
            listOf(set(100.0, 12), set(100.0, 10), set(100.0, 8)),
        )
        val rec = ProgressiveOverloadEngine.recommend("bench", bench, "8-12", h, "kg")
        assertFalse(rec.isDeload)
        assertEquals(102.5, rec.recommendedWeight, 0.001)
    }

    @Test
    fun midRangeRepGainsAreNotADeloadEither() {
        val h = history(
            "bench",
            listOf(set(100.0, 12), set(100.0, 11), set(100.0, 10)),
            listOf(set(100.0, 12), set(100.0, 10), set(100.0, 9)),
            listOf(set(100.0, 12), set(100.0, 10), set(100.0, 8)),
        )
        val rec = ProgressiveOverloadEngine.recommend("bench", bench, "8-12", h, "kg")
        assertFalse(rec.isDeload)
        assertEquals(100.0, rec.recommendedWeight, 0.001)
    }

    @Test
    fun aRealPlateauStillGetsADeload() {
        val h = history(
            "bench",
            listOf(set(100.0, 8), set(100.0, 7), set(100.0, 6)),
            listOf(set(100.0, 8), set(100.0, 7), set(100.0, 7)),
            listOf(set(100.0, 8), set(100.0, 8), set(100.0, 7)),
        )
        val rec = ProgressiveOverloadEngine.recommend("bench", bench, "8-12", h, "kg")
        assertTrue(rec.isDeload)
    }

    @Test
    fun bodyweightProgressionKeepsClimbingPastTheTopOfTheRange() {
        val h = history("pushup", listOf(set(0.0, 14), set(0.0, 14), set(0.0, 14)))
        val rec = ProgressiveOverloadEngine.recommend("pushup", pushup, "8-12", h, "kg")
        assertEquals(15, rec.recommendedReps)
        val again = ProgressiveOverloadEngine.recommend("pushup", pushup, "8-12", history("pushup", listOf(set(0.0, 15), set(0.0, 15))), "kg")
        assertEquals(16, again.recommendedReps)
    }

    @Test
    fun warmupsAreNeverHeavierThanTheWorkingWeight() {
        val dumbbell = ProgressiveOverloadEngine.generateWarmupSets(12.0, barWeight = 0.0, step = 2.0)
        assertTrue(dumbbell.isNotEmpty())
        assertTrue(dumbbell.all { it.weight in 0.1..12.0 })
        val lightBarbell = ProgressiveOverloadEngine.generateWarmupSets(25.0, barWeight = 20.0, step = 2.5)
        assertTrue(lightBarbell.all { it.weight in 20.0..25.0 })
        assertTrue(ProgressiveOverloadEngine.generateWarmupSets(0.0, barWeight = 20.0).isEmpty())
    }

    @Test
    fun theBarFollowsAUnitChange() {
        assertEquals(45.0, LocalStore.convertBarWeight(20.0, "lb"), 0.0)
        assertEquals(20.0, LocalStore.convertBarWeight(45.0, "kg"), 0.0)
        assertEquals(15.0, LocalStore.convertBarWeight(35.0, "kg"), 0.0)
        assertEquals(10.0, LocalStore.convertBarWeight(LocalStore.convertBarWeight(10.0, "lb"), "kg"), 0.0)
    }

    @Test
    fun linkingIntoASupersetJoinsTheWholeChain() {
        val ab = TrainingInsights.toggleGroupWithNext(listOf(null, null, null), 0)
        assertEquals(listOf("A", "A", null), ab)
        val abc = TrainingInsights.toggleGroupWithNext(ab, 1)
        assertEquals(listOf("A", "A", "A"), abc)
        // Unlinking the middle splits the chain; a lone exercise keeps no letter.
        val split = TrainingInsights.toggleGroupWithNext(abc, 1)
        assertEquals("A", split[0])
        assertEquals("A", split[1])
        assertNull(split[2])
    }

    @Test
    fun swappingMidExerciseKeepsTheSetsAlreadyDone() {
        val app: Application = RuntimeEnvironment.getApplication()
        listOf("active_workout.json", "workout_history.json").forEach { File(app.filesDir, it).delete() }
        val vm = IronPulseViewModel(app)
        vm.startEmptyWorkout("Test")
        vm.addExerciseToActiveWorkout(bench)
        val before = vm.workout.value.exercises.single()
        val total = before.sets.size
        assertTrue(total >= 2)
        vm.updateSet(0, 0, 80.0, 8, SetType.NORMAL)
        vm.toggleSetCompleted(0, 0)

        vm.swapExerciseInWorkout(0, incline)

        val after = vm.workout.value.exercises
        assertEquals(2, after.size)
        assertEquals("bench", after[0].exerciseId)
        assertEquals(1, after[0].sets.size)
        assertTrue(after[0].sets.single().completed)
        assertEquals(80.0, after[0].sets.single().weight, 0.0)
        assertEquals("incline", after[1].exerciseId)
        assertEquals(total - 1, after[1].sets.size)
        assertTrue(after[1].sets.none { it.completed })
    }
}
