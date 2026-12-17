package com.ironpulse.app

import android.app.Application
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.ironpulse.app.data.HealthConnectSyncManager
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.app.data.OpenFoodFactsClient
import com.ironpulse.app.data.QuickLog
import com.ironpulse.app.ui.components.MealPhotoEncoder
import com.ironpulse.app.widget.QuickLogWidgetProvider
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.FoodSource
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.RecipeIngredient
import com.ironpulse.shared.SavedCustomMeal
import com.ironpulse.shared.ScannedFoodProduct
import com.ironpulse.shared.UserRecipe
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FoodLoggerUpgradesTest {

    private lateinit var app: Application
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        app.getSharedPreferences("ironpulse_quick_log", 0).edit().clear().commit()
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    private fun oats() = ScannedFoodProduct(
        barcode = "5000000000017",
        name = "Porridge Oats",
        brand = "Mill",
        servingSizeLabel = "40g",
        servingGrams = 40.0,
        caloriesPer100g = 375.0,
        proteinPer100g = 11.0,
        carbsPer100g = 60.0,
        fatPer100g = 8.0,
        fiberPer100g = 9.0,
        sugarPer100g = 1.0,
        saturatedFatPer100g = 1.5,
        sodiumMgPer100g = 20.0,
    )

    private fun chicken() = ScannedFoodProduct(
        barcode = "",
        name = "Chicken Breast",
        servingGrams = 150.0,
        caloriesPer100g = 110.0,
        proteinPer100g = 23.0,
        fatPer100g = 2.0,
    )

    // ---------------- logger basics ----------------

    @Test
    fun editingAnEntryScalesEveryNutrientAndMovesTheMeal() {
        val vm = IronPulseViewModel(app)
        vm.logScannedFood(oats(), 40.0, "breakfast", "search")
        val entry = vm.nutritionLogs.value.single()
        assertEquals(150, entry.calories)
        assertEquals("40g", entry.servingLabel)
        // Saturated fat and sodium used to be dropped when a food was logged.
        assertEquals(0.6, entry.saturatedFatGrams, 0.001)
        assertEquals(8.0, entry.sodiumMg, 0.001)

        assertTrue(vm.updateNutritionEntry(entry.id, amountFactor = 2.0, mealSlot = "Lunch"))
        vm.flushWrites() // saves run on a background thread
        val edited = LocalStore(app).loadNutritionLogs().single()
        assertEquals(entry.id, edited.id)
        assertEquals(300, edited.calories)
        assertEquals(8.8, edited.proteinGrams, 0.001)
        assertEquals(7.2, edited.fiberGrams, 0.001)
        assertEquals(16.0, edited.sodiumMg, 0.001)
        assertEquals("80g", edited.servingLabel)
        assertEquals("lunch", edited.mealSlot)
    }

    @Test
    fun importedEntriesCannotBeEdited() {
        val imported = NutritionLogEntry(
            id = NutritionLogEntry.IMPORTED_ID_PREFIX + "abc",
            dateKey = LocalDate.now().toString(),
            name = "MFP lunch",
            calories = 500,
        )
        LocalStore(app).saveNutritionLogs(listOf(imported))
        val vm = IronPulseViewModel(app)
        assertFalse(vm.updateNutritionEntry(imported.id, 2.0, "dinner"))
        vm.flushWrites() // saves run on a background thread
        assertEquals(500, LocalStore(app).loadNutritionLogs().single().calories)
    }

    @Test
    fun servingCountedEntriesRescaleByServings() {
        val quick = NutritionLogEntry(
            id = "q", dateKey = "2026-12-01", name = "Shake", servings = 1.0, servingLabel = "1 serving",
            calories = 200, proteinGrams = 30.0,
        )
        assertNull(NutritionEngine.entryGrams(quick))
        val scaled = NutritionEngine.rescaleEntry(quick, 1.5)
        assertEquals(300, scaled.calories)
        assertEquals(45.0, scaled.proteinGrams, 0.001)
        assertEquals(1.5, scaled.servings, 0.001)
        assertEquals("1.5 × serving", scaled.servingLabel)
        assertEquals(250.0, NutritionEngine.entryGrams(quick.copy(servingLabel = "250ml"))!!, 0.001)
    }

    @Test
    fun foodAndWaterCanBeLoggedToAPastDay() {
        val vm = IronPulseViewModel(app)
        val yesterday = LocalDate.now().minusDays(1).toString()
        val twoDaysAgo = LocalDate.now().minusDays(2).toString()

        vm.logScannedFood(oats(), 40.0, "breakfast", "search", dateKey = twoDaysAgo)
        vm.logQuickMacros("Shake", 200, 30.0, 5.0, 3.0, "snacks", dateKey = twoDaysAgo)
        vm.addWaterMl(500, yesterday)

        assertEquals(2, vm.nutritionEntriesFor(twoDaysAgo).size)
        assertEquals(0, vm.todayNutritionEntries().size)
        assertEquals(500, vm.waterMlFor(yesterday))
        assertEquals(0, vm.todayWaterMl())

        // "Copy the day before" works relative to the day being viewed, and per meal.
        assertEquals(1, vm.copyYesterdaysMeals("breakfast", dateKey = yesterday))
        assertEquals(listOf("Porridge Oats"), vm.nutritionEntriesFor(yesterday).map { it.name })
    }

    @Test
    fun favouritesToggleAndSurviveARestart() {
        val vm = IronPulseViewModel(app)
        assertTrue(vm.toggleFavoriteFood(oats()))
        assertTrue(vm.toggleFavoriteFood(chicken()))
        assertTrue(vm.isFavoriteFood(oats()))
        assertFalse(vm.toggleFavoriteFood(oats())) // second tap removes it
        vm.flushWrites()

        val reloaded = IronPulseViewModel(app)
        assertEquals(listOf("Chicken Breast"), reloaded.favoriteFoods.value.map { it.name })
        // Favourites are part of the backup.
        assertTrue(reloaded.exportBackupJson().contains("favorite_foods.json"))
    }

    @Test
    fun fibreTargetFollowsCalories() {
        assertEquals(20, NutritionEngine.fiberTarget(1200))
        assertEquals(35, NutritionEngine.fiberTarget(2500))
        assertEquals(45, NutritionEngine.fiberTarget(4000))
        val targets = NutritionEngine.calculateTargets(AppSettings(customCalorieTarget = 2500))
        assertEquals(35, targets.targetFiberGrams)
    }

    @Test
    fun mealForTheTimeOfDay() {
        assertEquals("breakfast", NutritionEngine.mealSlotForHour(7))
        assertEquals("lunch", NutritionEngine.mealSlotForHour(13))
        assertEquals("dinner", NutritionEngine.mealSlotForHour(19))
        assertEquals("snacks", NutritionEngine.mealSlotForHour(16))
        assertEquals("snacks", NutritionEngine.mealSlotForHour(23))
    }

    // ---------------- switching away from MyFitnessPal ----------------

    @Test
    fun installsWhoseMyFitnessPalImportNeverWorkedSwitchToInAppLogging() {
        LocalStore(app).saveSettings(AppSettings(foodSource = FoodSource.MYFITNESSPAL, healthConnectEnabled = true))
        val vm = IronPulseViewModel(app)
        vm.flushWrites()
        assertEquals(FoodSource.IRONPULSE, vm.settings.value.foodSource)
        assertTrue(LocalStore(app).loadSettings().foodSourceMigrated)
    }

    @Test
    fun aWorkingMyFitnessPalImportIsLeftAlone() {
        val imported = NutritionLogEntry(
            id = NutritionLogEntry.IMPORTED_ID_PREFIX + "x", dateKey = "2026-12-10", name = "MFP dinner", calories = 600,
        )
        assertEquals(
            FoodSource.MYFITNESSPAL,
            IronPulseViewModel.chooseFoodSourceOnUpgrade(FoodSource.MYFITNESSPAL, listOf(imported)),
        )
        assertEquals(FoodSource.ANY, IronPulseViewModel.chooseFoodSourceOnUpgrade(FoodSource.ANY, emptyList()))
        assertEquals(FoodSource.IRONPULSE, IronPulseViewModel.chooseFoodSourceOnUpgrade(FoodSource.MYFITNESSPAL, emptyList()))

        // And the switch happens once: choosing MyFitnessPal again afterwards sticks.
        LocalStore(app).saveSettings(AppSettings(foodSource = FoodSource.MYFITNESSPAL, foodSourceMigrated = true))
        assertEquals(FoodSource.MYFITNESSPAL, IronPulseViewModel(app).settings.value.foodSource)
    }

    @Test
    fun settingsFromBeforeTheFoodSourceSettingKeepAWorkingMyFitnessPalImport() {
        // Versions before 3.9 never wrote "foodSource"; those installs were importing from MyFitnessPal.
        val oldSettings = java.io.File(app.filesDir, "settings.json")
        oldSettings.writeText("""{"healthConnectEnabled":true,"weightUnit":"kg"}""")
        assertEquals(false, LocalStore(app).savedSettingsHaveKey("foodSource"))
        LocalStore(app).saveNutritionLogs(
            listOf(NutritionLogEntry(id = NutritionLogEntry.IMPORTED_ID_PREFIX + "y", dateKey = "2026-12-10", name = "MFP lunch", calories = 400)),
        )
        val vm = IronPulseViewModel(app)
        vm.flushWrites()
        assertEquals(FoodSource.MYFITNESSPAL, vm.settings.value.foodSource)
        assertEquals(FoodSource.MYFITNESSPAL, LocalStore(app).loadSettings().foodSource)
        assertEquals(true, LocalStore(app).savedSettingsHaveKey("foodSource"))
    }

    @Test
    fun oldSettingsWithNoImportedFoodMoveToInAppLoggingAndFreshInstallsStartThere() {
        assertNull(LocalStore(app).savedSettingsHaveKey("foodSource"))
        assertEquals(FoodSource.IRONPULSE, IronPulseViewModel(app).settings.value.foodSource)

        app.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        java.io.File(app.filesDir, "settings.json").writeText("""{"healthConnectEnabled":true}""")
        assertEquals(FoodSource.IRONPULSE, IronPulseViewModel(app).settings.value.foodSource)
    }

    // ---------------- recipes ----------------

    @Test
    fun recipePortionsDivideTheWholeRecipe() {
        val recipe = UserRecipe(
            id = "r", name = "Chicken & oats", portions = 4.0,
            ingredients = listOf(RecipeIngredient(chicken(), 600.0), RecipeIngredient(oats(), 200.0)),
        )
        // Whole recipe: 660 + 750 = 1410 kcal, 138 + 22 = 160 g protein.
        val one = NutritionEngine.recipePortionMacros(recipe, 1.0)
        assertEquals(353, one.calories)
        assertEquals(40.0, one.proteinGrams, 0.001)
        assertEquals(200, NutritionEngine.recipePortionGrams(recipe))
        val two = NutritionEngine.recipePortionMacros(recipe, 2.0)
        assertEquals(705, two.calories)

        val vm = IronPulseViewModel(app)
        vm.saveUserRecipe(recipe)
        vm.logUserRecipe(recipe, 1.5, "dinner", dateKey = "2026-12-14")
        vm.flushWrites()
        val logged = vm.nutritionEntriesFor("2026-12-14").single()
        assertEquals("Chicken & oats", logged.name)
        assertEquals("recipe", logged.source)
        assertEquals(529, logged.calories)
        assertEquals("1.5 × serving", logged.servingLabel)
        assertEquals("r", LocalStore(app).loadUserRecipes().single().id)

        vm.deleteUserRecipe("r")
        assertTrue(vm.userRecipes.value.isEmpty())
    }

    @Test
    fun recipesWithoutIngredientsAreNotSaved() {
        val vm = IronPulseViewModel(app)
        vm.saveUserRecipe(UserRecipe(id = "", name = "Empty", portions = 2.0))
        assertTrue(vm.userRecipes.value.isEmpty())
    }

    // ---------------- quick-log widget ----------------

    @Test
    fun quickLogListsFavouritesThenUsualsAndBuildsEntriesForTheTimeOfDay() {
        val usual = SavedCustomMeal(
            id = "m1", name = "Post-workout",
            items = listOf(
                NutritionLogEntry(id = "a", dateKey = "2026-01-01", name = "Whey", calories = 120, proteinGrams = 24.0),
                NutritionLogEntry(id = "b", dateKey = "2026-01-01", name = "Banana", calories = 100, proteinGrams = 1.0),
            ),
        )
        val items = QuickLog.items(listOf(oats()), listOf(usual), limit = 4)
        assertEquals(listOf("Porridge Oats", "Post-workout"), items.map { it.title })
        assertEquals("150 kcal · 4g protein", items[0].detail)
        assertEquals("220 kcal · 25g protein", items[1].detail)

        val morning = LocalDateTime.of(2026, 12, 16, 7, 30)
        val food = QuickLog.entriesFor(items[0].kind, items[0].key, listOf(oats()), listOf(usual), morning, ZoneId.of("UTC"))
        assertEquals(1, food.size)
        assertEquals("breakfast", food[0].mealSlot)
        assertEquals("2026-12-16", food[0].dateKey)
        assertEquals(150, food[0].calories)

        val meal = QuickLog.entriesFor(items[1].kind, items[1].key, listOf(oats()), listOf(usual), morning.withHour(19), ZoneId.of("UTC"))
        assertEquals(listOf("Whey", "Banana"), meal.map { it.name })
        assertTrue(meal.all { it.mealSlot == "dinner" && it.source == QuickLog.SOURCE })
        assertEquals(2, meal.map { it.id }.toSet().size)
        assertFalse(meal.any { it.id == "a" || it.id == "b" })

        // An item that was un-starred since the widget was drawn logs nothing.
        assertTrue(QuickLog.entriesFor(QuickLog.KIND_FOOD, "gone", emptyList(), emptyList(), morning).isEmpty())
    }

    @Test
    fun widgetTapLogsOnceAndUndoRemovesIt() {
        val store = LocalStore(app)
        store.saveFavoriteFoods(listOf(oats()))
        val key = QuickLog.foodKey(oats())

        assertEquals(1, QuickLogWidgetProvider.logItem(app, QuickLog.KIND_FOOD, key, nowMs = 1_000_000L))
        assertEquals(listOf("Porridge Oats"), store.loadNutritionLogs().map { it.name })

        val root = QuickLogWidgetProvider.buildRemoteViews(app, nowMs = 1_000_500L).apply(app, FrameLayout(app))
        assertEquals("Porridge Oats", root.findViewById<TextView>(R.id.quick_title_1).text.toString())
        val undo = root.findViewById<TextView>(R.id.quick_undo)
        assertEquals(android.view.View.VISIBLE, undo.visibility)
        assertTrue(undo.text.toString().contains("Porridge Oats"))
        assertEquals(android.view.View.GONE, root.findViewById<android.view.View>(R.id.quick_row_2).visibility)

        assertEquals(1, QuickLogWidgetProvider.undoLast(app, nowMs = 1_060_000L))
        assertTrue(store.loadNutritionLogs().isEmpty())
        // Nothing left to undo.
        assertEquals(0, QuickLogWidgetProvider.undoLast(app, nowMs = 1_061_000L))
    }

    @Test
    fun undoExpiresSoAnOldTapCannotDeleteFood() {
        val store = LocalStore(app)
        store.saveFavoriteFoods(listOf(oats()))
        QuickLogWidgetProvider.logItem(app, QuickLog.KIND_FOOD, QuickLog.foodKey(oats()), nowMs = 0L)
        val late = QuickLogWidgetProvider.UNDO_WINDOW_MS + 1
        assertEquals(0, QuickLogWidgetProvider.undoLast(app, nowMs = late))
        assertEquals(1, store.loadNutritionLogs().size)
    }

    // ---------------- Health Connect ----------------

    @Test
    fun ownHealthConnectRecordsAreNotImportedBack() {
        assertTrue(HealthConnectSyncManager.isOwnRecord("com.ironpulse.app", "com.ironpulse.app"))
        assertFalse(HealthConnectSyncManager.isOwnRecord("com.myfitnesspal.android", "com.ironpulse.app"))
    }

    @Test
    fun nutrientsAreKeptInsideWhatHealthConnectAccepts() {
        assertEquals(0.0, HealthConnectSyncManager.boundedAmount(Double.NaN, 100_000.0), 0.0)
        assertEquals(0.0, HealthConnectSyncManager.boundedAmount(-5.0, 100_000.0), 0.0)
        assertEquals(100_000.0, HealthConnectSyncManager.boundedAmount(250_000.0, 100_000.0), 0.0)
        assertEquals(42.5, HealthConnectSyncManager.boundedAmount(42.5, 100_000.0), 0.0)
    }

    @Test
    fun foodAddedToAPastDayGetsATimeOnThatDay() {
        val zone = ZoneId.of("Europe/London")
        val loggedNow = LocalDateTime.of(2026, 12, 16, 21, 5).atZone(zone).toInstant().toEpochMilli()
        val today = NutritionLogEntry(id = "t", dateKey = "2026-12-16", mealSlot = "dinner", name = "x", loggedAtEpochMs = loggedNow)
        assertEquals(loggedNow, HealthConnectSyncManager.foodRecordStart(today, zone).toEpochMilli())

        val backdated = today.copy(dateKey = "2026-12-14", mealSlot = "breakfast")
        val start = HealthConnectSyncManager.foodRecordStart(backdated, zone).atZone(zone)
        assertEquals(LocalDate.of(2026, 12, 14), start.toLocalDate())
        assertEquals(8, start.hour)
    }

    // ---------------- FatSecret ----------------

    private fun client(): OpenFoodFactsClient {
        val base = server.url("/").toString().trimEnd('/')
        val http = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
        return OpenFoodFactsClient(
            client = http,
            openFoodFactsBaseUrl = base,
            usdaBaseUrl = base,
            fatSecretApiBaseUrl = base,
            fatSecretTokenUrl = "$base/connect/token",
            nutritionixBaseUrl = base,
            edamamBaseUrl = base,
            upcItemDbBaseUrl = base,
        )
    }

    private fun proxySettings() = AppSettings(
        serverUrl = server.url("/").toString().trimEnd('/'),
        useServerBarcodeProxy = true,
        authToken = "login-token",
        fatSecretRegion = "GB",
    )

    @Test
    fun searchKeepsEveryServingAndPrefersTheDefaultOne() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return if (path.startsWith("/api/v1/nutrition/fatsecret/search")) {
                    MockResponse().setBody(
                        """
                        {"items":[{"food":{"food_id":"1","food_name":"Wholemeal Bread","brand_name":"Bakery",
                          "servings":{"serving":[
                            {"serving_description":"100 g","metric_serving_amount":"100.000","metric_serving_unit":"g",
                             "calories":"240","protein":"10","carbohydrate":"42","fat":"3","fiber":"7","sodium":"400"},
                            {"serving_description":"1 slice","metric_serving_amount":"40.000","metric_serving_unit":"g","is_default":"1",
                             "calories":"96","protein":"4","carbohydrate":"16.8","fat":"1.2"},
                            {"serving_description":"1 thick slice","metric_serving_amount":"55.000","metric_serving_unit":"g",
                             "calories":"132","protein":"5.5","carbohydrate":"23.1","fat":"1.65"}
                          ]}}}]}
                        """.trimIndent(),
                    )
                } else MockResponse().setResponseCode(404)
            }
        }
        val results = client().searchFoods("bread", proxySettings(), emptyList()).getOrThrow()
        val bread = results.first { it.sourceDatabase == "FatSecret" }
        assertEquals(listOf("100 g", "1 slice", "1 thick slice"), bread.servings.map { it.label })
        assertEquals(listOf(100.0, 40.0, 55.0), bread.servings.map { it.grams })
        assertEquals("1 slice", bread.servingSizeLabel)
        assertEquals(40.0, bread.servingGrams, 0.001)
        assertEquals(240.0, bread.caloriesPer100g, 0.001)

        val search = generateSequence { server.takeRequest(100, TimeUnit.MILLISECONDS) }
            .first { it.path.orEmpty().contains("/fatsecret/search") }
        assertEquals("Bearer login-token", search.getHeader("Authorization"))
        assertTrue(search.path!!.contains("region=GB"))
    }

    @Test
    fun suggestionsAndAddOnsComeFromTheServer() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/v1/nutrition/fatsecret/autocomplete") ->
                        MockResponse().setBody("""{"suggestions":["chicken breast","chicken thigh",""]}""")
                    path.startsWith("/api/v1/nutrition/fatsecret/status") ->
                        MockResponse().setBody("""{"configured":true,"connected":true,"premier_scope":true,"nlp_scope":true,"image_scope":false}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        val c = client()
        assertEquals(listOf("chicken breast", "chicken thigh"), c.autocompleteFoods("chick", proxySettings()))
        assertTrue(c.autocompleteFoods("c", proxySettings()).isEmpty())
        val addOns = c.foodAddOns(proxySettings())
        assertTrue(addOns.suggestions)
        assertTrue(addOns.describe)
        assertFalse(addOns.photo)
        // With the server switched off none of the extras are offered.
        assertFalse(c.foodAddOns(proxySettings().copy(useServerBarcodeProxy = false)).describe)
    }

    @Test
    fun describedMealBecomesFoodsThatLogTheStatedAmounts() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return if (path == "/api/v1/nutrition/fatsecret/describe" && request.method == "POST") {
                    assertTrue(request.body.readUtf8().contains("\"text\":\"2 eggs and \\\"toast\\\"\""))
                    MockResponse().setBody(
                        """
                        {"items":[
                          {"food_id":"1","name":"Egg","brand":"","serving_label":"2 × 1 large","grams":100,
                           "calories":147,"protein":12.6,"carbs":0.8,"fat":9.9,"fiber":0,"sugar":0.8,"saturated_fat":3.1,"sodium_mg":140},
                          {"food_id":"2","name":"Toast","brand":"","serving_label":"1 serving","grams":0,
                           "calories":90,"protein":3,"carbs":17,"fat":1,"fiber":1,"sugar":1,"saturated_fat":0.2,"sodium_mg":150}
                        ]}
                        """.trimIndent(),
                    )
                } else MockResponse().setResponseCode(404)
            }
        }
        val foods = client().describeMeal("2 eggs and \"toast\"", proxySettings()).getOrThrow()
        assertEquals(listOf("Egg", "Toast"), foods.map { it.first.name })
        val (egg, eggGrams) = foods[0]
        assertEquals(100.0, eggGrams, 0.001)
        assertEquals(147, NutritionEngine.scaleProductByGrams(egg, eggGrams).calories)
        // No metric amount: logging the suggested amount still gives the stated totals.
        val (toast, toastGrams) = foods[1]
        val toastMacros = NutritionEngine.scaleProductByGrams(toast, toastGrams)
        assertEquals(90, toastMacros.calories)
        assertEquals(17.0, toastMacros.carbsGrams, 0.001)
    }

    @Test
    fun mealRecognitionExplainsWhyItFailed() = runBlocking {
        var code = 501
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setResponseCode(code).setBody("{}")
        }
        val c = client()
        assertTrue(c.describeMeal("eggs", proxySettings()).exceptionOrNull()!!.message!!.contains("FatSecret plan"))
        code = 401
        assertTrue(c.recogniseMealPhoto("abcd", proxySettings()).exceptionOrNull()!!.message!!.contains("Sign in"))
        code = 200
        assertTrue(c.describeMeal("eggs", proxySettings()).exceptionOrNull()!!.message!!.contains("No foods"))
    }

    @Test
    fun mealPhotosAreSubsampledToAReasonableSize() {
        assertEquals(1, MealPhotoEncoder.sampleSizeFor(1000, 800))
        assertEquals(2, MealPhotoEncoder.sampleSizeFor(4000, 3000, maxSide = 1024))
        assertEquals(4, MealPhotoEncoder.sampleSizeFor(4096, 3072, maxSide = 1024))
        assertEquals(1, MealPhotoEncoder.sampleSizeFor(0, 0))
        assertEquals(90, MealPhotoEncoder.rotationDegrees(android.media.ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(0, MealPhotoEncoder.rotationDegrees(android.media.ExifInterface.ORIENTATION_NORMAL))
    }
}
