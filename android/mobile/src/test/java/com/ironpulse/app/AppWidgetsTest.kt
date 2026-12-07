package com.ironpulse.app

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.data.ActiveWorkoutBadge
import com.ironpulse.app.data.ActiveWorkoutWidgetCache
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.service.CustomReminderReceiver
import com.ironpulse.app.service.CustomReminderScheduler
import com.ironpulse.app.widget.BiometricsWidgetProvider
import com.ironpulse.app.widget.HabitsWidgetProvider
import com.ironpulse.app.widget.IronPulseDeepLinks
import com.ironpulse.app.widget.MacrosWorkoutWidgetProvider
import com.ironpulse.app.widget.WaterWidgetProvider
import com.ironpulse.app.widget.WidgetDataBuilder
import com.ironpulse.app.widget.WorkoutBadgeState
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.CustomDailyReminder
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.NutritionLogEntry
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
class AppWidgetsTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        resetAndroidViewModelFactorySingleton()
        ActiveWorkoutWidgetCache.update(null)
        app = ApplicationProvider.getApplicationContext()
        clearLocalStore()
        composeRule.mainClock.autoAdvance = false
        val shadowApp = Shadows.shadowOf(app)
        shadowApp.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowApp.denyPermissions(Manifest.permission.CAMERA)
    }

    @After
    fun tearDown() {
        ActiveWorkoutWidgetCache.update(null)
        clearLocalStore()
        resetAndroidViewModelFactorySingleton()
    }

    private fun resetAndroidViewModelFactorySingleton() {
        runCatching {
            val field = ViewModelProvider.AndroidViewModelFactory::class.java
                .getDeclaredField("_instance")
            field.isAccessible = true
            field.set(null, null)
        }
    }

    private fun clearLocalStore() {
        app.filesDir?.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun preSaveCompletedOnboardingSettings() {
        LocalStore(app).saveSettings(
            AppSettings(
                hasCompletedOnboarding = true,
                hasSeenFeatureGuide = true,
                username = "Tester",
                serverUrl = "",
                useServerBarcodeProxy = false,
                biometricsAutoSyncEnabled = false,
            ),
        )
    }

    private fun waitUntilCondition(timeoutMs: Long = 8_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            composeRule.mainClock.advanceTimeBy(50L)
            ShadowLooper.idleMainLooper()
            if (runCatching { condition() }.getOrDefault(false)) return
            Thread.sleep(10L)
        }
        ShadowLooper.idleMainLooper()
        composeRule.mainClock.advanceTimeBy(50L)
        ShadowLooper.idleMainLooper()
        assertTrue("Timed out after ${timeoutMs}ms waiting for UI condition", condition())
    }

    // 1. Water Intake Widget: RemoteViews inflation, +500ml, +1L, -250 undo, hostile deltas, 10L cap & ViewModel sync
    @Test
    fun waterWidget_rendersAndHandles500ml_1L_undo_cap_andInvalidDelta() {
        val store = LocalStore(app)
        val today = LocalDate.now().toString()
        val provider = WaterWidgetProvider()

        fun inflateWaterView(): View {
            val data = WidgetDataBuilder.buildWaterWidgetData(store)
            return WaterWidgetProvider.buildRemoteViews(app, data).apply(app, FrameLayout(app))
        }

        fun sendWaterDelta(deltaMl: Int) {
            provider.onReceive(
                app,
                Intent(app, WaterWidgetProvider::class.java).apply {
                    action = WaterWidgetProvider.ACTION_ADD_WATER
                    putExtra(WaterWidgetProvider.EXTRA_DELTA_ML, deltaMl)
                },
            )
        }

        // Initial 0 ml render with all quick-add pills intact
        val initialView = inflateWaterView()
        assertEquals(
            "0 / 3,000 ml",
            initialView.findViewById<TextView>(R.id.water_amount_text).text.toString(),
        )
        assertEquals(
            "0%",
            initialView.findViewById<TextView>(R.id.water_percent_badge).text.toString(),
        )
        assertEquals(
            "+250ml",
            initialView.findViewById<TextView>(R.id.btn_water_plus_250).text.toString(),
        )
        assertEquals(
            "+500ml",
            initialView.findViewById<TextView>(R.id.btn_water_plus_500).text.toString(),
        )
        assertEquals(
            "+1L",
            initialView.findViewById<TextView>(R.id.btn_water_plus_1000).text.toString(),
        )
        assertEquals(
            "−250",
            initialView.findViewById<TextView>(R.id.btn_water_minus_250).text.toString(),
        )
        assertEquals(0, initialView.findViewById<ProgressBar>(R.id.water_progress).progress)

        // +500ml persists atomically and updates inflated widget text
        sendWaterDelta(500)
        assertEquals(500, store.loadSettings().dailyWaterMlByDate[today])
        val after500View = inflateWaterView()
        assertEquals(
            "500 / 3,000 ml",
            after500View.findViewById<TextView>(R.id.water_amount_text).text.toString(),
        )

        // +1L (+1000ml) -> 1500 ml
        sendWaterDelta(1000)
        assertEquals(1500, store.loadSettings().dailyWaterMlByDate[today])

        // -250ml undo -> 1250 ml
        sendWaterDelta(-250)
        assertEquals(1250, store.loadSettings().dailyWaterMlByDate[today])

        // Hostile / unwhitelisted deltas are strictly ignored
        sendWaterDelta(999_999)
        sendWaterDelta(-50_000)
        sendWaterDelta(0)
        sendWaterDelta(123)
        assertEquals(1250, store.loadSettings().dailyWaterMlByDate[today])

        // Repeated +1L past 10,000 ml safely clamps at 10,000 ml
        repeat(12) { sendWaterDelta(1000) }
        assertEquals(10_000, store.loadSettings().dailyWaterMlByDate[today])
        val cappedView = inflateWaterView()
        assertEquals(
            "10,000 / 3,000 ml",
            cappedView.findViewById<TextView>(R.id.water_amount_text).text.toString(),
        )
        assertEquals(
            "Goal hit!",
            cappedView.findViewById<TextView>(R.id.water_remaining_text).text.toString(),
        )
        assertEquals(100, cappedView.findViewById<ProgressBar>(R.id.water_progress).progress)

        // Reset to 0 ml and verify a live IronPulseViewModel picks up widget +500ml via StoreSyncBus
        // as well as direct on-disk edits via reloadExternalChanges()
        store.saveSettings(
            AppSettings(
                hasCompletedOnboarding = true,
                hasSeenFeatureGuide = true,
                waterGoalMl = 3000,
                dailyWaterMlByDate = emptyMap(),
                biometricsAutoSyncEnabled = false,
            ),
        )
        val vmStore = ViewModelStore()
        try {
            val vm = ViewModelProvider(
                vmStore,
                ViewModelProvider.AndroidViewModelFactory.getInstance(app),
            )[IronPulseViewModel::class.java]
            assertEquals(0, vm.todayWaterMl())

            sendWaterDelta(500)
            ShadowLooper.idleMainLooper()
            assertEquals(500, vm.todayWaterMl())

            // Direct LocalStore write without StoreSyncBus is synced via reloadExternalChanges()
            store.addWaterMlAtomic(250, today)
            vm.reloadExternalChanges()
            assertEquals(750, vm.todayWaterMl())
        } finally {
            vmStore.clear()
        }
    }

    // 2. Macros & Workout Today Widget: logged meal macros, Planned -> Done Today -> Live priority & Biometrics strip
    @Test
    fun macrosWorkoutWidget_rendersMacros_andWorkoutDoneTodayPriority() {
        val store = LocalStore(app)
        val todayDate = LocalDate.now()
        val today = todayDate.toString()
        val todayNoonMs = todayDate.atTime(12, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        store.saveSettings(
            AppSettings(
                customCalorieTarget = 2500,
                useWearableActivityInTdee = false,
                biometricsAutoSyncEnabled = false,
            ),
        )
        store.saveNutritionLogs(
            listOf(
                NutritionLogEntry(
                    id = "meal-1",
                    dateKey = today,
                    mealSlot = "lunch",
                    name = "Grilled Chicken & Rice",
                    calories = 640,
                    proteinGrams = 52.0,
                    carbsGrams = 68.0,
                    fatGrams = 16.0,
                    source = "barcode",
                    loggedAtEpochMs = todayNoonMs,
                ),
            ),
        )
        store.saveActivePlan(
            WorkoutPlan(
                id = "plan-1",
                name = "Upper / Lower",
                goal = "muscle_building",
                splitType = "upper_lower",
                daysPerWeek = 4,
                trainingDays = listOf(ProgressiveOverloadEngine.dayKeyOf(todayDate)),
                routines = listOf(
                    WorkoutRoutine(
                        id = "routine-today",
                        name = "Upper Power",
                        dayOfWeek = ProgressiveOverloadEngine.dayKeyOf(todayDate),
                        exercises = listOf(
                            RoutineExercise(
                                exerciseId = "bench_press",
                                exerciseName = "Bench Press",
                                targetSets = 4,
                                targetReps = "6-8",
                            ),
                        ),
                    ),
                ),
            ),
        )

        // Case A: no workout completed today, active plan exists -> shows next planned workout + accurate macros
        val plannedData = WidgetDataBuilder.buildMacrosWorkoutWidgetData(store, today = todayDate)
        val plannedView = MacrosWorkoutWidgetProvider.buildRemoteViews(app, plannedData)
            .apply(app, FrameLayout(app))

        assertEquals(
            "640 / 2,500 kcal",
            plannedView.findViewById<TextView>(R.id.macros_calories_text).text.toString(),
        )
        assertEquals(
            "1,860 left",
            plannedView.findViewById<TextView>(R.id.macros_calories_delta).text.toString(),
        )
        assertEquals(
            "52g P",
            plannedView.findViewById<TextView>(R.id.macros_protein_chip).text.toString(),
        )
        assertEquals(
            "68g C",
            plannedView.findViewById<TextView>(R.id.macros_carbs_chip).text.toString(),
        )
        assertEquals(
            "16g F",
            plannedView.findViewById<TextView>(R.id.macros_fat_chip).text.toString(),
        )
        assertEquals(WorkoutBadgeState.PLANNED, plannedData.workoutBadgeState)
        assertEquals(
            "Next Up: Upper Power",
            plannedView.findViewById<TextView>(R.id.macros_workout_badge).text.toString(),
        )

        // Case B: completed workout today in workout_history.json -> shows "Done Today" + name + set count
        store.saveHistory(
            listOf(
                CompletedWorkout(
                    id = "wk-today",
                    routineId = "routine-today",
                    name = "Pull Hypertrophy",
                    startedAtEpochMs = todayNoonMs - 3_600_000L,
                    finishedAtEpochMs = todayNoonMs,
                    durationSeconds = 3600,
                    totalVolume = 9200.0,
                    completedSets = 16,
                    prCount = 2,
                ),
            ),
        )
        val doneData = WidgetDataBuilder.buildMacrosWorkoutWidgetData(store, today = todayDate)
        val doneView = MacrosWorkoutWidgetProvider.buildRemoteViews(app, doneData)
            .apply(app, FrameLayout(app))

        assertEquals(WorkoutBadgeState.DONE_TODAY, doneData.workoutBadgeState)
        val doneBadge = doneView.findViewById<TextView>(R.id.macros_workout_badge).text.toString()
        assertTrue(doneBadge.contains("Done Today"))
        assertTrue(doneBadge.contains("Pull Hypertrophy"))
        assertTrue(doneBadge.contains("16 sets"))

        // Case C: active live workout takes top priority over completed & planned workouts
        try {
            ActiveWorkoutWidgetCache.update(ActiveWorkoutBadge(true, "Push Day", 6))
            val liveData = WidgetDataBuilder.buildMacrosWorkoutWidgetData(store, today = todayDate)
            val liveView = MacrosWorkoutWidgetProvider.buildRemoteViews(app, liveData)
                .apply(app, FrameLayout(app))

            assertEquals(WorkoutBadgeState.LIVE, liveData.workoutBadgeState)
            val liveBadge = liveView.findViewById<TextView>(R.id.macros_workout_badge).text.toString()
            assertTrue(liveBadge.contains("Live"))
            assertTrue(liveBadge.contains("Push Day"))
            assertTrue(liveBadge.contains("6 sets"))
        } finally {
            ActiveWorkoutWidgetCache.update(null)
        }

        // Biometrics strip renders today's steps and live heart rate
        val snap = FitbitAirSnapshot(
            dateStr = today,
            steps = 8420,
            liveHeartRate = 74,
            syncedAtEpochMs = todayNoonMs,
        )
        store.saveFitbitSnapshot(snap)
        store.saveBiometricHistory(listOf(snap))

        val withBioData = WidgetDataBuilder.buildMacrosWorkoutWidgetData(store, today = todayDate)
        val withBioView = MacrosWorkoutWidgetProvider.buildRemoteViews(app, withBioData)
            .apply(app, FrameLayout(app))
        val stripText = withBioView.findViewById<TextView>(R.id.macros_biometrics_strip).text.toString()
        assertTrue(stripText.contains("8,420 steps"))
        assertTrue(stripText.contains("74 bpm"))

        // Refresh action broadcast completes safely
        MacrosWorkoutWidgetProvider().onReceive(
            app,
            Intent(app, MacrosWorkoutWidgetProvider::class.java).apply {
                action = MacrosWorkoutWidgetProvider.ACTION_REFRESH_MACROS
            },
        )
    }

    // 3. Daily Reminders & Habits Widget: seeded rows, atomic toggle, invalid ID hardening, >6 overflow & next-day reset
    @Test
    fun habitsWidget_rendersRows_togglesAtomic_handlesOverflow_andResetsNextDay() {
        val store = LocalStore(app)
        val today = LocalDate.now().toString()
        val provider = HabitsWidgetProvider()

        fun inflateHabitsView(date: LocalDate = LocalDate.now()): View {
            val data = WidgetDataBuilder.buildHabitsWidgetData(store, today = date)
            return HabitsWidgetProvider.buildRemoteViews(app, data).apply(app, FrameLayout(app))
        }

        // Default 5 seeded habits render as 0 / 5
        val initialView = inflateHabitsView()
        assertEquals(
            "0 / 5 done",
            initialView.findViewById<TextView>(R.id.habits_counter).text.toString(),
        )
        assertEquals(View.GONE, initialView.findViewById<View>(R.id.habits_empty_text).visibility)
        assertEquals(View.GONE, initialView.findViewById<View>(R.id.habits_overflow_text).visibility)
        assertEquals(View.VISIBLE, initialView.findViewById<View>(R.id.habit_row_0).visibility)
        assertEquals(View.VISIBLE, initialView.findViewById<View>(R.id.habit_row_4).visibility)
        assertEquals(View.GONE, initialView.findViewById<View>(R.id.habit_row_5).visibility)
        assertEquals("☐", initialView.findViewById<TextView>(R.id.habit_check_0).text.toString())

        val firstHabitId = store.loadDailyReminders().sortedBy { it.sortOrder }.first().id

        // Toggle first habit via broadcast -> persisted and widget shows 1 / 5
        provider.onReceive(
            app,
            Intent(app, HabitsWidgetProvider::class.java).apply {
                action = HabitsWidgetProvider.ACTION_TOGGLE_HABIT
                putExtra(HabitsWidgetProvider.EXTRA_HABIT_ID, firstHabitId)
            },
        )
        assertTrue(store.loadDailyReminders().first { it.id == firstHabitId }.isCompletedOn(today))

        val toggledView = inflateHabitsView()
        assertEquals(
            "1 / 5 done",
            toggledView.findViewById<TextView>(R.id.habits_counter).text.toString(),
        )
        assertEquals("☑", toggledView.findViewById<TextView>(R.id.habit_check_0).text.toString())

        // Invalid / blank habit IDs are safely ignored with zero crash and unchanged count
        provider.onReceive(
            app,
            Intent(app, HabitsWidgetProvider::class.java).apply {
                action = HabitsWidgetProvider.ACTION_TOGGLE_HABIT
                putExtra(HabitsWidgetProvider.EXTRA_HABIT_ID, "non_existent_habit_999")
            },
        )
        provider.onReceive(
            app,
            Intent(app, HabitsWidgetProvider::class.java).apply {
                action = HabitsWidgetProvider.ACTION_TOGGLE_HABIT
                putExtra(HabitsWidgetProvider.EXTRA_HABIT_ID, "   ")
            },
        )
        val afterInvalidData = WidgetDataBuilder.buildHabitsWidgetData(store)
        assertEquals(1, afterInvalidData.completedCount)
        assertEquals(5, afterInvalidData.totalEnabledCount)

        // 8 enabled reminders -> 6 visible rows + "+2 more in app" overflow indicator
        val eightReminders = (1..8).map { idx ->
            CustomDailyReminder(
                id = "habit_$idx",
                title = "Habit #$idx",
                emoji = "✅",
                enabled = true,
                sortOrder = idx - 1,
                completedDates = if (idx <= 2) listOf(today) else emptyList(),
            )
        }
        store.saveDailyReminders(eightReminders)

        val overflowView = inflateHabitsView()
        assertEquals(
            "2 / 8 done",
            overflowView.findViewById<TextView>(R.id.habits_counter).text.toString(),
        )
        val rowIds = intArrayOf(
            R.id.habit_row_0,
            R.id.habit_row_1,
            R.id.habit_row_2,
            R.id.habit_row_3,
            R.id.habit_row_4,
            R.id.habit_row_5,
        )
        for (rowId in rowIds) {
            assertEquals(View.VISIBLE, overflowView.findViewById<View>(rowId).visibility)
        }
        val overflowText = overflowView.findViewById<TextView>(R.id.habits_overflow_text)
        assertEquals(View.VISIBLE, overflowText.visibility)
        assertEquals("+2 more in app", overflowText.text.toString())

        // Tomorrow's date resets all completion checkboxes to 0 / 8
        val tomorrow = LocalDate.now().plusDays(1)
        val tomorrowData = WidgetDataBuilder.buildHabitsWidgetData(store, today = tomorrow)
        assertEquals(0, tomorrowData.completedCount)
        assertEquals(8, tomorrowData.totalEnabledCount)
        assertEquals("0 / 8 done", tomorrowData.counterText)
        assertTrue(tomorrowData.visibleRows.all { !it.completedToday })

        val tomorrowView = inflateHabitsView(tomorrow)
        assertEquals(
            "0 / 8 done",
            tomorrowView.findViewById<TextView>(R.id.habits_counter).text.toString(),
        )
        assertEquals("☐", tomorrowView.findViewById<TextView>(R.id.habit_check_0).text.toString())
    }

    // 4. Watch & Fitbit Air Biometrics Widget: empty graceful prompt, populated metrics & safe sync broadcast
    @Test
    fun biometricsWidget_rendersMetrics_andHandlesEmptyAndSyncSafely() {
        val store = LocalStore(app)
        store.saveSettings(
            AppSettings(
                dailyStepGoal = 10_000,
                healthConnectEnabled = false,
                fitbitMcpEnabled = false,
                biometricsAutoSyncEnabled = false,
            ),
        )

        // Empty store -> graceful prompt & placeholder dashes, zero crash
        val emptyData = WidgetDataBuilder.buildBiometricsWidgetData(store)
        val emptyView = BiometricsWidgetProvider.buildRemoteViews(app, emptyData)
            .apply(app, FrameLayout(app))

        assertEquals(
            "Tap Sync to connect",
            emptyView.findViewById<TextView>(R.id.biometrics_source_status).text.toString(),
        )
        assertEquals(
            "👟 0 / 10,000 steps",
            emptyView.findViewById<TextView>(R.id.biometrics_steps_text).text.toString(),
        )
        assertEquals("—", emptyView.findViewById<TextView>(R.id.biometrics_hr_value).text.toString())
        assertEquals("—", emptyView.findViewById<TextView>(R.id.biometrics_kcal_value).text.toString())
        assertEquals("—", emptyView.findViewById<TextView>(R.id.biometrics_sleep_value).text.toString())
        assertEquals("—", emptyView.findViewById<TextView>(R.id.biometrics_readiness_value).text.toString())
        assertEquals("↻ Sync", emptyView.findViewById<TextView>(R.id.btn_biometrics_sync).text.toString())

        // Populated Watch + Fitbit Air snapshot renders every metric cleanly
        val nowMs = System.currentTimeMillis()
        val populatedSnapshot = FitbitAirSnapshot(
            dateStr = LocalDate.now().toString(),
            steps = 9250,
            liveHeartRate = 71,
            activeCaloriesBurned = 510,
            sleepHours = 7.6,
            readinessScore = 88,
            sourceLabel = "Wear OS + Health Connect",
            syncedAtEpochMs = nowMs,
        )
        store.saveFitbitSnapshot(populatedSnapshot)
        store.saveBiometricHistory(listOf(populatedSnapshot))

        val populatedData = WidgetDataBuilder.buildBiometricsWidgetData(
            store = store,
            nowEpochMs = nowMs,
        )
        val populatedView = BiometricsWidgetProvider.buildRemoteViews(app, populatedData)
            .apply(app, FrameLayout(app))

        assertTrue(
            populatedView.findViewById<TextView>(R.id.biometrics_source_status)
                .text.toString().contains("Wear OS + Health Connect"),
        )
        assertEquals(
            "👟 9,250 / 10,000 steps",
            populatedView.findViewById<TextView>(R.id.biometrics_steps_text).text.toString(),
        )
        assertEquals(
            "93%",
            populatedView.findViewById<TextView>(R.id.biometrics_steps_pct).text.toString(),
        )
        assertEquals(
            "71 bpm",
            populatedView.findViewById<TextView>(R.id.biometrics_hr_value).text.toString(),
        )
        assertEquals(
            "510 kcal",
            populatedView.findViewById<TextView>(R.id.biometrics_kcal_value).text.toString(),
        )
        assertEquals(
            "7.6h",
            populatedView.findViewById<TextView>(R.id.biometrics_sleep_value).text.toString(),
        )
        assertEquals(
            "88",
            populatedView.findViewById<TextView>(R.id.biometrics_readiness_value).text.toString(),
        )

        // Syncing indicator state & ACTION_SYNC_BIOMETRICS broadcast run safely without crashing
        val syncingData = WidgetDataBuilder.buildBiometricsWidgetData(
            store = store,
            nowEpochMs = nowMs,
            isSyncing = true,
        )
        val syncingView = BiometricsWidgetProvider.buildRemoteViews(app, syncingData)
            .apply(app, FrameLayout(app))
        assertEquals(
            "Syncing…",
            syncingView.findViewById<TextView>(R.id.biometrics_source_status).text.toString(),
        )
        assertEquals(
            "Syncing…",
            syncingView.findViewById<TextView>(R.id.btn_biometrics_sync).text.toString(),
        )

        BiometricsWidgetProvider().onReceive(
            app,
            Intent(app, BiometricsWidgetProvider::class.java).apply {
                action = BiometricsWidgetProvider.ACTION_SYNC_BIOMETRICS
            },
        )
    }

    // 5. CustomReminderReceiver: idempotent Mark Done, skip already-completed notification & rollover broadcasts
    @Test
    fun customReminderReceiver_markDone_andRolloverBroadcasts_neverCrash() {
        val store = LocalStore(app)
        val today = LocalDate.now().toString()
        val receiver = CustomReminderReceiver()
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)

        val doneTarget = CustomDailyReminder(
            id = "rem_creatine",
            title = "Creatine 5g",
            emoji = "⚡",
            enabled = true,
            notifyEnabled = true,
            notifyHour = 9,
            notifyMinute = 0,
            sortOrder = 0,
        )
        val pendingNotify = CustomDailyReminder(
            id = "rem_electrolytes",
            title = "Electrolytes",
            emoji = "💧",
            enabled = true,
            notifyEnabled = true,
            notifyHour = 14,
            notifyMinute = 30,
            sortOrder = 1,
        )
        store.saveDailyReminders(listOf(doneTarget, pendingNotify))

        // Dispatch ACTION_MARK_REMINDER_DONE twice -> persisted and strictly idempotent
        val markDoneIntent = Intent(app, CustomReminderReceiver::class.java).apply {
            action = CustomReminderReceiver.ACTION_MARK_REMINDER_DONE
            putExtra(CustomReminderReceiver.EXTRA_REMINDER_ID, doneTarget.id)
        }
        receiver.onReceive(app, markDoneIntent)
        receiver.onReceive(app, markDoneIntent)

        val afterMarkDone = store.loadDailyReminders().first { it.id == doneTarget.id }
        assertTrue(afterMarkDone.isCompletedOn(today))
        assertEquals(1, afterMarkDone.completedDates.count { it == today })

        // Dispatch ACTION_CUSTOM_REMINDER for already-completed reminder -> skipped cleanly (no notification)
        receiver.onReceive(
            app,
            Intent(app, CustomReminderReceiver::class.java).apply {
                action = CustomReminderReceiver.ACTION_CUSTOM_REMINDER
                putExtra(CustomReminderReceiver.EXTRA_REMINDER_ID, doneTarget.id)
            },
        )
        assertNull(shadowNm.getNotification(CustomReminderScheduler.requestCodeFor(doneTarget.id)))

        // Dispatch ACTION_CUSTOM_REMINDER for uncompleted reminder -> posts notification, then Mark Done cancels it
        receiver.onReceive(
            app,
            Intent(app, CustomReminderReceiver::class.java).apply {
                action = CustomReminderReceiver.ACTION_CUSTOM_REMINDER
                putExtra(CustomReminderReceiver.EXTRA_REMINDER_ID, pendingNotify.id)
            },
        )
        val pendingNotifId = CustomReminderScheduler.requestCodeFor(pendingNotify.id)
        assertNotNull(shadowNm.getNotification(pendingNotifId))

        receiver.onReceive(
            app,
            Intent(app, CustomReminderReceiver::class.java).apply {
                action = CustomReminderReceiver.ACTION_MARK_REMINDER_DONE
                putExtra(CustomReminderReceiver.EXTRA_REMINDER_ID, pendingNotify.id)
            },
        )
        assertTrue(store.loadDailyReminders().first { it.id == pendingNotify.id }.isCompletedOn(today))
        assertNull(shadowNm.getNotification(pendingNotifId))

        // Midnight rollover, clock change & boot broadcasts + scheduler APIs never crash
        listOf(
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
        ).forEach { action ->
            receiver.onReceive(app, Intent(action))
        }

        CustomReminderScheduler.schedule(app, pendingNotify)
        CustomReminderScheduler.cancel(app, pendingNotify.id)
        CustomReminderScheduler.rescheduleAll(app, store.loadDailyReminders())
        assertFalse(store.loadDailyReminders().isEmpty())
    }

    // 6. MainActivity deep links from home-screen widgets open Widgets Studio and Barcode Scanner
    @Test
    fun mainActivity_deepLinksFromWidgets_openWidgetsStudioAndBarcodeScanner() {
        preSaveCompletedOnboardingSettings()

        val studioIntent = IronPulseDeepLinks.createMainIntent(
            app,
            IronPulseDeepLinks.DEST_WIDGETS_STUDIO,
        )
        ActivityScenario.launch<MainActivity>(studioIntent).use {
            waitUntilCondition {
                runCatching {
                    composeRule.onNodeWithTag("widgets_studio_screen").assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }
            composeRule.onNodeWithTag("widgets_studio_screen").assertIsDisplayed()
        }

        resetAndroidViewModelFactorySingleton()

        val scannerIntent = IronPulseDeepLinks.createMainIntent(
            app,
            IronPulseDeepLinks.DEST_BARCODE_SCANNER,
        )
        ActivityScenario.launch<MainActivity>(scannerIntent).use {
            waitUntilCondition {
                runCatching {
                    composeRule.onNodeWithTag("barcode_dialog").assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }
            composeRule.onNodeWithTag("barcode_dialog").assertIsDisplayed()
        }
    }
}
