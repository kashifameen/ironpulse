package com.ironpulse.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.RoutineExercise
import com.ironpulse.shared.WorkoutPlan
import com.ironpulse.shared.WorkoutRoutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlanAndNutritionUpgradesTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun plan() = WorkoutPlan(
        id = "p1", name = "Mine", goal = "muscle_building", splitType = "custom", daysPerWeek = 2,
        trainingDays = listOf("MON", "THU"),
        routines = listOf(
            WorkoutRoutine(
                id = "r1", name = "Push", dayOfWeek = "MON",
                exercises = listOf(
                    RoutineExercise("bench", "Bench Press"),
                    RoutineExercise("ohp", "Overhead Press"),
                    RoutineExercise("dips", "Dips"),
                ),
            ),
            WorkoutRoutine(id = "r2", name = "Pull", dayOfWeek = "THU"),
        ),
    )

    @Test
    fun routineEditsPersistAndMarkPlanCustomised() {
        LocalStore(app).saveActivePlan(plan())
        val vm = IronPulseViewModel(app)
        assertFalse(vm.activePlan.value!!.customized)

        vm.updateRoutineExercise("r1", 0, sets = 5, reps = "5", restSeconds = 180, notes = "pause reps")
        vm.updateRoutineExercise("r1", 1, sets = 99, reps = "", restSeconds = 1, notes = "")
        vm.moveRoutineExercise("r1", 2, 0)
        vm.updateRoutineDetails("r2", "Back day", "FRI")
        vm.flushWrites()

        val saved = LocalStore(app).loadActivePlan()!!
        assertTrue(saved.customized)
        val push = saved.routines.first { it.id == "r1" }
        assertEquals(listOf("dips", "bench", "ohp"), push.exercises.map { it.exerciseId })
        val bench = push.exercises[1]
        assertEquals(5, bench.targetSets)
        assertEquals("5", bench.targetReps)
        assertEquals(180, bench.restSeconds)
        assertEquals("pause reps", bench.notes)
        val ohp = push.exercises[2]
        assertEquals(10, ohp.targetSets) // clamped
        assertEquals("8-12", ohp.targetReps) // blank keeps the old value
        assertEquals(15, ohp.restSeconds) // clamped
        val back = saved.routines.first { it.id == "r2" }
        assertEquals("Back day", back.name)
        assertEquals(listOf("MON", "FRI"), saved.trainingDays)
    }

    @Test
    fun carbCyclingKeepsTheWeeklyTotal() {
        for (t in 1..6) {
            val train = NutritionEngine.carbCycleFactor(true, t)
            val rest = NutritionEngine.carbCycleFactor(false, t)
            assertEquals("weekly total for $t days", 7.0, t * train + (7 - t) * rest, 1e-9)
            assertTrue(train <= 1.15 + 1e-9)
            assertTrue(rest >= 0.85 - 1e-9)
        }
        assertEquals(1.0, NutritionEngine.carbCycleFactor(true, 0), 0.0)
        assertEquals(1.0, NutritionEngine.carbCycleFactor(false, 7), 0.0)
    }

    @Test
    fun carbCyclingMovesCarbsNotProteinOrFat() {
        val s = AppSettings(trainingDayCarbCycling = true, startingBodyWeight = 80.0)
        val flat = NutritionEngine.calculateTargets(s.copy(trainingDayCarbCycling = false), trainingDaysPerWeek = 4)
        val training = NutritionEngine.calculateTargets(s, isTrainingDay = true, trainingDaysPerWeek = 4)
        val rest = NutritionEngine.calculateTargets(s, isTrainingDay = false, trainingDaysPerWeek = 4)
        assertEquals("training", training.dayType)
        assertEquals("rest", rest.dayType)
        assertTrue(training.targetCalories > flat.targetCalories)
        assertTrue(rest.targetCalories < flat.targetCalories)
        assertEquals(flat.targetProteinGrams, training.targetProteinGrams)
        assertEquals(flat.targetFatGrams, training.targetFatGrams)
        assertEquals(flat.targetFatGrams, rest.targetFatGrams)
        assertTrue(training.targetCarbsGrams > rest.targetCarbsGrams)
        val weekly = 4 * training.targetCalories + 3 * rest.targetCalories
        assertTrue(abs(weekly - 7 * flat.targetCalories) <= 7 * flat.targetCalories * 0.01)
    }

    @Test
    fun adaptiveTargetIsUsedOnlyWhenAutoUpdateIsOnAndNoCustomTarget() {
        val base = AppSettings(startingBodyWeight = 80.0)
        val formula = NutritionEngine.calculateTargets(base).targetCalories
        val off = NutritionEngine.calculateTargets(base, adaptiveCalories = 2100)
        assertEquals(formula, off.targetCalories)
        assertFalse(off.adaptiveApplied)

        val on = NutritionEngine.calculateTargets(base.copy(adaptiveAutoUpdate = true), adaptiveCalories = 2100)
        assertEquals(2100, on.targetCalories)
        assertTrue(on.adaptiveApplied)

        val custom = NutritionEngine.calculateTargets(
            base.copy(adaptiveAutoUpdate = true, customCalorieTarget = 2500),
            adaptiveCalories = 2100,
        )
        assertEquals(2500, custom.targetCalories)
        assertFalse(custom.adaptiveApplied)
    }

    @Test
    fun applyingAdaptiveTargetKeepsItAdaptive() {
        val vm = IronPulseViewModel(app)
        vm.updateSettings { it.copy(customCalorieTarget = 2000) }
        vm.applyAdaptiveCalorieTarget(2300)
        assertTrue(vm.settings.value.adaptiveAutoUpdate)
        assertEquals(null, vm.settings.value.customCalorieTarget)
    }

    private fun food(id: String, date: String, kcal: Int, protein: Double) = NutritionLogEntry(
        id = id, dateKey = date, mealSlot = "lunch", name = "Food", calories = kcal, proteinGrams = protein,
        carbsGrams = 0.0, fatGrams = 0.0, loggedAtEpochMs = 1L,
    )

    @Test
    fun weeklyStatsCountOnlyLoggedDaysInTheWindow() {
        val logs = listOf(
            food("a", "2026-12-16", 2000, 150.0),
            food("b", "2026-12-16", 200, 10.0),
            food("c", "2026-12-14", 1500, 100.0),
            food("d", "2026-12-10", 2500, 180.0),
            food("old", "2026-12-09", 9000, 0.0), // 8 days back: outside the window
        )
        val stats = NutritionEngine.weeklyStats(logs, "2026-12-16", targetCalories = 2200, targetProtein = 160)
        assertEquals(3, stats.daysLogged)
        assertEquals(2067, stats.avgCalories) // 6200 / 3 rounded
        assertEquals(147, stats.avgProteinGrams) // (160 + 100 + 180) / 3
        assertEquals(1, stats.daysOnCalorieTarget) // only 2200
        assertEquals(2, stats.daysProteinHit) // 160 and 180 are ≥ 144
    }

    @Test
    fun pastDayTotalsComeFromThatDay() {
        LocalStore(app).saveNutritionLogs(
            listOf(food("a", "2026-12-15", 700, 40.0), food("b", "2026-12-16", 300, 20.0)),
        )
        val vm = IronPulseViewModel(app)
        assertEquals(700, vm.macroSummaryFor("2026-12-15").calories)
        assertEquals(1, vm.nutritionEntriesFor("2026-12-15").size)
        assertEquals(0, vm.macroSummaryFor("2026-12-01").calories)
    }
}
