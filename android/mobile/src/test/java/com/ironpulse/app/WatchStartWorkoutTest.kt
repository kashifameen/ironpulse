package com.ironpulse.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.wearable.MessageEvent
import com.ironpulse.app.data.ExerciseRepository
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.WatchWorkoutStarter
import com.ironpulse.app.data.WorkoutFactory
import com.ironpulse.app.service.PhoneWearListenerService
import com.ironpulse.app.service.WatchStartNotifier
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.RoutineExercise
import com.ironpulse.shared.WearProtocol
import com.ironpulse.shared.WearRoutines
import com.ironpulse.shared.WorkoutPlan
import com.ironpulse.shared.WorkoutRoutine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Starting a routine from the watch: shared workout factory, closed-app and open-app paths, routine list payload. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WatchStartWorkoutTest {

    private lateinit var app: Application
    private lateinit var bench: Exercise
    private lateinit var row: Exercise

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        // ViewModels made by earlier tests are never cleared; start every test with the app "closed".
        WatchWorkoutStarter.detachAllHostsForTest()
        val barbell = ExerciseRepository(app).loadBundled().filter { it.equipment == "barbell" }
        bench = barbell[0]
        row = barbell[1]
    }

    @After
    fun tearDown() {
        WatchWorkoutStarter.detachAllHostsForTest()
    }

    private fun plan() = WorkoutPlan(
        id = "p1", name = "Mine", goal = "muscle_building", splitType = "custom", daysPerWeek = 2,
        trainingDays = listOf("MON", "THU"),
        routines = listOf(
            WorkoutRoutine(
                id = "r1", name = "Push", dayOfWeek = "MON",
                exercises = listOf(
                    RoutineExercise(bench.id, bench.name, targetSets = 4, targetReps = "6-8", restSeconds = 150, notes = "plan note"),
                    RoutineExercise(row.id, row.name, supersetGroup = "A"),
                    RoutineExercise("not_in_library", "Mystery Lift", targetSets = 2),
                ),
            ),
            WorkoutRoutine(
                id = "r2", name = "Pull", dayOfWeek = "THU",
                exercises = listOf(RoutineExercise(row.id, row.name)),
            ),
        ),
    )

    /** One earlier bench session, so the overload engine and "previous" columns have something to say. */
    private fun history() = listOf(
        CompletedWorkout(
            id = "w1", routineId = "r1", name = "Push",
            startedAtEpochMs = 1_700_000_000_000L, finishedAtEpochMs = 1_700_003_600_000L,
            durationSeconds = 3600, totalVolume = 1920.0, completedSets = 3, prCount = 0,
            exercises = listOf(
                ActiveExerciseLog(
                    exerciseId = bench.id, exerciseName = bench.name, targetReps = "6-8",
                    sets = (1..3).map { LoggedSet(id = "h$it", setNumber = it, weight = 80.0, reps = 8, completed = true) },
                ),
            ),
        ),
    )

    private fun seedDisk(settings: AppSettings = AppSettings(exerciseNotes = mapOf(row.id to "elbows tucked"))) {
        LocalStore(app).apply {
            saveActivePlan(plan())
            saveHistory(history())
            saveSettings(settings)
        }
    }

    /** Set ids are random and the start time is "now": blank both so two builds can be compared. */
    private fun ActiveWorkoutState.comparable() = copy(
        startedAtEpochMs = 0L,
        elapsedSeconds = 0,
        exercises = exercises.map { ex -> ex.copy(sets = ex.sets.map { it.copy(id = "") }) },
    )

    private fun ActiveWorkoutState.setIds() = exercises.flatMap { ex -> ex.sets.map { it.id } }

    private fun messageEvent(path: String, body: String) = object : MessageEvent {
        override fun getRequestId() = 1
        override fun getPath() = path
        override fun getData() = body.encodeToByteArray()
        override fun getSourceNodeId() = "watch"
    }

    @Test
    fun factoryBuildsTheSameWorkoutAsTheViewModel() {
        seedDisk()
        val vm = IronPulseViewModel(app)
        val routine = plan().routines.first()

        vm.startWorkoutFromRoutine(routine)
        val fromViewModel = vm.workout.value
        val fromFactory = WorkoutFactory.buildFromRoutine(
            routine = routine,
            exercisesById = vm.exerciseByIdMap(),
            history = vm.history.value,
            settings = vm.settings.value,
        )

        assertEquals(fromViewModel.comparable(), fromFactory.comparable())
        // And it is a real, pre-filled workout rather than two equal empty ones.
        assertTrue(fromFactory.isActive)
        assertEquals("r1", fromFactory.routineId)
        assertEquals("Push", fromFactory.workoutName)
        assertEquals(listOf(4, 3, 2), fromFactory.exercises.map { it.sets.size })
        val benchLog = fromFactory.exercises[0]
        assertEquals(bench.primaryMuscles, benchLog.primaryMuscles)
        assertEquals("plan note", benchLog.notes)
        assertEquals(150, benchLog.sets.first().restSeconds)
        assertEquals(80.0, benchLog.sets.first().previousWeight)
        assertEquals(8, benchLog.sets.first().previousReps)
        val target = vm.recommendationFor(bench.id, "6-8")
        assertTrue(target.hasHistory)
        assertTrue(benchLog.sets.all { it.weight == target.recommendedWeight && it.reps == target.recommendedReps })
        assertEquals("elbows tucked", fromFactory.exercises[1].notes) // saved note wins over the plan's
        assertEquals("A", fromFactory.exercises[1].supersetGroup)
        assertEquals(fromFactory.setIds().size, fromFactory.setIds().toSet().size)
    }

    @Test
    fun factoryAppliesDeloadModeLikeTheViewModel() {
        seedDisk(AppSettings(deloadModeEnabled = true))
        val vm = IronPulseViewModel(app)
        val routine = plan().routines.first()

        vm.startWorkoutFromRoutine(routine)
        val fromFactory = WorkoutFactory.buildFromRoutine(routine, vm.exerciseByIdMap(), vm.history.value, vm.settings.value)

        assertEquals(vm.workout.value.comparable(), fromFactory.comparable())
        val normal = WorkoutFactory.recommendationFor(bench.id, "6-8", bench, history(), AppSettings())
        assertTrue(fromFactory.exercises[0].sets.first().weight < normal.recommendedWeight)
    }

    @Test
    fun closedAppStartSavesTheWorkoutThePhoneWouldHaveBuilt() {
        seedDisk()
        val store = LocalStore(app)

        val outcome = WatchWorkoutStarter.start(app, "r1", nowMs = 1_780_000_000_000L)

        assertTrue(outcome is WatchWorkoutStarter.Outcome.Started)
        outcome as WatchWorkoutStarter.Outcome.Started
        val saved = store.loadActiveWorkout()!!
        assertEquals(outcome.state, saved)
        assertEquals(1_780_000_000_000L, saved.startedAtEpochMs)
        val exercisesById = (ExerciseRepository(app).loadBundled() + store.loadCustomExercises()).associateBy { it.id }
        val expected = WorkoutFactory.buildFromRoutine(plan().routines.first(), exercisesById, history(), store.loadSettings())
        assertEquals(expected.comparable(), saved.comparable())

        // The watch is told about the first set of the first exercise.
        val snapshot = outcome.snapshot
        assertTrue(snapshot.isActive)
        assertEquals("Push", snapshot.workoutName)
        assertEquals(bench.name, snapshot.currentExerciseName)
        assertEquals(row.name, snapshot.nextExerciseName)
        assertEquals(1, snapshot.currentSetNumber)
        assertEquals(4, snapshot.totalSetsForExercise)
        assertEquals(saved.exercises[0].sets[0].id, snapshot.currentSetId)
        assertEquals(saved.exercises[0].sets[0].weight, snapshot.targetWeight, 0.0)
        assertEquals("Prev: 80×8", snapshot.prevHint)
        assertTrue(snapshot.overloadBadge.isNotBlank())

        // Opening the app afterwards restores exactly that workout (same set ids, nothing rebuilt).
        val vm = IronPulseViewModel(app)
        assertTrue(vm.workout.value.isActive)
        assertEquals(saved.setIds(), vm.workout.value.setIds())
        assertEquals(saved.comparable(), vm.workout.value.comparable())
    }

    @Test
    fun listenerServiceStartsTheRoutineWhenTheAppIsClosed() {
        seedDisk()
        val service = Robolectric.setupService(PhoneWearListenerService::class.java)

        service.onMessageReceived(messageEvent(WearProtocol.MSG_START_ROUTINE, "r2"))

        val saved = LocalStore(app).loadActiveWorkout()
        assertNotNull(saved)
        assertTrue(saved!!.isActive)
        assertEquals("r2", saved.routineId)
        assertEquals("Pull", saved.workoutName)

        // The watch's set buttons need the app open, so the phone says so.
        val nm = app.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val shown = org.robolectric.Shadows.shadowOf(nm).getNotification(WatchStartNotifier.NOTIFICATION_ID)
        assertNotNull(shown)
        assertEquals("Pull started from your watch", shown.extras.getString(android.app.Notification.EXTRA_TITLE))
        assertEquals(WatchStartNotifier.BODY, shown.extras.getString(android.app.Notification.EXTRA_TEXT))

        // Opening the app clears it; a start handed to the open app never shows it.
        val vm = IronPulseViewModel(app)
        assertNull(org.robolectric.Shadows.shadowOf(nm).getNotification(WatchStartNotifier.NOTIFICATION_ID))
        service.onMessageReceived(messageEvent(WearProtocol.MSG_START_ROUTINE, "r1"))
        assertNull(org.robolectric.Shadows.shadowOf(nm).getNotification(WatchStartNotifier.NOTIFICATION_ID))
        assertEquals("r2", vm.workout.value.routineId)
    }

    @Test
    fun unknownRoutineIdDoesNothing() {
        seedDisk()

        // App closed.
        assertEquals(WatchWorkoutStarter.Outcome.UnknownRoutine, WatchWorkoutStarter.start(app, "nope"))
        Robolectric.setupService(PhoneWearListenerService::class.java).apply {
            onMessageReceived(messageEvent(WearProtocol.MSG_START_ROUTINE, "nope"))
            onMessageReceived(messageEvent(WearProtocol.MSG_START_ROUTINE, "  "))
        }
        assertNull(LocalStore(app).loadActiveWorkout())

        // App open.
        val vm = IronPulseViewModel(app)
        vm.startRoutineFromWatch("nope")
        assertEquals(WatchWorkoutStarter.Outcome.HandedToApp, WatchWorkoutStarter.start(app, "nope"))
        assertFalse(vm.workout.value.isActive)
        vm.flushWrites()
        assertNull(LocalStore(app).loadActiveWorkout())
    }

    @Test
    fun closedAppStartWithoutAPlanDoesNothing() {
        assertEquals(WatchWorkoutStarter.Outcome.UnknownRoutine, WatchWorkoutStarter.start(app, "r1"))
        assertNull(LocalStore(app).loadActiveWorkout())
    }

    @Test
    fun closedAppStartDoesNotReplaceAnActiveWorkout() {
        seedDisk()
        val first = WatchWorkoutStarter.start(app, "r1", nowMs = 1_780_000_000_000L) as WatchWorkoutStarter.Outcome.Started

        val second = WatchWorkoutStarter.start(app, "r2", nowMs = 1_780_000_090_000L)

        assertTrue(second is WatchWorkoutStarter.Outcome.AlreadyActive)
        second as WatchWorkoutStarter.Outcome.AlreadyActive
        assertEquals("r1", second.state.routineId)
        assertEquals(first.state.setIds(), second.state.setIds())
        assertEquals(first.state, LocalStore(app).loadActiveWorkout()) // file untouched
        // The watch gets the running workout again, with its clock moved on.
        assertEquals("Push", second.snapshot.workoutName)
        assertEquals(90, second.snapshot.elapsedSeconds)
        assertEquals(first.snapshot.currentSetId, second.snapshot.currentSetId)
    }

    @Test
    fun openAppStartFromWatchDoesNotReplaceOrDuplicate() {
        seedDisk()
        val vm = IronPulseViewModel(app)
        assertFalse(vm.workout.value.isActive)

        // One tap can arrive twice: through the in-app listener and through the background service.
        vm.startRoutineFromWatch("r1")
        val started = vm.workout.value
        assertTrue(started.isActive)
        assertEquals("r1", started.routineId)
        assertEquals(WatchWorkoutStarter.Outcome.HandedToApp, WatchWorkoutStarter.start(app, "r1"))
        assertEquals(started.setIds(), vm.workout.value.setIds())
        assertEquals(started.startedAtEpochMs, vm.workout.value.startedAtEpochMs)

        // A different routine while one is running is ignored too.
        vm.startRoutineFromWatch("r2")
        Robolectric.setupService(PhoneWearListenerService::class.java)
            .onMessageReceived(messageEvent(WearProtocol.MSG_START_ROUTINE, "r2"))
        assertEquals("r1", vm.workout.value.routineId)
        assertEquals(started.setIds(), vm.workout.value.setIds())

        // And it is the same workout a tap in the phone app would have started.
        val expected = WorkoutFactory.buildFromRoutine(plan().routines.first(), vm.exerciseByIdMap(), vm.history.value, vm.settings.value)
        assertEquals(expected.comparable(), started.comparable())
    }

    @Test
    fun openAppKeepsAWorkoutStartedOnThePhone() {
        seedDisk()
        val vm = IronPulseViewModel(app)
        vm.startEmptyWorkout("Quick Workout")

        vm.startRoutineFromWatch("r1")

        assertEquals("Quick Workout", vm.workout.value.workoutName)
        assertNull(vm.workout.value.routineId)
        assertTrue(vm.workout.value.exercises.isEmpty())
    }

    @Test
    fun routinesPayloadRoundTripsWithTodayFirst() {
        val payload = WearRoutines.build(plan().routines, dayKey = "THU")

        assertEquals(listOf("r2", "r1"), payload.routines.map { it.routineId })
        assertEquals("r2", payload.todayRoutineId)
        assertEquals("THU", payload.dayKey)
        val pull = payload.routines.first()
        assertEquals("Pull", pull.name)
        assertEquals("THU", pull.dayOfWeek)
        assertEquals(1, pull.exerciseCount)
        assertEquals(3, payload.routines[1].exerciseCount)

        val text = WearRoutines.encode(payload)
        assertEquals(payload, WearRoutines.decode(text))
        assertFalse("names only: no exercise details in the payload", text.contains(bench.name))
        assertNull(WearRoutines.decode("{not json"))
        assertEquals(payload, WearRoutines.decode(text.replaceFirst("{", "{\"futureField\":1,")))
    }

    @Test
    fun routinesPayloadIsResortedWhenTheDayChanges() {
        val thursday = WearRoutines.build(plan().routines, dayKey = "THU")

        // Read on the watch the next Monday without the phone having republished.
        val monday = WearRoutines.forDay(thursday, "MON")
        assertEquals(listOf("r1", "r2"), monday.routines.map { it.routineId })
        assertEquals("r1", monday.todayRoutineId)
        assertEquals(WearRoutines.build(plan().routines, "MON"), monday)

        // Rest day: nothing is marked as today, the next session comes first.
        val tuesday = WearRoutines.forDay(thursday, "TUE")
        assertEquals("", tuesday.todayRoutineId)
        assertEquals(listOf("r2", "r1"), tuesday.routines.map { it.routineId })
        assertEquals(WearRoutines.build(plan().routines, "TUE"), tuesday)

        assertEquals(thursday, WearRoutines.forDay(thursday, "THU"))
        assertTrue(WearRoutines.build(emptyList(), "MON").routines.isEmpty())
    }
}
