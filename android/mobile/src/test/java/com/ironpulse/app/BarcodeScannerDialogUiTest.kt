package com.ironpulse.app

import android.Manifest
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.OpenFoodFactsClient
import com.ironpulse.app.ui.components.BarcodeScannerDialog
import com.ironpulse.app.ui.screens.HomeScreen
import com.ironpulse.app.ui.screens.MealsScreen
import com.ironpulse.app.ui.theme.IronPulseTheme
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.ScannedFoodProduct
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BarcodeScannerDialogUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: Application
    private var mockWebServer: MockWebServer? = null

    @Before
    fun setUp() {
        resetAndroidViewModelFactorySingleton()
        app = ApplicationProvider.getApplicationContext()
        clearLocalStore()
        // Prevent auto-advance from hanging on the infinite scanning laser animation
        composeRule.mainClock.autoAdvance = false
        val shadowApp = Shadows.shadowOf(app)
        shadowApp.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowApp.denyPermissions(Manifest.permission.CAMERA)
    }

    @After
    fun tearDown() {
        runCatching { mockWebServer?.shutdown() }
        mockWebServer = null
        clearLocalStore()
        resetAndroidViewModelFactorySingleton()
    }

    private fun resetAndroidViewModelFactorySingleton() {
        runCatching {
            val field = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory::class.java
                .getDeclaredField("_instance")
            field.isAccessible = true
            field.set(null, null)
        }
    }

    private fun clearLocalStore() {
        app.filesDir?.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun grantCameraPermission() {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
    }

    private fun denyCameraPermission() {
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.CAMERA)
    }

    private fun preSaveCompletedOnboardingSettings() {
        LocalStore(app).saveSettings(
            AppSettings(
                hasCompletedOnboarding = true,
                hasSeenFeatureGuide = true,
                username = "Tester",
                serverUrl = "",
                useServerBarcodeProxy = false,
            )
        )
    }

    private fun ensureOfflineMockServer(): MockWebServer {
        mockWebServer?.let { return it }
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/cgi/search.pl") ->
                        MockResponse().setResponseCode(200).setBody("""{"products":[]}""")
                    path.contains("/v1/foods/search") ->
                        MockResponse().setResponseCode(200).setBody("""{"foods":[]}""")
                    else ->
                        MockResponse().setResponseCode(404).setBody("""{"status":0}""")
                }
            }
        }
        server.start()
        mockWebServer = server
        return server
    }

    private fun createOfflineViewModel(): IronPulseViewModel {
        preSaveCompletedOnboardingSettings()
        val server = ensureOfflineMockServer()
        val baseUrl = server.url("/").toString().trimEnd('/')
        val fastHttp = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .callTimeout(3, TimeUnit.SECONDS)
            .build()
        val offlineClient = OpenFoodFactsClient(
            client = fastHttp,
            openFoodFactsBaseUrl = baseUrl,
            usdaBaseUrl = baseUrl,
            fatSecretApiBaseUrl = baseUrl,
            fatSecretTokenUrl = "$baseUrl/oauth/token",
            nutritionixBaseUrl = baseUrl,
            edamamBaseUrl = baseUrl,
            upcItemDbBaseUrl = baseUrl,
        )
        val vm = IronPulseViewModel(app)
        val field = IronPulseViewModel::class.java.getDeclaredField("foodClient")
        field.isAccessible = true
        field.set(vm, offlineClient)
        return vm
    }

    private fun pumpFrames(frames: Int = 3, stepMs: Long = 32L) {
        ShadowLooper.idleMainLooper()
        repeat(frames) {
            composeRule.mainClock.advanceTimeBy(stepMs)
            ShadowLooper.idleMainLooper()
        }
        composeRule.waitForIdle()
    }

    /**
     * Temporarily enables Compose's autoAdvance clock during performScrollTo() so Compose 1.7.5's
     * viewport-scroll loop advances layout cleanly. Only call on views where the infinite camera
     * laser animation is NOT currently mounted (non-camera views, permission-denied state, OCR,
     * Search, Vault/Quick, Product Detail, Vault Editor, HomeScreen, MealsScreen).
     */
    private fun SemanticsNodeInteraction.safeScrollTo(): SemanticsNodeInteraction {
        val prev = composeRule.mainClock.autoAdvance
        composeRule.mainClock.autoAdvance = true
        return try {
            this.performScrollTo()
        } finally {
            composeRule.mainClock.autoAdvance = prev
        }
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

    // 1. MainActivity top bar barcode button with CAMERA denied
    @Test
    fun mainActivity_clickingTopBarBarcodeButton_withPermissionDenied_opensDialogWithoutCrashing() {
        preSaveCompletedOnboardingSettings()
        denyCameraPermission()

        ActivityScenario.launch(MainActivity::class.java).use {
            waitUntilCondition {
                runCatching {
                    composeRule.onNodeWithContentDescription("Scan Food Barcode").assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }
            composeRule.onNodeWithContentDescription("Scan Food Barcode")
                .assertIsDisplayed()
                .performClick()
            pumpFrames(4)

            composeRule.onNodeWithTag("barcode_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("permission_placeholder").assertIsDisplayed()
            composeRule.onNodeWithTag("manual_barcode_input").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("Close").performClick()
            pumpFrames()
        }
    }

    // 2. MainActivity top bar barcode button with CAMERA granted (real CameraBarcodePreview)
    @Test
    fun mainActivity_clickingTopBarBarcodeButton_withPermissionGranted_mountsRealCameraPreviewWithoutCrashing() {
        preSaveCompletedOnboardingSettings()
        LocalStore(app).saveCustomBarcodedFoods(
            listOf(
                ScannedFoodProduct(
                    barcode = "5000112637922",
                    name = "MainActivity Smoke Test Oats",
                    brand = "Quaker",
                    servingSizeLabel = "100g",
                    servingGrams = 100.0,
                    caloriesPer100g = 370.0,
                    proteinPer100g = 13.0,
                    carbsPer100g = 60.0,
                    fatPer100g = 7.0,
                    sourceDatabase = "My Vault",
                )
            )
        )
        grantCameraPermission()

        ActivityScenario.launch(MainActivity::class.java).use {
            waitUntilCondition {
                runCatching {
                    composeRule.onNodeWithContentDescription("Scan Food Barcode").assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }
            composeRule.onNodeWithContentDescription("Scan Food Barcode")
                .assertIsDisplayed()
                .performClick()
            pumpFrames(5)
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("barcode_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("permission_placeholder").assertDoesNotExist()
            composeRule.onNodeWithTag("manual_barcode_input")
                .assertIsDisplayed()
                .performTextReplacement("5000112637922")
            pumpFrames()

            composeRule.onNodeWithTag("manual_lookup_btn")
                .assertIsDisplayed()
                .assertIsEnabled()
                .performClick()

            waitUntilCondition {
                composeRule.onAllNodesWithText("MainActivity Smoke Test Oats")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("MainActivity Smoke Test Oats").assertIsDisplayed()
        }
    }

    // 3a. HomeScreen "Scan Barcode" entry point
    @Test
    fun homeScreen_clickingScanBarcodeButton_opensScannerCallback() {
        val vm = createOfflineViewModel()
        var scannerOpenedCount = 0

        withComponentActivity(
            content = {
                HomeScreen(
                    vm = vm,
                    onStartRoutine = {},
                    onResumeActiveWorkout = {},
                    onStartQuickWorkout = {},
                    onOpenDiscoverPrograms = {},
                    onOpenMeals = {},
                    onOpenBarcodeScanner = { scannerOpenedCount++ },
                )
            }
        ) {
            composeRule.onNodeWithText("Scan Barcode")
                .safeScrollTo()
                .assertIsDisplayed()
                .performClick()
            pumpFrames()

            assertEquals(1, scannerOpenedCount)
        }
    }

    // 3b. MealsScreen "Scan Barcode" entry point
    @Test
    fun mealsScreen_clickingScanBarcodeButton_opensScannerCallback() {
        val vm = createOfflineViewModel()
        val openedRequests = mutableListOf<Pair<Int, String>>()

        withComponentActivity(
            content = {
                MealsScreen(
                    vm = vm,
                    initialSubTab = 0,
                    onOpenScanner = { mode, slot, _ -> openedRequests.add(mode to slot) },
                )
            }
        ) {
            composeRule.onNodeWithText("Scan Barcode")
                .safeScrollTo()
                .assertIsDisplayed()
                .performClick()
            pumpFrames()

            // The hero buttons open on the meal for the time of day.
            val slotNow = com.ironpulse.app.data.NutritionEngine.mealSlotForHour(java.time.LocalTime.now().hour)
            assertEquals(listOf(0 to slotNow), openedRequests)

            composeRule.onNodeWithText("Search")
                .safeScrollTo()
                .assertIsDisplayed()
                .performClick()
            pumpFrames()

            assertEquals(listOf(0 to slotNow, 1 to slotNow), openedRequests)
        }
    }

    // 4. Initial mode mapping onto all 4 tabs
    @Test
    fun dialog_initialModeMapping_opensAllFourTabsCorrectly() {
        denyCameraPermission()
        val vm = createOfflineViewModel()
        val initialModeState = mutableIntStateOf(0)
        val mountNonce = mutableIntStateOf(0)

        withComponentActivity(
            content = {
                key(mountNonce.intValue) {
                    BarcodeScannerDialog(
                        vm = vm,
                        initialMode = initialModeState.intValue,
                        onDismiss = {},
                    )
                }
            }
        ) {
            // initialMode = 0 -> Barcode tab
            composeRule.onNodeWithTag("tab_barcode").safeScrollTo().assertIsSelected()
            composeRule.onNodeWithTag("manual_barcode_input").assertIsDisplayed()

            // initialMode = 1 -> Search tab
            composeRule.runOnUiThread {
                initialModeState.intValue = 1
                mountNonce.intValue++
            }
            pumpFrames()
            composeRule.onNodeWithTag("tab_search").safeScrollTo().assertIsSelected()
            composeRule.onNodeWithTag("search_input").assertIsDisplayed()
            composeRule.onNodeWithTag("search_btn").assertIsDisplayed()

            // initialMode = 2 -> Vault / Quick tab
            composeRule.runOnUiThread {
                initialModeState.intValue = 2
                mountNonce.intValue++
            }
            pumpFrames()
            composeRule.onNodeWithTag("tab_vault").safeScrollTo().assertIsSelected()
            composeRule.onNodeWithTag("quick_log_btn").safeScrollTo().assertIsDisplayed()

            // initialMode = 3 -> Label OCR tab
            composeRule.runOnUiThread {
                initialModeState.intValue = 3
                mountNonce.intValue++
            }
            pumpFrames()
            composeRule.onNodeWithTag("tab_ocr").safeScrollTo().assertIsSelected()
            composeRule.onNodeWithTag("ocr_capture_btn").assertIsDisplayed()
        }
    }

    // 5. Rapid tab switching + dismiss & re-open with CAMERA granted and real camera previews
    @Test
    fun dialog_rapidTabSwitchingAndReopen_doesNotCrash() {
        grantCameraPermission()
        val vm = createOfflineViewModel()
        val showDialog = mutableStateOf(true)

        withComponentActivity(
            content = {
                if (showDialog.value) {
                    BarcodeScannerDialog(
                        vm = vm,
                        initialMode = 0,
                        onDismiss = { showDialog.value = false },
                    )
                }
            }
        ) {
            composeRule.onNodeWithTag("barcode_dialog").assertIsDisplayed()

            // Rapidly switch: Barcode -> Label OCR -> Search -> Vault -> Barcode -> OCR -> Barcode
            // (Avoid safeScrollTo while mode == 0 with CAMERA granted in case laser animation is active)
            composeRule.onNodeWithTag("tab_ocr").performClick()
            pumpFrames(2)
            composeRule.onNodeWithTag("tab_search").safeScrollTo().performClick()
            pumpFrames(2)
            composeRule.onNodeWithTag("tab_vault").safeScrollTo().performClick()
            pumpFrames(2)
            composeRule.onNodeWithTag("tab_barcode").safeScrollTo().performClick()
            pumpFrames(2)
            composeRule.onNodeWithTag("tab_ocr").performClick()
            pumpFrames(2)
            composeRule.onNodeWithTag("tab_barcode").safeScrollTo().performClick()
            pumpFrames(2)

            // Dismiss dialog via Close button
            composeRule.onNodeWithContentDescription("Close").assertIsDisplayed().performClick()
            pumpFrames()
            assertFalse(showDialog.value)
            composeRule.onNodeWithTag("barcode_dialog").assertDoesNotExist()

            // Re-open dialog cleanly
            composeRule.runOnUiThread { showDialog.value = true }
            pumpFrames(4)
            composeRule.onNodeWithTag("barcode_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("tab_barcode").assertIsSelected()
            composeRule.onNodeWithTag("manual_barcode_input").assertIsDisplayed()
        }
    }

    // 6. Permission denied placeholder & disabled OCR capture button
    @Test
    fun dialog_permissionDenied_showsPlaceholderAndDisablesOcrCapture() {
        denyCameraPermission()
        val vm = createOfflineViewModel()

        withComponentActivity(
            content = {
                BarcodeScannerDialog(
                    vm = vm,
                    initialMode = 0,
                    onDismiss = {},
                )
            }
        ) {
            composeRule.onNodeWithTag("barcode_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("permission_placeholder").assertIsDisplayed()
            composeRule.onNodeWithText("Camera permission is needed to scan barcodes live.")
                .assertIsDisplayed()
            composeRule.onNodeWithText("Enable Camera").assertIsDisplayed()

            composeRule.onNodeWithTag("tab_ocr").safeScrollTo().performClick()
            pumpFrames()

            composeRule.onNodeWithTag("permission_placeholder").assertIsDisplayed()
            composeRule.onNodeWithText("Camera permission is needed to read nutrition labels via OCR.")
                .assertIsDisplayed()
            composeRule.onNodeWithTag("ocr_capture_btn")
                .assertIsDisplayed()
                .assertIsNotEnabled()
        }
    }

    // 7. Manual barcode validation, Vault lookup (Halal + Nutri-Score + NOVA + micros), and Not-Found recovery
    @Test
    fun dialog_manualBarcodeEntry_validationVaultLookupAndNotFoundRecovery() {
        denyCameraPermission()
        val vm = createOfflineViewModel()
        vm.saveCustomBarcodedFood(
            ScannedFoodProduct(
                barcode = "5000112637922",
                name = "Tesco Smoky Bacon Crisps",
                brand = "Tesco Finest",
                servingSizeLabel = "50g",
                servingGrams = 50.0,
                caloriesPer100g = 520.0,
                proteinPer100g = 6.4,
                carbsPer100g = 54.0,
                fatPer100g = 30.0,
                fiberPer100g = 4.2,
                sugarPer100g = 2.6,
                saturatedFatPer100g = 3.2,
                sodiumMgPer100g = 640.0,
                nutriScore = "D",
                novaGroup = 4,
                ingredientsText = "Potatoes, Sunflower Oil, Pork Seasoning, Salt",
                halalWarning = "Check ingredients: mentions pork",
                sourceDatabase = "My Vault",
            )
        )

        withComponentActivity(
            content = {
                BarcodeScannerDialog(
                    vm = vm,
                    initialMode = 0,
                    onDismiss = {},
                )
            }
        ) {
            // < 6 digits disables Lookup button
            composeRule.onNodeWithTag("manual_lookup_btn").assertIsNotEnabled()
            composeRule.onNodeWithTag("manual_barcode_input").performTextReplacement("12345")
            pumpFrames()
            composeRule.onNodeWithTag("manual_lookup_btn").assertIsNotEnabled()

            // Valid Vault barcode opens Product Detail with brand, badges, Halal warning, macros & micros
            composeRule.onNodeWithTag("manual_barcode_input").performTextReplacement("5000112637922")
            pumpFrames()
            composeRule.onNodeWithTag("manual_lookup_btn").assertIsEnabled().performClick()

            waitUntilCondition {
                composeRule.onAllNodesWithTag("log_food_btn").fetchSemanticsNodes().isNotEmpty()
            }
            pumpFrames()

            composeRule.onNodeWithText("Tesco Smoky Bacon Crisps").assertIsDisplayed()
            composeRule.onNodeWithText("Tesco Finest").assertIsDisplayed()
            composeRule.onNodeWithText("Nutri-Score D").assertIsDisplayed()
            composeRule.onNodeWithText("NOVA 4").assertIsDisplayed()
            composeRule.onNodeWithText("⚠️ Halal Check — Check ingredients: mentions pork")
                .assertIsDisplayed()
            // Scaled to 50g default serving: 260 kcal, 3.2g P, 27.0g C, 15.0g F
            composeRule.onNodeWithText("260").assertIsDisplayed()
            composeRule.onNodeWithText("3.2").assertIsDisplayed()
            composeRule.onNodeWithText("27.0").assertIsDisplayed()
            composeRule.onNodeWithText("15.0").assertIsDisplayed()
            composeRule.onNodeWithText("🥦 Fiber 2.1g", substring = true).assertIsDisplayed()
            composeRule.onNodeWithText("🧂 Sodium 320mg", substring = true).assertIsDisplayed()

            // Return to scanner and verify Not-Found recovery card
            composeRule.onNodeWithText("Scan Again").safeScrollTo().performClick()
            pumpFrames()

            composeRule.onNodeWithTag("manual_barcode_input").performTextReplacement("9999999999994")
            pumpFrames()
            composeRule.onNodeWithTag("manual_lookup_btn").assertIsEnabled().performClick()

            waitUntilCondition {
                composeRule.onAllNodesWithText("Scan Nutrition Label (OCR)")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            pumpFrames()

            composeRule.onNodeWithText("Scan Nutrition Label (OCR)").assertIsDisplayed()
            composeRule.onNodeWithText("Type Macros").assertIsDisplayed().performClick()
            pumpFrames()

            composeRule.onNodeWithText("SAVE TO MY BARCODE VAULT").assertIsDisplayed()
            composeRule.onNode(hasSetTextAction() and hasText("Barcode"))
                .safeScrollTo()
                .assert(hasText("9999999999994"))
        }
    }

    // 8. Product detail via camera callback, portion presets, math expression, hostile NaN/Infinity inputs & logging
    @Test
    fun dialog_productDetail_portionPresetsMathAndHostileNaNInfinityInputs_neverCrashes() {
        grantCameraPermission()
        val vm = createOfflineViewModel()
        vm.saveCustomBarcodedFood(
            ScannedFoodProduct(
                barcode = "5000112637922",
                name = "Halal Grilled Chicken Breast",
                brand = "Tariq Halal",
                servingSizeLabel = "80g",
                servingGrams = 80.0,
                caloriesPer100g = 160.0,
                proteinPer100g = 30.0,
                carbsPer100g = 2.0,
                fatPer100g = 3.5,
                halalBadge = "✓ Halal Certified",
                sourceDatabase = "My Vault",
            )
        )

        var emitBarcode: ((String) -> Unit)? = null
        var dismissed = false

        withComponentActivity(
            content = {
                BarcodeScannerDialog(
                    vm = vm,
                    initialMode = 0,
                    defaultMealSlot = "snacks",
                    onDismiss = { dismissed = true },
                    barcodePreviewContent = { _, _, _, onBarcodeDetected, _ ->
                        emitBarcode = onBarcodeDetected
                    },
                )
            }
        ) {
            assertNotNull("Expected barcodePreviewContent hook to mount", emitBarcode)
            composeRule.runOnUiThread { emitBarcode?.invoke("5000112637922") }

            waitUntilCondition {
                composeRule.onAllNodesWithTag("grams_input").fetchSemanticsNodes().isNotEmpty()
            }
            pumpFrames()

            // Tap 100g and 200g portion presets (camera laser is unmounted while Product Detail is shown)
            composeRule.onNodeWithText("Portion Size (grams / ml)").safeScrollTo()
            composeRule.onNodeWithText("100g").safeScrollTo().performClick()
            pumpFrames()
            composeRule.onNodeWithTag("grams_input").safeScrollTo().assert(hasText("100"))
            composeRule.onNodeWithText("160").safeScrollTo().assertIsDisplayed()

            composeRule.onNodeWithText("Portion Size (grams / ml)").safeScrollTo()
            composeRule.onNodeWithText("200g").safeScrollTo().performClick()
            pumpFrames()
            composeRule.onNodeWithTag("grams_input").safeScrollTo().assert(hasText("200"))
            composeRule.onNodeWithText("320").safeScrollTo().assertIsDisplayed()

            // Math expression "150+75" -> 225g -> 360 kcal, 67.5g P
            composeRule.onNodeWithTag("grams_input")
                .safeScrollTo()
                .performTextReplacement("150+75")
            pumpFrames()
            composeRule.onNodeWithText("360").safeScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("67.5").safeScrollTo().assertIsDisplayed()

            // Hostile inputs must never throw or break rendering
            val hostileInputs = listOf("NaN", "Infinity", "-Infinity", "1e309", "-50", "0", "10/0", "abc")
            for (hostile in hostileInputs) {
                composeRule.onNodeWithTag("grams_input")
                    .safeScrollTo()
                    .performTextReplacement(hostile)
                pumpFrames(2)
                composeRule.onNodeWithTag("log_food_btn")
                    .safeScrollTo()
                    .assertIsDisplayed()
            }

            // Type "150", pick "🌅 Breakfast", and log
            composeRule.onNodeWithTag("grams_input")
                .safeScrollTo()
                .performTextReplacement("150")
            pumpFrames()
            composeRule.onNodeWithText("🌅 Breakfast").safeScrollTo().performClick()
            pumpFrames()
            composeRule.onNodeWithTag("log_food_btn").safeScrollTo().performClick()
            pumpFrames()

            assertTrue(dismissed)
            val logs = vm.nutritionLogs.value
            assertEquals(1, logs.size)
            assertEquals("breakfast", logs[0].mealSlot)
            assertEquals("Halal Grilled Chicken Breast", logs[0].name)
            assertEquals("150g", logs[0].servingLabel)
            assertEquals(240, logs[0].calories)
            assertEquals(45.0, logs[0].proteinGrams, 0.01)
            assertEquals(3.0, logs[0].carbsGrams, 0.01)
            assertEquals(5.3, logs[0].fatGrams, 0.01)
        }
    }

    // 9. Continuous Multi-Scan Basket: add 2 items, remove 1 safely, Log All
    @Test
    fun dialog_multiScanBasket_addsMultipleItems_removesSafely_andLogsAll() {
        grantCameraPermission()
        val vm = createOfflineViewModel()
        vm.saveCustomBarcodedFood(
            ScannedFoodProduct(
                barcode = "5000112637922",
                name = "Greek Yogurt",
                brand = "Fage",
                servingSizeLabel = "150g",
                servingGrams = 150.0,
                caloriesPer100g = 100.0,
                proteinPer100g = 10.0,
                carbsPer100g = 4.0,
                fatPer100g = 0.0,
                sourceDatabase = "My Vault",
            )
        )
        vm.saveCustomBarcodedFood(
            ScannedFoodProduct(
                barcode = "5010029000016",
                name = "Almond Butter",
                brand = "Meridian",
                servingSizeLabel = "30g",
                servingGrams = 30.0,
                caloriesPer100g = 600.0,
                proteinPer100g = 20.0,
                carbsPer100g = 10.0,
                fatPer100g = 50.0,
                sourceDatabase = "My Vault",
            )
        )

        var emitBarcode: ((String) -> Unit)? = null
        var dismissed = false

        withComponentActivity(
            content = {
                BarcodeScannerDialog(
                    vm = vm,
                    initialMode = 0,
                    defaultMealSlot = "lunch",
                    onDismiss = { dismissed = true },
                    barcodePreviewContent = { _, _, _, onBarcodeDetected, _ ->
                        emitBarcode = onBarcodeDetected
                    },
                )
            }
        ) {
            assertNotNull(emitBarcode)

            // Toggle Multi-Scan Basket ON
            composeRule.onNodeWithTag("multi_scan_toggle").assertIsDisplayed().performClick()
            pumpFrames()
            composeRule.onNodeWithText("Multi-Scan Basket ON").assertIsDisplayed()

            // Detect first Vault barcode
            composeRule.runOnUiThread { emitBarcode?.invoke("5000112637922") }
            waitUntilCondition {
                composeRule.onAllNodesWithText("🛒 Basket (1)", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.mainClock.advanceTimeBy(1600L)
            pumpFrames()

            // Detect second Vault barcode
            composeRule.runOnUiThread { emitBarcode?.invoke("5010029000016") }
            waitUntilCondition {
                composeRule.onAllNodesWithText("🛒 Basket (2)", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            pumpFrames()
            composeRule.onNodeWithText("🛒 Basket (2) • 330 kcal • 21g P").assertIsDisplayed()

            // Remove first basket item (Greek Yogurt) -> already visible at left edge, no scroll needed
            composeRule.onAllNodesWithContentDescription("Remove")[0].performClick()
            pumpFrames()
            composeRule.onNodeWithText("🛒 Basket (1) • 180 kcal • 6g P").assertIsDisplayed()

            // Log All remaining basket items
            composeRule.onNodeWithText("Log All").assertIsDisplayed().performClick()
            pumpFrames()

            assertTrue(dismissed)
            val logs = vm.nutritionLogs.value
            assertEquals(1, logs.size)
            assertEquals("Almond Butter", logs[0].name)
            assertEquals("lunch", logs[0].mealSlot)
            assertEquals(180, logs[0].calories)
            assertEquals(6.0, logs[0].proteinGrams, 0.01)
        }
    }

    // 10a. Label OCR parses UK nutrition table -> VaultFoodEditorView -> Save & Log
    @Test
    fun dialog_labelOcr_parsesUkTable_opensVaultEditor_savesAndLogs() {
        grantCameraPermission()
        val vm = createOfflineViewModel()
        var dismissed = false
        val ukLabelText = """
            Typical Values
            Per 100g
            Energy 1650 kJ 390 kcal
            Fat 8.5g
            Carbohydrate 48g
            Protein 30g
        """.trimIndent()

        withComponentActivity(
            content = {
                BarcodeScannerDialog(
                    vm = vm,
                    initialMode = 3,
                    defaultMealSlot = "dinner",
                    onDismiss = { dismissed = true },
                    ocrPreviewContent = { _, captureRequested, onCaptureHandled, onTextRecognized, _ ->
                        LaunchedEffect(captureRequested) {
                            if (captureRequested) {
                                onCaptureHandled()
                                onTextRecognized(ukLabelText)
                            }
                        }
                    },
                )
            }
        ) {
            composeRule.onNodeWithTag("tab_ocr").safeScrollTo().assertIsSelected()
            composeRule.onNodeWithTag("ocr_capture_btn")
                .assertIsDisplayed()
                .assertIsEnabled()
                .performClick()
            pumpFrames(4)

            // VaultFoodEditorView opens pre-populated with parsed per-100g values
            composeRule.onNodeWithText("SAVE TO MY BARCODE VAULT").assertIsDisplayed()
            composeRule.onNode(hasSetTextAction() and hasText("Kcal / 100g"))
                .safeScrollTo()
                .assert(hasText("390"))
            composeRule.onNode(hasSetTextAction() and hasText("Protein"))
                .safeScrollTo()
                .assert(hasText("30.0"))
            composeRule.onNode(hasSetTextAction() and hasText("Carbs"))
                .safeScrollTo()
                .assert(hasText("48.0"))
            composeRule.onNode(hasSetTextAction() and hasText("Fat"))
                .safeScrollTo()
                .assert(hasText("8.5"))

            // Enter product name and Save & Log
            composeRule.onNode(hasSetTextAction() and hasText("Product Name"))
                .safeScrollTo()
                .performTextReplacement("UK High Protein Granola")
            pumpFrames()
            composeRule.onNodeWithText("Save & Log").safeScrollTo().performClick()
            pumpFrames()

            assertTrue(dismissed)
            val vault = vm.customBarcodedFoods.value
            assertEquals(1, vault.size)
            assertEquals("UK High Protein Granola", vault[0].name)
            assertEquals(390.0, vault[0].caloriesPer100g, 0.01)
            assertEquals(30.0, vault[0].proteinPer100g, 0.01)
            assertEquals(48.0, vault[0].carbsPer100g, 0.01)
            assertEquals(8.5, vault[0].fatPer100g, 0.01)

            val logs = vm.nutritionLogs.value
            assertEquals(1, logs.size)
            assertEquals("UK High Protein Granola", logs[0].name)
            assertEquals("dinner", logs[0].mealSlot)
            assertEquals(390, logs[0].calories)
            assertEquals(30.0, logs[0].proteinGrams, 0.01)
            assertEquals(48.0, logs[0].carbsGrams, 0.01)
            assertEquals(8.5, logs[0].fatGrams, 0.01)
        }
    }

    // 10b. Label OCR with unreadable garbage text shows helpful retry status and never crashes
    @Test
    fun dialog_labelOcr_unreadableText_showsRetryMessage() {
        grantCameraPermission()
        val vm = createOfflineViewModel()

        withComponentActivity(
            content = {
                BarcodeScannerDialog(
                    vm = vm,
                    initialMode = 3,
                    onDismiss = {},
                    ocrPreviewContent = { _, captureRequested, onCaptureHandled, onTextRecognized, _ ->
                        LaunchedEffect(captureRequested) {
                            if (captureRequested) {
                                onCaptureHandled()
                                onTextRecognized("hello world")
                            }
                        }
                    },
                )
            }
        ) {
            composeRule.onNodeWithTag("ocr_capture_btn")
                .assertIsDisplayed()
                .assertIsEnabled()
                .performClick()
            pumpFrames(4)

            composeRule.onNodeWithText("SAVE TO MY BARCODE VAULT").assertDoesNotExist()
            composeRule.onNodeWithText("Couldn't detect enough macro rows", substring = true)
                .assertIsDisplayed()
            composeRule.onNodeWithTag("ocr_capture_btn").assertIsEnabled()
            assertTrue(vm.customBarcodedFoods.value.isEmpty())
            assertTrue(vm.nutritionLogs.value.isEmpty())
        }
    }

    // 11. Vault & Quick Macros: hostile NaN/Infinity inputs, valid math expressions, and Vault deletion
    @Test
    fun dialog_vaultAndQuickMacros_hostileMathInputs_andDeleteVaultItem() {
        denyCameraPermission()
        val vm = createOfflineViewModel()
        vm.saveCustomBarcodedFood(
            ScannedFoodProduct(
                barcode = "5012345678900",
                name = "Custom Whey Isolate",
                brand = "IronPulse",
                servingSizeLabel = "30g",
                servingGrams = 30.0,
                caloriesPer100g = 380.0,
                proteinPer100g = 85.0,
                carbsPer100g = 4.0,
                fatPer100g = 2.0,
                sourceDatabase = "My Vault",
            )
        )
        var dismissCount = 0

        withComponentActivity(
            content = {
                BarcodeScannerDialog(
                    vm = vm,
                    initialMode = 0,
                    defaultMealSlot = "snacks",
                    onDismiss = { dismissCount++ },
                )
            }
        ) {
            composeRule.onNodeWithTag("tab_vault").safeScrollTo().performClick()
            pumpFrames()

            composeRule.onNodeWithText("Custom Whey Isolate").safeScrollTo().assertIsDisplayed()

            // Hostile NaN / Infinity inputs -> no crash and finite 0 values logged
            composeRule.onNode(hasSetTextAction() and hasText("Food / Meal Name", substring = true))
                .safeScrollTo()
                .performTextReplacement("Test Shake")
            composeRule.onNode(hasSetTextAction() and hasText("Calories", substring = true))
                .safeScrollTo()
                .performTextReplacement("NaN")
            composeRule.onNode(hasSetTextAction() and hasText("Protein (g)"))
                .safeScrollTo()
                .performTextReplacement("Infinity")
            pumpFrames()

            composeRule.onNodeWithTag("quick_log_btn")
                .safeScrollTo()
                .assertIsEnabled()
                .performClick()
            pumpFrames()

            assertEquals(1, dismissCount)
            val hostileLog = vm.nutritionLogs.value.first()
            assertEquals("Test Shake", hostileLog.name)
            assertEquals(0, hostileLog.calories)
            assertEquals(0.0, hostileLog.proteinGrams, 0.001)
            assertTrue(hostileLog.proteinGrams.isFinite())
            assertTrue(hostileLog.carbsGrams.isFinite())
            assertTrue(hostileLog.fatGrams.isFinite())

            // Valid math expressions "250+180" kcal and "40+5"g protein -> 430 kcal & 45.0g P
            composeRule.onNode(hasSetTextAction() and hasText("Food / Meal Name", substring = true))
                .safeScrollTo()
                .performTextReplacement("Post Workout")
            composeRule.onNode(hasSetTextAction() and hasText("Calories", substring = true))
                .safeScrollTo()
                .performTextReplacement("250+180")
            composeRule.onNode(hasSetTextAction() and hasText("Protein (g)"))
                .safeScrollTo()
                .performTextReplacement("40+5")
            pumpFrames()

            composeRule.onNodeWithTag("quick_log_btn")
                .safeScrollTo()
                .assertIsEnabled()
                .performClick()
            pumpFrames()

            assertEquals(2, dismissCount)
            assertEquals(2, vm.nutritionLogs.value.size)
            val mathLog = vm.nutritionLogs.value.first()
            assertEquals("Post Workout", mathLog.name)
            assertEquals(430, mathLog.calories)
            assertEquals(45.0, mathLog.proteinGrams, 0.01)

            // Delete Vault item -> removed from ViewModel and UI
            composeRule.onNodeWithContentDescription("Delete")
                .safeScrollTo()
                .performClick()
            pumpFrames()

            assertTrue(vm.customBarcodedFoods.value.isEmpty())
            assertTrue(vm.barcodeCache.value.isEmpty())
            composeRule.onNodeWithText("Custom Whey Isolate").assertDoesNotExist()
            composeRule.onNodeWithText("MY PERSONAL BARCODE VAULT (0)")
                .safeScrollTo()
                .assertIsDisplayed()
        }
    }

    // 12. Search tab finds Vault food and logs to selected meal slot
    @Test
    fun dialog_searchTab_findsVaultFood_andLogsToSelectedSlot() {
        denyCameraPermission()
        val vm = createOfflineViewModel()
        vm.saveCustomBarcodedFood(
            ScannedFoodProduct(
                barcode = "5099999111112",
                name = "Halal Chicken Tikka",
                brand = "Shazans",
                servingSizeLabel = "150g",
                servingGrams = 150.0,
                caloriesPer100g = 150.0,
                proteinPer100g = 28.0,
                carbsPer100g = 3.0,
                fatPer100g = 3.0,
                halalBadge = "✓ Halal Certified",
                sourceDatabase = "My Vault",
            )
        )
        var dismissed = false

        withComponentActivity(
            content = {
                BarcodeScannerDialog(
                    vm = vm,
                    initialMode = 1,
                    defaultMealSlot = "snacks",
                    onDismiss = { dismissed = true },
                )
            }
        ) {
            composeRule.onNodeWithTag("tab_search").safeScrollTo().assertIsSelected()

            // Pick Lunch meal slot
            composeRule.onNodeWithText("☀️ Lunch").safeScrollTo().performClick()
            pumpFrames()

            // Enter search query and search
            composeRule.onNodeWithTag("search_input")
                .assertIsDisplayed()
                .performTextInput("Chicken Tikka")
            pumpFrames()
            composeRule.onNodeWithTag("search_btn")
                .assertIsEnabled()
                .performClick()

            // Wait for Vault result to render and select it
            waitUntilCondition {
                composeRule.onAllNodesWithText("Halal Chicken Tikka")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            pumpFrames()

            composeRule.onNodeWithText("Halal Chicken Tikka")
                .safeScrollTo()
                .performClick()
            pumpFrames()

            composeRule.onNodeWithTag("log_food_btn")
                .safeScrollTo()
                .assertIsDisplayed()
                .performClick()
            pumpFrames()

            assertTrue(dismissed)
            val logs = vm.nutritionLogs.value
            assertEquals(1, logs.size)
            assertEquals("Halal Chicken Tikka", logs[0].name)
            assertEquals("lunch", logs[0].mealSlot)
            assertEquals("search", logs[0].source)
            assertEquals("150g", logs[0].servingLabel)
            assertEquals(225, logs[0].calories)
            assertEquals(42.0, logs[0].proteinGrams, 0.01)
        }
    }
}
