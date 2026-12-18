package com.ironpulse.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.data.HealthConnectSyncManager
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.ui.screens.SettingsScreen
import com.ironpulse.app.ui.theme.IronPulseTheme
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.FoodSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** "Allow everything in Health Connect": what is asked for, what is reported as still off, what gets switched on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class HealthConnectAllowAllTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application
    private val viewModelStores = mutableListOf<ViewModelStore>()

    private val everything = HealthConnectSyncManager.REQUESTED_PERMISSIONS
    private val readsOnly = HealthConnectSyncManager.REQUIRED_READ_PERMISSIONS

    @Before
    fun setUp() {
        resetFactory()
        app = ApplicationProvider.getApplicationContext()
        app.filesDir?.listFiles()?.forEach { it.deleteRecursively() }
        composeRule.mainClock.autoAdvance = false
        LocalStore(app).saveSettings(
            AppSettings(
                hasCompletedOnboarding = true, hasSeenFeatureGuide = true, serverUrl = "", useServerBarcodeProxy = false,
                biometricsAutoSyncEnabled = false, exportWorkoutsToHealthConnect = false, writeFoodToHealthConnect = false,
                foodSource = FoodSource.IRONPULSE,
            ),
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

    /** Runs queued main-thread work until [done], since the result is finished on a background thread. */
    private fun settle(vm: IronPulseViewModel? = null, done: () -> Boolean = { vm?.healthConnectMissing?.value != null }) {
        val deadline = System.currentTimeMillis() + 5_000
        do {
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        } while (vm != null && !done() && System.currentTimeMillis() < deadline)
        repeat(3) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
        ShadowLooper.idleMainLooper()
        vm?.flushWrites()
    }

    @Test
    fun oneRequestCoversEveryReadAndWriteTheAppUses() {
        val wanted = HealthConnectSyncManager.requestedPermissions(app)
        assertTrue(wanted.containsAll(HealthConnectSyncManager.REQUIRED_READ_PERMISSIONS))
        assertTrue(wanted.containsAll(HealthConnectSyncManager.WRITE_PERMISSIONS))
        assertTrue(wanted.containsAll(HealthConnectSyncManager.FOOD_WRITE_PERMISSIONS))
        // Background reading is only asked for where the phone's Health Connect has it.
        assertTrue((wanted - everything).all { it == HealthConnectSyncManager.BACKGROUND_READ_PERMISSION })
    }

    @Test
    fun stillOffListNamesPermissionsInPlainWords() {
        assertTrue(HealthConnectSyncManager.missingLabels(everything, everything).isEmpty())

        val granted = everything - setOf(
            "android.permission.health.READ_SLEEP",
            "android.permission.health.WRITE_NUTRITION",
            "android.permission.health.READ_WEIGHT",
        )
        assertEquals(listOf("Sleep", "Weight", "Food (write)"), HealthConnectSyncManager.missingLabels(granted, everything))

        val withBackground = everything + HealthConnectSyncManager.BACKGROUND_READ_PERMISSION
        assertEquals(listOf("Background reading"), HealthConnectSyncManager.missingLabels(everything, withBackground))
        assertEquals("Heart rate variability", HealthConnectSyncManager.permissionLabel("android.permission.health.READ_HEART_RATE_VARIABILITY"))
        assertEquals("Read skin temperature", HealthConnectSyncManager.permissionLabel("android.permission.health.READ_SKIN_TEMPERATURE"))
    }

    @Test
    fun allowEverythingSwitchesOnWorkoutAndFoodSending() {
        val vm = createViewModel()
        vm.beginHealthConnectAllowAll()
        vm.onHealthConnectPermissionsResult(everything, enableAll = true)
        settle(vm)

        val s = vm.settings.value
        assertTrue(s.exportWorkoutsToHealthConnect)
        assertTrue(s.writeFoodToHealthConnect)
        assertTrue(s.healthConnectEnabled)
        assertEquals(FoodSource.IRONPULSE, s.foodSource) // where food is logged is the user's choice
        assertEquals(emptyList<String>(), vm.healthConnectMissing.value)
    }

    @Test
    fun allowEverythingOnlySwitchesOnWhatWasActuallyAllowed() {
        val vm = createViewModel()
        vm.beginHealthConnectAllowAll()
        vm.onHealthConnectPermissionsResult(readsOnly, enableAll = true)
        settle(vm)

        val s = vm.settings.value
        assertTrue(s.healthConnectEnabled)
        assertFalse(s.exportWorkoutsToHealthConnect)
        assertFalse(s.writeFoodToHealthConnect)
        assertEquals(
            listOf("Workouts (write)", "Active calories (write)", "Food (write)", "Water (write)"),
            vm.healthConnectMissing.value,
        )
    }

    @Test
    fun aPlainPermissionCheckLeavesSwitchesTheUserTurnedOff() {
        val vm = createViewModel()
        vm.onHealthConnectPermissionsResult(everything) // e.g. from the "send food" switch, not the Allow everything button
        settle(vm)
        assertFalse(vm.settings.value.exportWorkoutsToHealthConnect)
        assertFalse(vm.settings.value.writeFoodToHealthConnect)
    }

    @Test
    fun aSwitchTurnedOffAfterAllowEverythingStaysOff() {
        val vm = createViewModel()
        vm.beginHealthConnectAllowAll()
        vm.onHealthConnectPermissionsResult(everything, enableAll = true)
        settle(vm)
        vm.setWriteFoodToHealthConnect(false)

        // Coming back from Health Connect's page reports the same permissions again.
        vm.onHealthConnectPermissionsResult(everything, enableAll = true)
        settle(vm)
        assertFalse(vm.settings.value.writeFoodToHealthConnect)
    }

    @Test
    fun settingsShowsTheAllowEverythingButtonAndWhatIsStillOff() {
        val vm = createViewModel()
        // The test runtime has no Health Connect; show the screen as it is on a phone that does.
        settle()
        val availability = IronPulseViewModel::class.java.getDeclaredField("_healthConnectAvailability")
        availability.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (availability.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<com.ironpulse.app.data.HealthConnectAvailability>).value =
            com.ironpulse.app.data.HealthConnectAvailability.AVAILABLE
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { IronPulseTheme { SettingsScreen(vm) } } }
            fun pump() {
                ShadowLooper.idleMainLooper()
                repeat(4) {
                    composeRule.mainClock.advanceTimeBy(32L)
                    ShadowLooper.idleMainLooper()
                }
                composeRule.waitForIdle()
            }
            pump()
            composeRule.onNodeWithTag("hc_allow_all_btn").assertExists().assertTextContains("Allow everything in Health Connect")
            composeRule.onNodeWithTag("open_hc_permissions_btn").assertExists()

            vm.onHealthConnectPermissionsResult(everything - "android.permission.health.READ_SLEEP", enableAll = true)
            settle(vm)
            pump()
            composeRule.onNodeWithTag("hc_missing_text").assertTextContains("Still off: Sleep", substring = true)

            vm.onHealthConnectPermissionsResult(everything, enableAll = true)
            settle(vm) { vm.healthConnectMissing.value?.isEmpty() == true }
            pump()
            composeRule.onNodeWithTag("hc_missing_text").assertTextContains("Everything is allowed", substring = true)
            composeRule.onNodeWithTag("hc_allow_all_btn").assertTextContains("Everything allowed", substring = true)
        }
    }
}
