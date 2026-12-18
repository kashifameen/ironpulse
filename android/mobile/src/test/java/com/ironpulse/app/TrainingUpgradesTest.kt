package com.ironpulse.app

import android.app.Application
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.data.ExerciseSessionPoint
import com.ironpulse.app.data.HealthConnectSyncManager
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.PlateMath
import com.ironpulse.app.data.StallFix
import com.ironpulse.app.data.TrainingInsights
import com.ironpulse.app.service.RestTimerBus
import com.ironpulse.app.service.RestTimerCommand
import com.ironpulse.app.ui.screens.cardioMinutesText
import com.ironpulse.app.ui.screens.parseCardioMinutes
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.RoutineExercise
import com.ironpulse.shared.SetType
import com.ironpulse.shared.WorkoutPlan
import com.ironpulse.shared.WorkoutRoutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrainingUpgradesTest {

    private lateinit var app: Application
    private val zone: ZoneId = ZoneId.of("UTC")

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun at(date: String): Long = LocalDate.parse(date).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()

    private var setSeq = 0
    private fun set(weight: Double, reps: Int, type: SetType = SetType.NORMAL, done: Boolean = true) =
        LoggedSet(id = "s${setSeq++}", setNumber = 1, setType = type, weight = weight, reps = reps, completed = done)

    private fun bench(vararg sets: LoggedSet) =
        ActiveExerciseLog("bench", "Bench Press", primaryMuscles = listOf("chest"), sets = sets.toList())

    private fun workout(date: String, vararg ex: ActiveExerciseLog) = CompletedWorkout(
        id = "w$date", name = "Push", startedAtEpochMs = at(date), finishedAtEpochMs = at(date) + 3_600_000,
        durationSeconds = 3600, totalVolume = 0.0, completedSets = 0, prCount = 0, exercises = ex.toList(),
    )

    private fun point(day: Int, e1rm: Double, maxWeight: Double) =
        ExerciseSessionPoint(dateEpochMs = day * 86_400_000L, bestE1Rm = e1rm, maxWeight = maxWeight, bestSetLabel = "", totalVolume = 0.0)

    // ---------------- exercise progress ----------------

    @Test
    fun repMaxRecordsAreTheHeaviestWeightForAtLeastThatManyReps() {
        val history = listOf(
            workout("2026-11-01", bench(set(60.0, 10, SetType.WARMUP), set(100.0, 5), set(90.0, 8))),
            workout("2026-11-08", bench(set(110.0, 1), set(100.0, 5), set(80.0, 12))),
            workout("2026-11-15", bench(set(120.0, 3, done = false), set(92.5, 8))),
        )
        val records = TrainingInsights.repMaxRecords("bench", history).associateBy { it.reps }
        assertEquals(110.0, records[1]!!.weight, 0.0)
        assertEquals(at("2026-11-08"), records[1]!!.dateEpochMs)
        // 100×5 was first done on 1 Nov; repeating it later doesn't move the date.
        assertEquals(100.0, records[3]!!.weight, 0.0)
        assertEquals(5, records[3]!!.actualReps)
        assertEquals(at("2026-11-01"), records[5]!!.dateEpochMs)
        assertEquals(92.5, records[8]!!.weight, 0.0)
        assertEquals(80.0, records[10]!!.weight, 0.0)
        assertEquals(12, records[10]!!.actualReps)
        // Warm-ups and unticked sets never count.
        assertTrue(TrainingInsights.repMaxRecords("squat", history).isEmpty())
    }

    @Test
    fun exerciseSessionsAreNewestFirstWithWhatWasDone() {
        val history = listOf(
            workout("2026-11-01", bench(set(100.0, 5), set(100.0, 5))),
            workout("2026-11-08", bench(set(60.0, 10, SetType.WARMUP), set(102.5, 5), set(102.5, 4, done = false))),
            workout("2026-11-09"),
        )
        val sessions = TrainingInsights.exerciseSessions("bench", history)
        assertEquals(listOf(at("2026-11-08"), at("2026-11-01")), sessions.map { it.dateEpochMs })
        assertEquals(2, sessions[0].sets.size) // warm-up and the one ticked working set
        assertEquals(512.5, sessions[0].volume, 0.001) // warm-up excluded from volume
        assertEquals(1000.0, sessions[1].volume, 0.001)
    }

    // ---------------- stall helper ----------------

    @Test
    fun aLiftIsStalledOnlyWhenFiveSessionsIncludingADeloadBroughtNoGain() {
        val improving = (1..8).map { point(it, 100.0 + it, 80.0 + it) }
        assertFalse(TrainingInsights.isStalled(improving))

        // Flat for five sessions but never deloaded: the normal deload advice comes first.
        val flatNoDeload = listOf(point(1, 100.0, 85.0)) + (2..6).map { point(it, 100.0, 85.0) }
        assertFalse(TrainingInsights.isStalled(flatNoDeload))

        val flatWithDeload = listOf(
            point(1, 100.0, 85.0), point(2, 100.0, 85.0), point(3, 99.0, 85.0),
            point(4, 90.0, 76.0), // deload: at least 8% lighter
            point(5, 99.0, 85.0), point(6, 100.0, 85.0),
        )
        assertTrue(TrainingInsights.isStalled(flatWithDeload))
        // Not enough history to judge.
        assertFalse(TrainingInsights.isStalled(flatWithDeload.takeLast(5)))
        // A new best in the window means it isn't stalled.
        assertFalse(TrainingInsights.isStalled(flatWithDeload.dropLast(1) + point(6, 103.0, 87.5)))
    }

    @Test
    fun stallAdviceOffersASetASwapAndADifferentRepRange() {
        val stalled = listOf(
            point(1, 100.0, 85.0), point(2, 100.0, 85.0), point(3, 99.0, 85.0),
            point(4, 90.0, 76.0), point(5, 99.0, 85.0), point(6, 100.0, 85.0),
        )
        val alt = Exercise(id = "db_press", name = "Dumbbell Bench Press", primaryMuscles = listOf("chest"))
        val advice = TrainingInsights.stallAdvice(stalled, "chest", weeklySetsForMuscle = 6, alternatives = listOf(alt), targetReps = "5-8")!!
        assertEquals(listOf(StallFix.ADD_SET, StallFix.SWAP, StallFix.REP_RANGE), advice.options.map { it.fix })
        assertTrue(advice.options[0].detail.contains("6 hard sets"))
        assertEquals("db_press", advice.options[1].swapToId)
        assertEquals("8-12", advice.options[2].newRepRange)

        // Enough weekly sets and nothing to swap to: only the rep-range change is left.
        val only = TrainingInsights.stallAdvice(stalled, "chest", weeklySetsForMuscle = 14, alternatives = emptyList(), targetReps = "8-12")!!
        assertEquals(listOf(StallFix.REP_RANGE), only.options.map { it.fix })
        assertEquals("5-8", only.options.single().newRepRange)

        assertNull(TrainingInsights.stallAdvice(stalled.take(3), "chest", 6, listOf(alt), "5-8"))
    }

    @Test
    fun weeklyReviewNamesStalledLiftsAndCountsCardioMinutes() {
        val days = listOf("2026-11-01", "2026-11-08", "2026-11-15", "2026-11-22", "2026-11-29", "2026-12-06")
        val tops = listOf(100.0 to 5, 100.0 to 5, 100.0 to 5, 90.0 to 5, 100.0 to 5, 100.0 to 5)
        val cardio = ActiveExerciseLog(
            "Jogging_Treadmill", "Jogging, Treadmill", primaryMuscles = listOf("quadriceps"),
            sets = listOf(LoggedSet(id = "c1", setNumber = 1, completed = true, durationSeconds = 1500, distanceMeters = 5000.0)),
        )
        val history = days.zip(tops).mapIndexed { i, (d, t) ->
            if (i == days.lastIndex) workout(d, bench(set(t.first, t.second)), cardio) else workout(d, bench(set(t.first, t.second)))
        }
        val review = TrainingInsights.weeklyReview(
            history = history, measurements = emptyList(), nutritionLogs = emptyList(), plan = null,
            targetCalories = 2500, targetProteinGrams = 150, fitnessGoal = "strength",
            end = LocalDate.parse("2026-12-06"), zone = zone,
        )
        assertEquals(listOf("Bench Press"), review.stalledLifts)
        assertEquals(25, review.cardioMinutes)
        // The jog is not five "hard sets" for the legs.
        val volumes = TrainingInsights.setsPerMuscle(history, LocalDate.parse("2026-12-06"), 7, zone).associate { it.muscle to it.sets }
        assertNull(volumes["quadriceps"])
        assertEquals(1, volumes["chest"])
        assertTrue(
            TrainingInsights.suggest("strength", null, 7, 150, 150, 3, 3, emptyList(), stalled = listOf("Bench Press"))
                .startsWith("Bench Press hasn't improved"),
        )
    }

    // ---------------- plates ----------------

    @Test
    fun platesAreLoadedWithTheFewestPlatesAndNearestTotalsWhenTheTargetCannotBeMade() {
        val all = PlateMath.usablePlates(isLb = false, owned = emptyList())
        assertEquals(PlateMath.KG_PLATES, all)
        val exact = PlateMath.load(100.0, 20.0, all)
        assertTrue(exact.exact)
        assertEquals(listOf(25.0, 15.0), exact.perSide)
        assertEquals(100.0, exact.total, 0.0)

        // A gym with only 20s and 15s: 30 a side is two 15s, which taking the biggest plate first misses.
        val limited = PlateMath.usablePlates(false, listOf(20.0, 15.0))
        assertEquals(listOf(20.0, 15.0), limited)
        val thirty = PlateMath.load(80.0, 20.0, limited)
        assertTrue(thirty.exact)
        assertEquals(listOf(15.0, 15.0), thirty.perSide)

        // No small plates: 62.5 can't be made, so offer 60 or 70 (the next loadable totals).
        val noSmall = PlateMath.usablePlates(false, listOf(25.0, 20.0, 10.0, 5.0))
        val odd = PlateMath.load(62.5, 20.0, noSmall)
        assertFalse(odd.exact)
        assertEquals(60.0, odd.nearestBelow!!, 0.0)
        assertEquals(70.0, odd.nearestAbove!!, 0.0)
        assertEquals(listOf(20.0), odd.perSide)
        assertEquals(60.0, odd.total, 0.0)

        // Below the bar is just the bar; a plate list left over from the other unit means all plates.
        assertEquals(emptyList<Double>(), PlateMath.load(15.0, 20.0, all).perSide)
        assertEquals(PlateMath.LB_PLATES, PlateMath.usablePlates(isLb = true, owned = listOf(20.0, 15.0)))
        assertEquals(listOf(45.0, 45.0), PlateMath.load(225.0, 45.0, PlateMath.LB_PLATES).perSide)
    }

    @Test
    fun ownedPlatesAreSavedInSettings() {
        val vm = IronPulseViewModel(app)
        vm.setPlatesOwned(listOf(5.0, 20.0, 20.0, 10.0))
        vm.flushWrites()
        assertEquals(listOf(20.0, 10.0, 5.0), LocalStore(app).loadSettings().platesOwned)
    }

    @Test
    fun aSettingChangedRightAfterStartupSurvivesTheOneTimeFoodSourceMigration() {
        // First launch after the upgrade: the migration has not run yet.
        LocalStore(app).saveSettings(LocalStore(app).loadSettings().copy(foodSourceMigrated = false))
        val vm = IronPulseViewModel(app)
        vm.setPlatesOwned(listOf(25.0, 5.0)) // no waiting: nothing queued at startup may overwrite this
        vm.flushWrites()

        val saved = LocalStore(app).loadSettings()
        assertEquals(listOf(25.0, 5.0), saved.platesOwned)
        assertTrue(saved.foodSourceMigrated)
        assertEquals(saved.platesOwned, vm.settings.value.platesOwned)
        assertTrue(vm.settings.value.foodSourceMigrated)
    }

    // ---------------- cardio ----------------

    @Test
    fun cardioIsLoggedAsTimeAndDistanceAndStaysOutOfVolumeAndRecords() {
        val vm = IronPulseViewModel(app)
        val treadmill = vm.allExercises.value.first { it.id == "Jogging_Treadmill" }
        val benchPress = vm.allExercises.value.first { it.category != "cardio" && it.equipment == "barbell" }
        assertTrue(vm.isCardioExercise(treadmill.id))
        assertFalse(vm.isCardioExercise(benchPress.id))

        vm.startEmptyWorkout("Mixed")
        vm.addExerciseToActiveWorkout(treadmill)
        val ex = vm.workout.value.exercises.single()
        assertTrue(ex.sets.isNotEmpty())
        vm.updateCardioSet(0, 0, durationSeconds = 1500)
        vm.updateCardioSet(0, 0, distanceMeters = 5000.0)
        vm.toggleSetCompleted(0, 0)

        val done = vm.workout.value.exercises.single().sets.first()
        assertTrue(done.completed)
        assertEquals(1500, done.durationSeconds)
        assertEquals(5000.0, done.distanceMeters, 0.0)
        // Whatever weight × reps the row was pre-filled with is dropped, and no rest timer starts.
        assertEquals(0.0, done.weight, 0.0)
        assertEquals(0, done.reps)
        assertFalse(done.isPr)
        assertEquals(0, vm.workout.value.restRemainingSeconds)

        vm.finishAndSaveWorkout()
        vm.flushWrites()
        val saved = LocalStore(app).loadHistory().single()
        assertEquals(0.0, saved.totalVolume, 0.0)
        assertEquals(0, saved.prCount)
        assertEquals(1500, saved.exercises.single().sets.single().durationSeconds)
        assertTrue(vm.exerciseHistoryPoints(treadmill.id).isEmpty())
        assertTrue(vm.repMaxRecords(treadmill.id).isEmpty())
        assertEquals(1, vm.exerciseSessions(treadmill.id).size)
        assertEquals(25, vm.weeklyReview().cardioMinutes)
        assertTrue(vm.buildWorkoutShareText(saved).contains("25 min · 5 km · 5:00 /km"))
        val csv = vm.exportHistoryCsv().lines()
        assertTrue(csv[0].endsWith("IsPR,CardioSeconds,DistanceMeters"))
        assertTrue(csv[1].endsWith(",1500,5000.0"))
    }

    @Test
    fun cardioLabelsTimesAndHealthConnectTypes() {
        val run = LoggedSet(id = "a", setNumber = 1, durationSeconds = 1530, distanceMeters = 5000.0)
        assertEquals("25:30 · 5 km · 5:06 /km", TrainingInsights.cardioLabel(run, "kg"))
        assertEquals("25:30 · 3.11 mi · 8:12 /mi", TrainingInsights.cardioLabel(run, "lb"))
        assertEquals("20 min", TrainingInsights.cardioLabel(run.copy(durationSeconds = 1200, distanceMeters = 0.0), "kg"))
        assertEquals("—", TrainingInsights.cardioLabel(LoggedSet(id = "b", setNumber = 1), "kg"))
        assertTrue(TrainingInsights.isCardioSet(run))
        assertFalse(TrainingInsights.isCardioSet(LoggedSet(id = "c", setNumber = 1, weight = 100.0, reps = 5)))

        assertEquals(1500, parseCardioMinutes("25"))
        assertEquals(1530, parseCardioMinutes("25:30"))
        assertEquals(1530, parseCardioMinutes("25.5"))
        assertEquals(0, parseCardioMinutes(""))
        assertNull(parseCardioMinutes("25:75"))
        assertNull(parseCardioMinutes("abc"))
        assertEquals("25:30", cardioMinutesText(1530))
        assertEquals("25", cardioMinutesText(1500))

        fun type(vararg names: String, allCardio: Boolean = true) = HealthConnectSyncManager.exerciseTypeFor(names.toList(), allCardio)
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL, type("Jogging, Treadmill"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE, type("Rowing, Stationary"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY, type("Bicycling, Stationary"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_BIKING, type("Bicycling"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT, type("Rope Jumping"))
        // Lifting with a cardio finisher is still a strength session.
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, type("Bench Press", "Bicycling", allCardio = false))
    }

    // ---------------- supersets in the plan ----------------

    private fun rx(id: String, group: String? = null) = RoutineExercise(exerciseId = id, exerciseName = id, supersetGroup = group)

    @Test
    fun supersetsLinkNeighboursAndUnlinkWhenTheyStopBeingNeighbours() {
        val base = listOf(rx("a"), rx("b"), rx("c"), rx("d"))
        val ab = TrainingInsights.toggleSupersetWithNext(base, 0)
        assertEquals(listOf("A", "A", null, null), ab.map { it.supersetGroup })
        val abcd = TrainingInsights.toggleSupersetWithNext(ab, 2)
        assertEquals(listOf("A", "A", "B", "B"), abcd.map { it.supersetGroup })
        // Linking the middle pair makes a three-way set under the first letter and leaves d alone.
        val tri = TrainingInsights.toggleSupersetWithNext(ab, 1)
        assertEquals(listOf("A", "A", "A", null), tri.map { it.supersetGroup })
        // Toggling again unlinks.
        assertEquals(listOf(null, null, "B", "B"), TrainingInsights.toggleSupersetWithNext(abcd, 0).map { it.supersetGroup })
        // The last exercise has nothing after it.
        assertEquals(base, TrainingInsights.toggleSupersetWithNext(base, 3))
        // Reordering that splits a pair drops the letters.
        val split = listOf(rx("a", "A"), rx("c"), rx("b", "A"))
        assertEquals(listOf(null, null, null), TrainingInsights.normalizeSupersets(split).map { it.supersetGroup })
    }

    @Test
    fun planEditorSupersetIsSavedAndClearedWhenAPartnerIsRemoved() {
        val plan = WorkoutPlan(
            id = "p", name = "Plan", goal = "strength", splitType = "custom", daysPerWeek = 1, trainingDays = listOf("MON"),
            routines = listOf(WorkoutRoutine(id = "r1", name = "Day", dayOfWeek = "MON", exercises = listOf(rx("a"), rx("b"), rx("c")))),
        )
        LocalStore(app).saveActivePlan(plan)
        val vm = IronPulseViewModel(app)
        vm.toggleRoutineSupersetWithNext("r1", 0)
        vm.flushWrites()
        assertEquals(listOf("A", "A", null), LocalStore(app).loadActivePlan()!!.routines.single().exercises.map { it.supersetGroup })
        vm.removeExerciseFromRoutine("r1", 1)
        assertEquals(listOf(null, null), vm.activePlan.value!!.routines.single().exercises.map { it.supersetGroup })
    }

    // ---------------- measurements ----------------

    @Test
    fun measurementSeriesAreOldestFirstAndSkipLogsWithoutThatMeasurement() {
        val logs = listOf(
            BodyMeasurement(id = "3", dateEpochMs = at("2026-12-01"), waistCm = 84.0, bodyFatPct = 17.5),
            BodyMeasurement(id = "1", dateEpochMs = at("2026-10-01"), waistCm = 88.0),
            BodyMeasurement(id = "2", dateEpochMs = at("2026-11-01"), bodyWeight = 80.0),
        )
        assertEquals(listOf(88.0, 84.0), TrainingInsights.measurementSeries(logs, "Waist").map { it.second })
        assertEquals(listOf(17.5), TrainingInsights.measurementSeries(logs, "Body fat").map { it.second })
        assertTrue(TrainingInsights.measurementSeries(logs, "Arms").isEmpty())
        assertEquals("%", TrainingInsights.measurementUnit("Body fat"))
        assertEquals("cm", TrainingInsights.measurementUnit("Waist"))
    }

    // ---------------- rest timer notification buttons ----------------

    @Test
    fun restTimerNotificationButtonsReachTheRunningWorkout() {
        val vm = IronPulseViewModel(app)
        vm.startEmptyWorkout("W")
        vm.startRestTimer(60, "Bench Press")
        assertEquals(60, vm.workout.value.restRemainingSeconds)

        assertTrue(RestTimerBus.send(RestTimerCommand.ADD_15))
        assertTrue(vm.workout.value.restRemainingSeconds in 74..75)

        assertTrue(RestTimerBus.send(RestTimerCommand.SKIP))
        assertEquals(0, vm.workout.value.restRemainingSeconds)
        assertNotNull(vm.workout.value)
    }

    // ---------------- review fixes ----------------

    @Test
    fun supersetsOfThreeKeepTheirOtherLinksWhenOnePairIsToggled() {
        fun groups(list: List<RoutineExercise>) = list.map { it.supersetGroup }
        val three = listOf(rx("a", "A"), rx("b", "A"), rx("c", "A"))
        // Unlinking the first pair leaves b and c together.
        val split = TrainingInsights.toggleSupersetWithNext(three, 0)
        assertEquals(listOf(null, "B", "B"), groups(split))
        // Unlinking the last pair leaves a and b together.
        assertEquals(listOf("A", "A", null), groups(TrainingInsights.toggleSupersetWithNext(three, 1)))
        // Linking into an existing pair joins it instead of breaking it.
        val joined = TrainingInsights.toggleSupersetWithNext(listOf(rx("a"), rx("b", "B"), rx("c", "B")), 0)
        assertEquals(listOf("B", "B", "B"), groups(joined))
        // Linking two pairs makes one chain of four.
        val four = TrainingInsights.toggleSupersetWithNext(listOf(rx("a", "A"), rx("b", "A"), rx("c", "B"), rx("d", "B")), 1)
        assertEquals(listOf("A", "A", "A", "A"), groups(four))
    }

    @Test
    fun plateMathSurvivesAnAbsurdTarget() {
        val load = PlateMath.load(1_100_000_000.0, 20.0, PlateMath.standardPlates(isLb = false))
        assertFalse(load.exact)
        assertTrue(load.total > 20.0)
        assertTrue(PlateMath.load(Double.MAX_VALUE, 20.0, PlateMath.standardPlates(isLb = true)).total.isFinite())
    }

    @Test
    fun ownedPlatesAreClearedWhenTheWeightUnitChanges() {
        val store = LocalStore(app)
        store.saveSettings(store.loadSettings().copy(weightUnit = "kg", platesOwned = listOf(20.0, 10.0, 5.0, 2.5)))
        assertTrue(store.convertWeightUnit("lb").platesOwned.isEmpty())
        assertTrue(store.loadSettings().platesOwned.isEmpty())
    }

    @Test
    fun cardioAndEmptySetsAreNotWorkingSetsAnywhere() {
        val treadmill = ActiveExerciseLog(
            "tread", "Jogging, Treadmill", primaryMuscles = listOf("quadriceps"),
            sets = listOf(
                LoggedSet(id = "c1", setNumber = 1, completed = true, durationSeconds = 600, distanceMeters = 2000.0),
                // Ticked from the watch with no time or distance entered.
                LoggedSet(id = "c2", setNumber = 2, completed = true),
            ),
        )
        val today = LocalDate.now().toString()
        val wk = workout(today, bench(set(100.0, 5), set(100.0, 5)), treadmill)
            .copy(startedAtEpochMs = System.currentTimeMillis() - 3_600_000, finishedAtEpochMs = System.currentTimeMillis())

        val insight = TrainingInsights.setsPerMuscle(listOf(wk), zone = ZoneId.systemDefault())
        assertEquals(mapOf("chest" to 2), insight.associate { it.muscle to it.sets })
        val historyCard = com.ironpulse.app.data.ProgressiveOverloadEngine.weeklyWorkingSetsByMuscle(listOf(wk), emptyMap())
        assertEquals(mapOf("chest" to 2), historyCard)
    }

    @Test
    fun cardioSessionTypesAreNotFooledByLookalikeNames() {
        fun type(name: String) = HealthConnectSyncManager.exerciseTypeFor(listOf(name), allCardio = true)
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE, type("Rowing, Stationary"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, type("Prowler Sprint"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_WALKING, type("Walking, Treadmill"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL, type("Jogging, Treadmill"))
    }

    @Test
    fun stallSwapSuggestionsAreOrdinaryLiftsForTheSameMuscle() {
        val all = com.ironpulse.app.data.ExerciseRepository(app).loadBundled()
        fun top(name: String, logged: Set<String> = emptySet()): List<Exercise> =
            TrainingInsights.stallSwapCandidates(all.first { it.name == name }, all, logged).take(3)

        val squat = all.first { it.name == "Barbell Squat" }
        val forSquat = top("Barbell Squat")
        assertTrue(forSquat.isNotEmpty())
        forSquat.forEach { alt ->
            assertTrue(alt.name, alt.category in setOf("strength", "powerlifting"))
            assertEquals(alt.name, squat.mechanic, alt.mechanic)
            assertTrue(alt.name, alt.primaryMuscles.any { it in squat.primaryMuscles })
        }
        assertFalse(forSquat.any { it.name.contains("Bound") })
        assertFalse(top("Barbell Deadlift").any { it.name.contains("Stone") || it.name.contains("Bands") })

        // A lift already in the user's history is offered first.
        val known = TrainingInsights.stallSwapCandidates(squat, all).last()
        assertEquals(known.id, top("Barbell Squat", setOf(known.id)).first().id)
        assertTrue(TrainingInsights.stallSwapCandidates(null, all).isEmpty())
    }

    @Test
    fun pickingAStallFixHidesTheCardForThreeWeeks() {
        val days = listOf("2026-11-01", "2026-11-08", "2026-11-15", "2026-11-22", "2026-11-29", "2026-12-06")
        val tops = listOf(100.0, 100.0, 100.0, 90.0, 100.0, 100.0)
        val store = LocalStore(app)
        store.saveHistory(days.zip(tops).map { (d, w) -> workout(d, bench(set(w, 5))) })
        val vm = IronPulseViewModel(app)
        assertNotNull(vm.stallAdviceFor("bench", "Bench Press", "5-8"))

        vm.snoozeStall("bench")
        assertNull(vm.stallAdviceFor("bench", "Bench Press", "8-12"))

        // Three weeks on the card may come back; the old entry is dropped when another is added.
        val later = System.currentTimeMillis() + 22L * 24 * 3600 * 1000
        vm.snoozeStall("squat", nowMs = later)
        assertEquals(setOf("squat"), vm.settings.value.stallSnoozedUntil.keys)
        assertNotNull(vm.stallAdviceFor("bench", "Bench Press", "5-8"))
    }
}
