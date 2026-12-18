package com.ironpulse.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.ui.components.MeasurementTrendCard
import com.ironpulse.app.ui.screens.ExerciseProgressDialog
import com.ironpulse.app.ui.theme.IronPulseTheme
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.LoggedSet
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TrainingUpgradesUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application
    private val viewModelStores = mutableListOf<ViewModelStore>()

    @Before
    fun setUp() {
        resetFactory()
        app = ApplicationProvider.getApplicationContext()
        app.filesDir?.listFiles()?.forEach { it.deleteRecursively() }
        composeRule.mainClock.autoAdvance = false
        LocalStore(app).saveSettings(
            AppSettings(hasCompletedOnboarding = true, hasSeenFeatureGuide = true, serverUrl = "", useServerBarcodeProxy = false, biometricsAutoSyncEnabled = false),
        )
    }

    @After
    fun tearDown() {
        viewModelStores.forEach { runCatching { it.clear() } }
        viewModelStores.clear()
        app.filesDir?.listFiles()?.forEach { it.deleteRecursively() }
        resetFactory()
    }

    private fun resetFactory() {
        runCatching {
            val field = ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance")
            field.isAccessible = true
            field.set(null, null)
        }
    }

    private fun createViewModel(): IronPulseViewModel {
        val store = ViewModelStore()
        viewModelStores += store
        return ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[IronPulseViewModel::class.java]
    }

    private fun pump(frames: Int = 4) {
        ShadowLooper.idleMainLooper()
        repeat(frames) {
            composeRule.mainClock.advanceTimeBy(32L)
            ShadowLooper.idleMainLooper()
        }
        composeRule.waitForIdle()
    }

    private fun show(content: @Composable () -> Unit, block: () -> Unit) {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { IronPulseTheme { content() } } }
            pump()
            block()
        }
    }

    private fun benchWorkout(day: Int, weight: Double, reps: Int) = CompletedWorkout(
        id = "w$day", name = "Push Day", startedAtEpochMs = 1_760_000_000_000L + day * 86_400_000L,
        finishedAtEpochMs = 1_760_000_000_000L + day * 86_400_000L + 3_600_000L, durationSeconds = 3600,
        totalVolume = weight * reps, completedSets = 1, prCount = 0,
        exercises = listOf(
            ActiveExerciseLog(
                "Barbell_Bench_Press_-_Medium_Grip", "Barbell Bench Press", primaryMuscles = listOf("chest"),
                sets = listOf(LoggedSet(id = "s$day", setNumber = 1, weight = weight, reps = reps, completed = true)),
            ),
        ),
    )

    @Test
    fun exerciseProgressPage_showsTrendBestLiftsAndSessions() {
        LocalStore(app).saveHistory(listOf(benchWorkout(14, 102.5, 5), benchWorkout(7, 100.0, 5), benchWorkout(0, 97.5, 8)))
        val vm = createViewModel()
        var closed = false
        show({
            ExerciseProgressDialog(vm, "Barbell_Bench_Press_-_Medium_Grip", "Barbell Bench Press", onDismiss = { closed = true })
        }) {
            composeRule.onNodeWithTag("exercise_progress_title").assertIsDisplayed()
            composeRule.onNodeWithTag("progress_metric_1").performClick()
            pump()
            composeRule.onNodeWithTag("progress_metric_2").performClick()
            pump()
            composeRule.onNodeWithTag("rep_record_5").assertExists()
            composeRule.onNodeWithTag("rep_record_8").assertExists()
            assertEquals(3, composeRule.onAllNodesWithTag("progress_session").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("exercise_progress_close").performClick()
            pump()
            assertTrue(closed)
        }
    }

    @Test
    fun exerciseProgressPage_withNoHistorySaysSo() {
        val vm = createViewModel()
        show({ ExerciseProgressDialog(vm, "Barbell_Squat", "Barbell Squat", onDismiss = {}) }) {
            composeRule.onNodeWithTag("exercise_progress_empty").assertIsDisplayed()
        }
    }

    @Test
    fun measurementCard_isHiddenUntilSomethingIsLoggedThenShowsTheChange() {
        val logs = listOf(
            BodyMeasurement(id = "a", dateEpochMs = 1_760_000_000_000L, waistCm = 90.0),
            BodyMeasurement(id = "b", dateEpochMs = 1_762_600_000_000L, waistCm = 87.5, armsCm = 38.0),
        )
        show({ MeasurementTrendCard(measurements = listOf(BodyMeasurement(id = "w", dateEpochMs = 1L, bodyWeight = 80.0))) }) {
            composeRule.onNodeWithTag("measurement_trend_card").assertDoesNotExist()
        }
        show({ MeasurementTrendCard(measurements = logs) }) {
            composeRule.onNodeWithTag("measurement_trend_card").assertExists()
            composeRule.onNodeWithText("Waist: 87.5 cm, −2.5 cm since", substring = true).assertExists()
            composeRule.onNodeWithTag("measurement_chip_Arms").performClick()
            pump()
            composeRule.onNodeWithText("Arms: 38.0 cm on", substring = true).assertExists()
        }
    }

}
