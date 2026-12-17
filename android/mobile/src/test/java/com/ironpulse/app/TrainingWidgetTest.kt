package com.ironpulse.app

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.view.View
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.data.ActiveWorkoutBadge
import com.ironpulse.app.data.ActiveWorkoutWidgetCache
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.widget.IronPulseDeepLinks
import com.ironpulse.app.widget.IronPulseWidgetUpdater
import com.ironpulse.app.widget.TrainingWidgetData
import com.ironpulse.app.widget.TrainingWidgetDataBuilder
import com.ironpulse.app.widget.TrainingWidgetProvider
import com.ironpulse.app.widget.TrainingWidgetState
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.RoutineExercise
import com.ironpulse.shared.WorkoutPlan
import com.ironpulse.shared.WorkoutRoutine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TrainingWidgetTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application
    private val today: LocalDate = LocalDate.now()
    private val zone: ZoneId = ZoneId.systemDefault()

    @Before
    fun setUp() {
        resetViewModelFactory()
        ActiveWorkoutWidgetCache.update(null)
        app = ApplicationProvider.getApplicationContext()
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    @After
    fun tearDown() {
        ActiveWorkoutWidgetCache.update(null)
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        resetViewModelFactory()
    }

    private fun resetViewModelFactory() {
        runCatching {
            val field = ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance")
            field.isAccessible = true
            field.set(null, null)
        }
    }

    private fun dayKey(offsetDays: Long) = ProgressiveOverloadEngine.dayKeyOf(today.plusDays(offsetDays))

    private fun exercises(count: Int) = (1..count).map { RoutineExercise("ex$it", "Exercise $it") }

    private fun plan(vararg routines: WorkoutRoutine) = WorkoutPlan(
        id = "plan", name = "Mine", goal = "muscle_building", splitType = "custom",
        daysPerWeek = routines.size, trainingDays = routines.map { it.dayOfWeek }, routines = routines.toList(),
    )

    private fun workoutOn(date: LocalDate, name: String = "Push Day", routineId: String? = "r-push"): CompletedWorkout {
        val noon = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        return CompletedWorkout(
            id = "wk-$date", routineId = routineId, name = name,
            startedAtEpochMs = noon - 3_600_000L, finishedAtEpochMs = noon,
            durationSeconds = 3600, totalVolume = 9000.0, completedSets = 15, prCount = 0,
        )
    }

    private fun render(data: TrainingWidgetData): View =
        TrainingWidgetProvider.buildRemoteViews(app, data).apply(app, FrameLayout(app))

    private fun View.text(id: Int): String = findViewById<TextView>(id).text.toString()

    /** Taps the widget button and returns the deep-link destination the launched activity receives. */
    private fun tapButton(view: View): String? {
        val shadowApp = Shadows.shadowOf(app)
        shadowApp.clearNextStartedActivities()
        view.findViewById<View>(R.id.btn_training_start).performClick()
        ShadowLooper.idleMainLooper()
        val started = shadowApp.nextStartedActivity
        assertNotNull("The widget button should launch the app", started)
        assertEquals(MainActivity::class.java.name, started.component?.className)
        return started.getStringExtra(IronPulseDeepLinks.EXTRA_DEEP_LINK)
    }

    @Test
    fun trainingDay_showsStreakWeekCountRoutineAndStartButton() {
        val store = LocalStore(app)
        store.saveSettings(AppSettings(weeklyWorkoutGoal = 4))
        store.saveActivePlan(
            plan(
                WorkoutRoutine("r-push", "Push Day", dayKey(0), exercises = exercises(6)),
                WorkoutRoutine("r-pull", "Pull Day", dayKey(1), exercises = exercises(5)),
            ),
        )
        // Trained in each of the two weeks before this one, nothing yet this week.
        store.saveHistory(listOf(workoutOn(today.minusDays(7)), workoutOn(today.minusDays(14))))

        val data = TrainingWidgetDataBuilder.build(store, today = today)
        val view = render(data)

        assertEquals(TrainingWidgetState.TRAINING_DAY, data.state)
        assertEquals("🔥 2 week streak", view.text(R.id.training_streak_text))
        assertEquals("0 / 4 workouts this week", view.text(R.id.training_week_text))
        assertEquals(0, view.findViewById<ProgressBar>(R.id.training_week_progress).progress)
        assertEquals("Push Day", view.text(R.id.training_headline))
        assertEquals("Today · 6 exercises", view.text(R.id.training_detail))
        assertEquals("Start", view.text(R.id.btn_training_start))
        assertEquals("r-push", data.startRoutineId)
        assertEquals("start_routine:r-push", tapButton(view))
    }

    @Test
    fun restDay_showsNextRoutineWithItsDay_andStartBeginsThatRoutine() {
        val store = LocalStore(app)
        store.saveSettings(AppSettings(weeklyWorkoutGoal = 3))
        store.saveActivePlan(
            plan(
                WorkoutRoutine("r-legs", "Leg Day", dayKey(3), exercises = exercises(4)),
                WorkoutRoutine("r-pull", "Pull Day", dayKey(2), exercises = exercises(1)),
            ),
        )

        val data = TrainingWidgetDataBuilder.build(store, today = today)
        val view = render(data)

        val dayLabel = dayKey(2).lowercase().replaceFirstChar { it.uppercase() }
        assertEquals(TrainingWidgetState.REST_DAY, data.state)
        assertEquals("Rest day", view.text(R.id.training_headline))
        assertEquals("Next: Pull Day · $dayLabel · 1 exercise", view.text(R.id.training_detail))
        assertEquals("No streak yet", view.text(R.id.training_streak_text))
        assertEquals("0 / 3 workouts this week", view.text(R.id.training_week_text))
        assertEquals("Start", view.text(R.id.btn_training_start))
        assertEquals("start_routine:r-pull", tapButton(view))
    }

    @Test
    fun noPlan_asksToPickAProgram_andButtonOnlyOpensTheWorkoutScreen() {
        val data = TrainingWidgetDataBuilder.build(LocalStore(app), today = today)
        val view = render(data)

        assertEquals(TrainingWidgetState.NO_PLAN, data.state)
        assertEquals("No plan yet", view.text(R.id.training_headline))
        assertEquals("Open IronPulse to pick a program", view.text(R.id.training_detail))
        assertEquals("Open", view.text(R.id.btn_training_start))
        assertNull(data.startRoutineId)
        assertEquals(IronPulseDeepLinks.DEST_WORKOUT, tapButton(view))

        // A plan with no routines is treated the same way.
        val empty = TrainingWidgetDataBuilder.build(emptyList(), 4, plan(), today = today)
        assertEquals(TrainingWidgetState.NO_PLAN, empty.state)
    }

    @Test
    fun activeWorkout_showsResume_andButtonDoesNotStartAnotherRoutine() {
        val store = LocalStore(app)
        store.saveActivePlan(plan(WorkoutRoutine("r-push", "Push Day", dayKey(0), exercises = exercises(6))))

        ActiveWorkoutWidgetCache.update(ActiveWorkoutBadge(true, "Push Day", 5))
        val live = TrainingWidgetDataBuilder.build(store, today = today)
        val liveView = render(live)
        assertEquals(TrainingWidgetState.ACTIVE, live.state)
        assertEquals("Push Day", liveView.text(R.id.training_headline))
        assertEquals("In progress · 5 sets done", liveView.text(R.id.training_detail))
        assertEquals("Resume", liveView.text(R.id.btn_training_start))
        assertNull(live.startRoutineId)
        assertEquals(IronPulseDeepLinks.DEST_WORKOUT, tapButton(liveView))

        // After the process was killed the workout only exists on disk; the app restores it on launch.
        ActiveWorkoutWidgetCache.update(null)
        store.saveActiveWorkout(
            ActiveWorkoutState(isActive = true, workoutName = "Leg Day", startedAtEpochMs = System.currentTimeMillis()),
        )
        val saved = TrainingWidgetDataBuilder.build(store, today = today)
        assertEquals(TrainingWidgetState.ACTIVE, saved.state)
        assertEquals("Leg Day", saved.headlineText)
        assertEquals("In progress · 0 sets done", saved.detailText)
        assertEquals("Resume", saved.buttonText)

        store.clearActiveWorkout()
        assertEquals(TrainingWidgetState.TRAINING_DAY, TrainingWidgetDataBuilder.build(store, today = today).state)
    }

    @Test
    fun workoutDoneToday_countsTowardsTheWeek_andPointsAtTheNextRoutine() {
        val routines = plan(
            WorkoutRoutine("r-push", "Push Day", dayKey(0), exercises = exercises(6)),
            WorkoutRoutine("r-pull", "Pull Day", dayKey(1), exercises = exercises(5)),
        )
        val data = TrainingWidgetDataBuilder.build(
            history = listOf(workoutOn(today)),
            weeklyGoal = 1,
            activePlan = routines,
            today = today,
        )
        val view = render(data)

        assertEquals(TrainingWidgetState.DONE_TODAY, data.state)
        assertEquals("✓ Push Day done", view.text(R.id.training_headline))
        assertTrue(view.text(R.id.training_detail).startsWith("Next: Pull Day · "))
        assertTrue(view.text(R.id.training_detail).endsWith(" · 5 exercises"))
        assertEquals("1 / 1 workouts this week", view.text(R.id.training_week_text))
        assertEquals(100, view.findViewById<ProgressBar>(R.id.training_week_progress).progress)
        assertTrue(data.weekGoalReached)
        assertEquals("🔥 1 week streak", view.text(R.id.training_streak_text))
        assertEquals("r-pull", data.startRoutineId)
    }

    @Test
    fun routinesWithoutWeekdays_rotateAfterTheLastOneTrained() {
        val rotation = plan(
            WorkoutRoutine("a", "Workout A", "", exercises = exercises(3)),
            WorkoutRoutine("b", "Workout B", "", exercises = exercises(3)),
        )
        val fresh = TrainingWidgetDataBuilder.build(emptyList(), 3, rotation, today = today)
        assertEquals(TrainingWidgetState.TRAINING_DAY, fresh.state)
        assertEquals("Workout A", fresh.headlineText)
        assertEquals("Up next · 3 exercises", fresh.detailText)
        assertEquals("a", fresh.startRoutineId)

        val afterA = TrainingWidgetDataBuilder.build(
            listOf(workoutOn(today.minusDays(2), name = "Workout A", routineId = "a")), 3, rotation, today = today,
        )
        assertEquals("Workout B", afterA.headlineText)
        assertEquals("b", afterA.startRoutineId)

        val doneA = TrainingWidgetDataBuilder.build(
            listOf(workoutOn(today, name = "Workout A", routineId = "a")), 3, rotation, today = today,
        )
        assertEquals(TrainingWidgetState.DONE_TODAY, doneA.state)
        assertEquals("Next: Workout B · 3 exercises", doneA.detailText)
    }

    @Test
    fun startLink_roundTripsTheRoutineId_andIgnoresOtherDestinations() {
        val dest = IronPulseDeepLinks.startRoutineDestination("r-push")
        assertEquals("start_routine:r-push", dest)
        assertEquals("r-push", IronPulseDeepLinks.routineIdToStart(dest))
        assertEquals("id:with:colons", IronPulseDeepLinks.routineIdToStart(IronPulseDeepLinks.startRoutineDestination("id:with:colons")))
        assertNull(IronPulseDeepLinks.routineIdToStart(IronPulseDeepLinks.DEST_WORKOUT))
        assertNull(IronPulseDeepLinks.routineIdToStart("start_routine:"))
        assertNull(IronPulseDeepLinks.routineIdToStart("start_routine"))
        assertNull(IronPulseDeepLinks.routineIdToStart(null))

        val intent = IronPulseDeepLinks.createMainIntent(app, dest)
        assertEquals(dest, intent.getStringExtra(IronPulseDeepLinks.EXTRA_DEEP_LINK))
        assertEquals(MainActivity::class.java.name, intent.component?.className)
    }

    @Test
    fun startLink_resolvesToARoutineOnlyWhenIdleAndStillInThePlan() {
        val push = WorkoutRoutine("r-push", "Push Day", "MON", exercises = exercises(2))
        val current = plan(push, WorkoutRoutine("r-pull", "Pull Day", "WED"))
        val dest = IronPulseDeepLinks.startRoutineDestination("r-push")

        assertEquals(push, IronPulseDeepLinks.routineToStart(dest, current, workoutActive = false))
        assertNull("A running workout is resumed, not replaced", IronPulseDeepLinks.routineToStart(dest, current, workoutActive = true))
        assertNull(IronPulseDeepLinks.routineToStart(IronPulseDeepLinks.startRoutineDestination("gone"), current, workoutActive = false))
        assertNull(IronPulseDeepLinks.routineToStart(dest, null, workoutActive = false))
        assertNull(IronPulseDeepLinks.routineToStart(IronPulseDeepLinks.DEST_WORKOUT, current, workoutActive = false))
    }

    @Test
    fun startLink_isIgnoredWhenTheAppIsReopenedFromRecents() {
        val dest = IronPulseDeepLinks.startRoutineDestination("r-push")
        val fresh = IronPulseDeepLinks.createMainIntent(app, dest)
        val replayed = IronPulseDeepLinks.createMainIntent(app, dest)
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        val replayedPlain = IronPulseDeepLinks.createMainIntent(app, IronPulseDeepLinks.DEST_WORKOUT)
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        assertFalse(IronPulseDeepLinks.isReplayedStartLink(fresh, dest))
        assertTrue(IronPulseDeepLinks.isReplayedStartLink(replayed, dest))
        assertFalse(IronPulseDeepLinks.isReplayedStartLink(replayedPlain, IronPulseDeepLinks.DEST_WORKOUT))
    }

    @Test
    fun mainActivity_startLinkStartsTheRoutine_andAReplayFromRecentsDoesNot() {
        val store = LocalStore(app)
        store.saveSettings(
            AppSettings(
                hasCompletedOnboarding = true,
                hasSeenFeatureGuide = true,
                serverUrl = "",
                useServerBarcodeProxy = false,
                biometricsAutoSyncEnabled = false,
            ),
        )
        store.saveActivePlan(
            plan(
                WorkoutRoutine("r-push", "Push Day", dayKey(0), exercises = listOf(RoutineExercise("bench", "Bench Press"))),
                WorkoutRoutine("r-pull", "Pull Day", dayKey(1)),
            ),
        )
        composeRule.mainClock.autoAdvance = false
        val dest = IronPulseDeepLinks.startRoutineDestination("r-push")

        fun pump() {
            ShadowLooper.idleMainLooper()
            composeRule.mainClock.advanceTimeBy(50L)
            ShadowLooper.idleMainLooper()
        }

        // Reopened from Recents with the old Start intent: the app opens but no workout starts.
        val replayed = IronPulseDeepLinks.createMainIntent(app, dest).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        ActivityScenario.launch<MainActivity>(replayed).use { scenario ->
            repeat(20) { pump() }
            scenario.onActivity { activity ->
                val vm = ViewModelProvider(activity)[IronPulseViewModel::class.java]
                assertFalse(vm.workout.value.isActive)
                vm.flushWrites()
            }
        }
        resetViewModelFactory()

        ActivityScenario.launch<MainActivity>(IronPulseDeepLinks.createMainIntent(app, dest)).use { scenario ->
            var active = ActiveWorkoutState()
            val deadline = System.currentTimeMillis() + 8_000L
            while (!active.isActive && System.currentTimeMillis() < deadline) {
                pump()
                scenario.onActivity { activity ->
                    active = ViewModelProvider(activity)[IronPulseViewModel::class.java].workout.value
                }
            }
            assertTrue("The Start link should begin the routine", active.isActive)
            assertEquals("r-push", active.routineId)
            assertEquals("Push Day", active.workoutName)
            assertEquals(listOf("Bench Press"), active.exercises.map { it.exerciseName })
            scenario.onActivity { activity ->
                val vm = ViewModelProvider(activity)[IronPulseViewModel::class.java]
                vm.discardWorkout()
                vm.flushWrites()
            }
        }
    }

    @Test
    fun widgetIsRegistered_andRefreshIsSafeWithNothingPinned() {
        val info = app.packageManager.getReceiverInfo(
            ComponentName(app, TrainingWidgetProvider::class.java),
            PackageManager.GET_META_DATA,
        )
        assertTrue(info.exported)
        assertEquals(R.xml.widget_training_info, info.metaData.getInt("android.appwidget.provider"))

        IronPulseWidgetUpdater.refreshTrainingWidgets(app)
        IronPulseWidgetUpdater.refreshAll(app)
        TrainingWidgetProvider().onUpdate(app, android.appwidget.AppWidgetManager.getInstance(app), intArrayOf())
    }
}
