package com.ironpulse.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.data.LocalStore
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.NutritionLogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalStoreSafetyTest {

    private lateinit var app: Application
    private lateinit var store: LocalStore

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        store = LocalStore(app)
    }

    private fun workout(id: String) = CompletedWorkout(
        id = id, name = "Push", startedAtEpochMs = 1L, finishedAtEpochMs = 2L,
        durationSeconds = 60, totalVolume = 100.0, completedSets = 3, prCount = 0,
    )

    private fun food(id: String) = NutritionLogEntry(
        id = id, dateKey = "2026-12-16", mealSlot = "lunch", name = "Rice", calories = 200,
    )

    @Test
    fun corruptHistoryIsQuarantinedAndRecoveredFromBackup() {
        store.saveHistory(listOf(workout("a")))
        store.saveHistory(listOf(workout("b"), workout("a"))) // .bak now holds [a]
        File(app.filesDir, "workout_history.json").writeText("{ this is not json")

        val loaded = store.loadHistory()

        assertEquals(listOf("a"), loaded.map { it.id })
        assertTrue(store.corruptFiles().any { it.startsWith("workout_history.json.corrupt-") })
        val corrupt = app.filesDir.listFiles()!!.first { it.name.startsWith("workout_history.json.corrupt-") }
        assertEquals("{ this is not json", corrupt.readText())
    }

    @Test
    fun saveAfterCorruptionDoesNotDestroyGoodBackup() {
        store.saveHistory(listOf(workout("a")))
        store.saveHistory(listOf(workout("a"), workout("b"))) // .bak = [a]
        File(app.filesDir, "workout_history.json").writeText("garbage")
        store.loadHistory() // quarantines
        store.saveHistory(listOf(workout("c")))

        val bak = File(app.filesDir, "workout_history.json.bak").readText()
        assertTrue("good backup must survive the post-corruption save", bak.contains("\"a\""))
        assertFalse(bak.contains("garbage"))
    }

    @Test
    fun missingFileIsEmptyWithoutQuarantine() {
        assertTrue(store.loadHistory().isEmpty())
        assertTrue(store.corruptFiles().isEmpty())
    }

    @Test
    fun updateNutritionLogsHasNoCapAndUsesDiskState() {
        store.saveNutritionLogs((1..600).map { food("f$it") })
        val next = store.updateNutritionLogs { listOf(food("new")) + it }
        assertEquals(601, next.size)
        assertEquals(601, store.loadNutritionLogs().size)
    }

    @Test
    fun activeWorkoutRoundTripsAndClears() {
        val state = ActiveWorkoutState(isActive = true, workoutName = "Legs", startedAtEpochMs = 1234L)
        store.saveActiveWorkout(state)
        assertEquals("Legs", store.loadActiveWorkout()?.workoutName)
        store.clearActiveWorkout()
        assertNull(store.loadActiveWorkout())
    }

    @Test
    fun backupRoundTripRestoresDataAndStripsSecrets() {
        store.saveSettings(AppSettings(authToken = "SECRET_TOKEN", usdaApiKey = "KEY123", weightUnit = "lb"))
        store.saveHistory(listOf(workout("w1")))
        store.saveNutritionLogs(listOf(food("n1")))

        val backup = store.exportAllData()
        assertFalse(backup.contains("SECRET_TOKEN"))
        assertFalse(backup.contains("KEY123"))

        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        store.saveSettings(AppSettings(authToken = "DEVICE_TOKEN"))
        val restored = store.importAllData(backup)

        assertTrue(restored >= 3)
        assertEquals(listOf("w1"), store.loadHistory().map { it.id })
        assertEquals(listOf("n1"), store.loadNutritionLogs().map { it.id })
        assertEquals("lb", store.loadSettings().weightUnit)
        assertEquals("DEVICE_TOKEN", store.loadSettings().authToken)
    }

    @Test(expected = IllegalArgumentException::class)
    fun importRejectsForeignFiles() {
        store.importAllData("""{"hello":"world"}""")
    }

    @Test
    fun switchingUnitsConvertsHistoryAndRoundTrips() {
        store.saveSettings(AppSettings(weightUnit = "kg", goalBodyWeight = 80.0))
        val set = com.ironpulse.shared.LoggedSet(id = "s1", setNumber = 1, weight = 100.0, reps = 5, completed = true, previousWeight = 97.5)
        store.saveHistory(
            listOf(
                workout("w1").copy(
                    totalVolume = 500.0,
                    exercises = listOf(com.ironpulse.shared.ActiveExerciseLog(exerciseId = "bench", exerciseName = "Bench", sets = listOf(set))),
                ),
            ),
        )

        val lb = store.convertWeightUnit("lb")
        assertEquals("lb", lb.weightUnit)
        assertEquals(176.37, lb.goalBodyWeight!!, 0.001)
        val lbSet = store.loadHistory().single().exercises.single().sets.single()
        assertEquals(220.46, lbSet.weight, 0.001)
        assertEquals(1102.31, store.loadHistory().single().totalVolume, 0.001)

        // Same unit again is a no-op, not a second conversion.
        store.convertWeightUnit("lb")
        assertEquals(220.46, store.loadHistory().single().exercises.single().sets.single().weight, 0.001)

        store.convertWeightUnit("kg")
        val back = store.loadHistory().single().exercises.single().sets.single()
        assertEquals(100.0, back.weight, 0.001)
        assertEquals(97.5, back.previousWeight!!, 0.001)
        assertEquals("kg", store.loadSettings().weightUnit)
    }
}
