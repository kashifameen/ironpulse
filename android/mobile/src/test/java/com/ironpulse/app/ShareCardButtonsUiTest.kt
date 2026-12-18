package com.ironpulse.app

import android.app.Application
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.data.ActiveWorkoutWidgetCache
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.ui.screens.HistoryScreen
import com.ironpulse.app.ui.screens.WorkoutScreen
import com.ironpulse.app.ui.theme.IronPulseTheme
import com.ironpulse.shared.ActiveExerciseLog
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.LoggedSet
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShareCardButtonsUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application
    private val viewModelStores = mutableListOf<ViewModelStore>()

    @Before
    fun setUp() {
        resetViewModelFactory()
        ActiveWorkoutWidgetCache.update(null)
        app = ApplicationProvider.getApplicationContext()
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        File(app.cacheDir, "share_cards").deleteRecursively()
        forgetFileProviderPaths()
        composeRule.mainClock.autoAdvance = false
        LocalStore(app).saveSettings(
            AppSettings(
                hasCompletedOnboarding = true,
                hasSeenFeatureGuide = true,
                serverUrl = "",
                useServerBarcodeProxy = false,
                biometricsAutoSyncEnabled = false,
            ),
        )
    }

    @After
    fun tearDown() {
        viewModelStores.forEach { runCatching { it.clear() } }
        viewModelStores.clear()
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

    /** FileProvider remembers the cache folder of the first test's app; each test gets a new one. */
    private fun forgetFileProviderPaths() {
        val cache = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
        cache.isAccessible = true
        (cache.get(null) as MutableMap<*, *>).clear()
    }

    private fun createViewModel(): IronPulseViewModel {
        val vmStore = ViewModelStore()
        viewModelStores += vmStore
        return ViewModelProvider(vmStore, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[IronPulseViewModel::class.java]
    }

    private fun pumpFrames(frames: Int = 4) {
        ShadowLooper.idleMainLooper()
        repeat(frames) {
            composeRule.mainClock.advanceTimeBy(32L)
            ShadowLooper.idleMainLooper()
        }
        composeRule.waitForIdle()
    }

    private fun SemanticsNodeInteraction.safeScrollTo(): SemanticsNodeInteraction {
        composeRule.mainClock.autoAdvance = true
        return try {
            performScrollTo()
        } finally {
            composeRule.mainClock.autoAdvance = false
        }
    }

    private fun withScreen(content: @Composable () -> Unit, block: () -> Unit) {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { IronPulseTheme { content() } } }
            pumpFrames()
            block()
        }
    }

    /** The card is drawn on a background thread; waits for the share sheet it then opens. */
    private fun awaitShareSheet(): Intent {
        val shadowApp = Shadows.shadowOf(app)
        val deadline = System.currentTimeMillis() + 10_000L
        var started: Intent? = null
        while (started == null && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            started = shadowApp.nextStartedActivity
            if (started == null) Thread.sleep(20L)
        }
        assertNotNull("Tapping Share card should open the share sheet", started)
        return started!!
    }

    private fun assertSharesCard(chooser: Intent, caption: String) {
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("image/png", send.type)
        assertEquals(caption, send.getStringExtra(Intent.EXTRA_TEXT))
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val cards = File(app.cacheDir, "share_cards").listFiles().orEmpty()
        assertEquals(1, cards.size)
        assertTrue(cards.single().length() > 0L)
    }

    private fun completedWorkout() = CompletedWorkout(
        id = "wk1", routineId = "r1", name = "Push Day",
        startedAtEpochMs = System.currentTimeMillis() - 3_600_000L,
        finishedAtEpochMs = System.currentTimeMillis(),
        durationSeconds = 3600, totalVolume = 5000.0, completedSets = 1, prCount = 0,
        exercises = listOf(
            ActiveExerciseLog(
                exerciseId = "bench", exerciseName = "Bench Press",
                sets = listOf(LoggedSet(id = "s1", setNumber = 1, weight = 100.0, reps = 5, completed = true)),
            ),
        ),
    )

    @Test
    fun finishDialog_offersShareCardBesideTheTextRecap() {
        val vm = createViewModel()
        vm.startEmptyWorkout("Push Day")
        vm.finishAndSaveWorkout()
        val finished = vm.lastFinishedSummary.value!!

        withScreen({ WorkoutScreen(vm = vm) }) {
            composeRule.onNodeWithText("Share Recap").assertIsDisplayed()
            Shadows.shadowOf(app).clearNextStartedActivities()
            composeRule.onNodeWithText("Share card").assertIsDisplayed().performClick()
            assertSharesCard(awaitShareSheet(), caption = vm.buildWorkoutShareText(finished))
        }
        vm.flushWrites()
    }

    @Test
    fun historyDetail_offersShareCardAndKeepsTheTextShare() {
        LocalStore(app).saveHistory(listOf(completedWorkout()))
        val vm = createViewModel()

        withScreen({ HistoryScreen(vm = vm, onRepeatWorkout = {}) }) {
            composeRule.onNodeWithText("History (1)").performClick()
            pumpFrames()
            composeRule.onNodeWithText("Push Day").performClick()
            pumpFrames()

            composeRule.onNodeWithText("Share").safeScrollTo().assertIsDisplayed()
            Shadows.shadowOf(app).clearNextStartedActivities()
            composeRule.onNodeWithText("Share card").safeScrollTo().assertIsDisplayed().performClick()
            assertSharesCard(awaitShareSheet(), caption = vm.buildWorkoutShareText(completedWorkout().copy(
                startedAtEpochMs = vm.history.value.single().startedAtEpochMs,
                finishedAtEpochMs = vm.history.value.single().finishedAtEpochMs,
            )))
        }
        vm.flushWrites()
    }
}
