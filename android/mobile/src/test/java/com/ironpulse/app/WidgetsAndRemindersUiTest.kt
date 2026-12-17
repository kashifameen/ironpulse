package com.ironpulse.app

import android.Manifest
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.data.ActiveWorkoutWidgetCache
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.ui.screens.HomeScreen
import com.ironpulse.app.ui.screens.MealsScreen
import com.ironpulse.app.ui.screens.WidgetsAndRemindersScreen
import com.ironpulse.app.ui.theme.IronPulseTheme
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.FitbitAirSnapshot
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetsAndRemindersUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application
    private val viewModelStores = mutableListOf<ViewModelStore>()

    @Before
    fun setUp() {
        resetAndroidViewModelFactorySingleton()
        ActiveWorkoutWidgetCache.update(null)
        ShadowToast.reset()
        app = ApplicationProvider.getApplicationContext()
        clearLocalStore()
        composeRule.mainClock.autoAdvance = false
        val shadowApp = Shadows.shadowOf(app)
        shadowApp.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowApp.denyPermissions(Manifest.permission.CAMERA)
    }

    @After
    fun tearDown() {
        viewModelStores.forEach { runCatching { it.clear() } }
        viewModelStores.clear()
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

    private fun createViewModel(): IronPulseViewModel {
        val vmStore = ViewModelStore()
        viewModelStores += vmStore
        return ViewModelProvider(
            vmStore,
            ViewModelProvider.AndroidViewModelFactory.getInstance(app),
        )[IronPulseViewModel::class.java]
    }

    private fun pumpFrames(frames: Int = 3, stepMs: Long = 32L) {
        ShadowLooper.idleMainLooper()
        repeat(frames) {
            composeRule.mainClock.advanceTimeBy(stepMs)
            ShadowLooper.idleMainLooper()
        }
        composeRule.waitForIdle()
    }

    private fun SemanticsNodeInteraction.safeScrollTo(): SemanticsNodeInteraction {
        val prev = composeRule.mainClock.autoAdvance
        composeRule.mainClock.autoAdvance = true
        return try {
            this.performScrollTo()
        } finally {
            composeRule.mainClock.autoAdvance = prev
        }
    }

    private fun SemanticsNodeInteraction.safeScrollToKey(key: Any): SemanticsNodeInteraction {
        val prev = composeRule.mainClock.autoAdvance
        composeRule.mainClock.autoAdvance = true
        return try {
            this.performScrollToKey(key)
        } finally {
            composeRule.mainClock.autoAdvance = prev
        }
    }

    private fun withComponentActivity(
        content: @Composable () -> Unit,
        block: (ActivityScenario<ComponentActivity>) -> Unit,
    ) {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    IronPulseTheme {
                        content()
                    }
                }
            }
            pumpFrames(4)
            block(scenario)
        }
    }

    // 1. Widgets Studio renders all 4 widget cards and every pin button triggers pin/fallback cleanly
    @Test
    fun widgetsStudio_showsAllFourWidgetCards_andPinButtonsWorkWithoutCrashing() {
        preSaveCompletedOnboardingSettings()
        val vm = createViewModel()

        withComponentActivity(
            content = {
                WidgetsAndRemindersScreen(
                    vm = vm,
                    onClose = {},
                )
            },
        ) {
            composeRule.onNodeWithTag("widgets_studio_screen").assertIsDisplayed()

            val widgetCards = listOf(
                Triple("💧 Water Intake Widget", "pin_water_widget_btn", "Water Intake"),
                Triple("🔥 Macros & Workout Today", "pin_macros_widget_btn", "Macros & Workout Today"),
                Triple("🏋 Training Today Widget", "pin_training_widget_btn", "Training Today"),
                Triple("✅ Daily Reminders & Habits", "pin_habits_widget_btn", "Daily Reminders & Habits"),
                Triple("❤️ Watch & Fitbit Air Metrics", "pin_biometrics_widget_btn", "Watch & Fitbit Air Metrics"),
            )

            for ((cardTitle, buttonTag, expectedFeedbackName) in widgetCards) {
                ShadowToast.reset()
                composeRule.onNodeWithText(cardTitle)
                    .safeScrollTo()
                    .assertIsDisplayed()
                composeRule.onNodeWithTag(buttonTag)
                    .safeScrollTo()
                    .assertIsDisplayed()
                    .performClick()
                pumpFrames()

                val toastText = ShadowToast.getTextOfLatestToast()
                assertNotNull("Expected pin feedback toast for $cardTitle", toastText)
                assertTrue(
                    "Expected toast to mention $expectedFeedbackName, got: $toastText",
                    toastText.contains(expectedFeedbackName),
                )
            }

            // Feedback banner is displayed with dismiss button after pinning attempts
            composeRule.onNodeWithContentDescription("Dismiss message")
                .safeScrollTo()
                .assertIsDisplayed()
        }
    }

    // 2. Create, toggle done, reorder, and delete a custom daily reminder
    @Test
    fun widgetsStudio_createToggleReorderDeleteCustomReminder() {
        preSaveCompletedOnboardingSettings()
        val vm = createViewModel()
        val today = LocalDate.now().toString()

        withComponentActivity(
            content = {
                WidgetsAndRemindersScreen(
                    vm = vm,
                    onClose = {},
                )
            },
        ) {
            // Exercise toggling the creator form closed and opening via "+ Create Custom Reminder"
            if (composeRule.onAllNodesWithText("Hide Custom Reminder Form").fetchSemanticsNodes().isNotEmpty()) {
                composeRule.onNodeWithText("Hide Custom Reminder Form")
                    .safeScrollTo()
                    .performClick()
                pumpFrames()
            }
            composeRule.onNodeWithText("+ Create Custom Reminder")
                .safeScrollTo()
                .assertIsDisplayed()
                .performClick()
            pumpFrames()

            // Type "Drink Electrolytes" and save
            composeRule.onNodeWithTag("custom_reminder_title_input")
                .safeScrollTo()
                .assertIsDisplayed()
                .performTextReplacement("Drink Electrolytes")
            pumpFrames()

            composeRule.onNodeWithTag("add_custom_reminder_btn")
                .safeScrollTo()
                .assertIsEnabled()
                .performClick()
            pumpFrames()

            val created = vm.dailyReminders.value.firstOrNull { it.title == "Drink Electrolytes" }
            assertNotNull("Expected Drink Electrolytes to be added", created)
            assertEquals(5, created!!.sortOrder)

            // Verify displayed and toggle it done for today
            composeRule.onNodeWithText("✅ Drink Electrolytes")
                .safeScrollTo()
                .assertIsDisplayed()
                .performClick()
            pumpFrames()

            val toggled = vm.dailyReminders.value.first { it.id == created.id }
            assertTrue("Expected reminder to be marked done for $today", toggled.isCompletedOn(today))

            // Reorder UP from index 5 -> index 4, then DOWN back to index 5
            composeRule.onAllNodesWithContentDescription("Move reminder up")[5]
                .safeScrollTo()
                .performClick()
            pumpFrames()
            assertEquals(4, vm.dailyReminders.value.first { it.id == created.id }.sortOrder)
            assertEquals(
                "Drink Electrolytes",
                vm.dailyReminders.value.sortedBy { it.sortOrder }[4].title,
            )

            composeRule.onAllNodesWithContentDescription("Move reminder down")[4]
                .safeScrollTo()
                .performClick()
            pumpFrames()
            assertEquals(5, vm.dailyReminders.value.first { it.id == created.id }.sortOrder)

            // Delete reminder cleanly from both ViewModel and LocalStore
            composeRule.onAllNodesWithContentDescription("Delete reminder")[5]
                .safeScrollTo()
                .performClick()
            pumpFrames()

            assertTrue(vm.dailyReminders.value.none { it.title == "Drink Electrolytes" })
            assertTrue(LocalStore(app).loadDailyReminders().none { it.title == "Drink Electrolytes" })
            assertTrue(
                composeRule.onAllNodesWithText("✅ Drink Electrolytes")
                    .fetchSemanticsNodes().isEmpty(),
            )
        }
    }

    // 3. Quick Add Preset deduplication + Water Goal (3.5L) & Step Goal (12k) chips
    @Test
    fun widgetsStudio_quickAddPreset_andGoalChipsUpdateSettings() {
        preSaveCompletedOnboardingSettings()
        val vm = createViewModel()

        withComponentActivity(
            content = {
                WidgetsAndRemindersScreen(
                    vm = vm,
                    onClose = {},
                )
            },
        ) {
            val initialCount = vm.dailyReminders.value.size

            // Scroll to Quick Add Presets LazyRow and scroll horizontally to "Evening Walk"
            composeRule.onNodeWithText("Quick Add Presets")
                .safeScrollTo()
                .assertIsDisplayed()
            composeRule.onNode(hasScrollToKeyAction())
                .safeScrollTo()
                .safeScrollToKey("evening_walk")
            pumpFrames()

            // First click adds "Evening Walk" once
            composeRule.onNodeWithText("🌙 Evening Walk")
                .assertIsDisplayed()
                .performClick()
            pumpFrames()

            assertEquals(
                1,
                vm.dailyReminders.value.count {
                    it.presetKey == "evening_walk" && it.title == "Evening Walk"
                },
            )
            assertEquals(initialCount + 1, vm.dailyReminders.value.size)

            // Second click on the already-added chip ("✓ 🌙 Evening Walk") does NOT duplicate
            composeRule.onNodeWithText("✓ 🌙 Evening Walk")
                .assertIsDisplayed()
                .performClick()
            pumpFrames()

            assertEquals(1, vm.dailyReminders.value.count { it.presetKey == "evening_walk" })
            assertEquals(initialCount + 1, vm.dailyReminders.value.size)

            // Water Goal chip (3.5L -> 3500 ml)
            composeRule.onNodeWithText("3.5L")
                .safeScrollTo()
                .assertIsDisplayed()
                .performClick()
            pumpFrames()
            assertEquals(3500, vm.settings.value.waterGoalMl)

            // Step Goal chip (12k -> 12000 steps)
            composeRule.onNodeWithText("12k")
                .safeScrollTo()
                .assertIsDisplayed()
                .performClick()
            pumpFrames()
            assertEquals(12_000, vm.settings.value.dailyStepGoal)

            // Verify both updated goals persisted to LocalStore
            val persisted = LocalStore(app).loadSettings()
            assertEquals(3500, persisted.waterGoalMl)
            assertEquals(12_000, persisted.dailyStepGoal)
        }
    }

    // 4. HomeScreen shows unified Watch + Fitbit Air biometrics card & Daily Reminders/Widgets card
    @Test
    fun homeScreen_showsUnifiedWatchFitbitCardAndHabitsCard_andOpensStudio() {
        preSaveCompletedOnboardingSettings()
        val store = LocalStore(app)
        val snapshot = FitbitAirSnapshot(
            dateStr = LocalDate.now().toString(),
            steps = 9400,
            liveHeartRate = 73,
            sleepHours = 7.5,
            readinessScore = 86,
            sourceLabel = "Wear OS + Fitbit Air",
            syncedAtEpochMs = System.currentTimeMillis(),
        )
        store.saveFitbitSnapshot(snapshot)
        store.saveBiometricHistory(listOf(snapshot))

        val vm = createViewModel()
        var studioOpenedCount = 0

        withComponentActivity(
            content = {
                HomeScreen(
                    vm = vm,
                    onStartRoutine = {},
                    onResumeActiveWorkout = {},
                    onStartQuickWorkout = {},
                    onOpenDiscoverPrograms = {},
                    onOpenMeals = {},
                    onOpenBarcodeScanner = {},
                    onOpenWidgetsStudio = { studioOpenedCount++ },
                    onOpenSettings = {},
                )
            },
        ) {
            // Daily Reminders & Widgets card
            composeRule.onNodeWithText("DAILY REMINDERS & WIDGETS")
                .safeScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText("0 / 5 done today")
                .safeScrollTo()
                .assertIsDisplayed()

            // Unified Watch + Fitbit Air biometrics card (Steps, Live HR, Sleep, Readiness)
            composeRule.onNodeWithText("SMART WATCH & FITBIT AIR")
                .safeScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText("Recovery Readiness: 86 / 100")
                .safeScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText("Steps: 9,400 / 10,000")
                .safeScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText("73 bpm")
                .safeScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText(String.format("%.1fh", 7.5))
                .safeScrollTo()
                .assertIsDisplayed()

            // Clicking Widgets button opens Widgets Studio callback
            composeRule.onNodeWithText("Widgets →")
                .safeScrollTo()
                .assertIsDisplayed()
                .performClick()
            pumpFrames()

            assertEquals(1, studioOpenedCount)
        }
    }

    // 5. MealsScreen Hydration card "+1L" button increments today's water by 1000 ml
    @Test
    fun mealsScreen_plus1LWaterButton_incrementsWaterBy1000ml() {
        preSaveCompletedOnboardingSettings()
        val vm = createViewModel()
        assertEquals(0, vm.todayWaterMl())

        withComponentActivity(
            content = {
                MealsScreen(
                    vm = vm,
                    initialSubTab = 0,
                    onOpenScanner = { _, _, _ -> },
                )
            },
        ) {
            composeRule.onNodeWithText("Hydration")
                .safeScrollTo()
                .assertIsDisplayed()
            composeRule.onNodeWithText("+1L")
                .safeScrollTo()
                .assertIsDisplayed()
                .performClick()
            pumpFrames()

            assertEquals(1000, vm.todayWaterMl())
            assertEquals(
                1000,
                LocalStore(app).loadSettings().dailyWaterMlByDate[LocalDate.now().toString()],
            )
            composeRule.onNodeWithText("1000 / ${vm.dailyMacroTargets().waterTargetMl} ml")
                .safeScrollTo()
                .assertIsDisplayed()
        }
    }
}
