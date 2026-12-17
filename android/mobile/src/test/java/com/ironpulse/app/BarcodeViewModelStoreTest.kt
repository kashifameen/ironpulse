package com.ironpulse.app

import android.app.Application
import com.ironpulse.app.data.LocalStore
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.ScannedFoodProduct
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BarcodeViewModelStoreTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        listOf(
            "custom_barcoded_foods.json",
            "custom_barcoded_foods.json.tmp",
            "barcode_cache.json",
            "barcode_cache.json.tmp",
            "nutrition_logs.json",
            "nutrition_logs.json.tmp",
            "recent_foods.json",
            "recent_foods.json.tmp",
        ).forEach { name -> File(app.filesDir, name).delete() }
    }

    @Test
    fun localStoreAtomicSaveAndLoadRoundTripAllBarcodeAndNutritionCollections() {
        val store = LocalStore(app)
        val vaultItem = ScannedFoodProduct(
            barcode = "5000112637922",
            name = "Vault Oats",
            brand = "Quaker",
            servingSizeLabel = "50g",
            servingGrams = 50.0,
            caloriesPer100g = 370.0,
            proteinPer100g = 12.0,
            carbsPer100g = 62.0,
            fatPer100g = 7.0,
            sourceDatabase = "My Vault",
        )
        val cachedItem = ScannedFoodProduct(
            barcode = "049000042566",
            name = "Cached Shake",
            brand = "Optimum",
            caloriesPer100g = 120.0,
            proteinPer100g = 24.0,
            sourceDatabase = "Open Food Facts",
        )
        val logEntry = NutritionLogEntry(
            id = "log-1",
            dateKey = "2026-12-06",
            mealSlot = "breakfast",
            name = "Vault Oats",
            brand = "Quaker",
            barcode = "5000112637922",
            servings = 1.5,
            servingLabel = "75g",
            calories = 278,
            proteinGrams = 9.0,
            carbsGrams = 46.5,
            fatGrams = 5.3,
            source = "barcode",
            loggedAtEpochMs = 1700000000000L,
        )

        store.saveCustomBarcodedFoods(listOf(vaultItem))
        store.saveBarcodeCache(listOf(cachedItem))
        store.saveNutritionLogs(listOf(logEntry))
        store.saveRecentFoods(listOf(vaultItem, cachedItem))

        assertEquals(listOf(vaultItem), store.loadCustomBarcodedFoods())
        assertEquals(listOf(cachedItem), store.loadBarcodeCache())
        assertEquals(listOf(logEntry), store.loadNutritionLogs())
        assertEquals(listOf(vaultItem, cachedItem), store.loadRecentFoods())

        // Atomic write leaves final JSON files intact with no leftover .tmp files
        for (name in listOf("custom_barcoded_foods.json", "barcode_cache.json", "nutrition_logs.json", "recent_foods.json")) {
            assertTrue(File(app.filesDir, name).exists())
            assertFalse(File(app.filesDir, "$name.tmp").exists())
        }
    }

    @Test
    fun localStoreRecoversFromCorruptedJsonAndCoercesNullDefaultedFields() {
        val store = LocalStore(app)

        // 1. Corrupted & truncated JSON files recover cleanly to empty lists
        File(app.filesDir, "custom_barcoded_foods.json").writeText("""[{"barcode":"5000112637922","name":"Truncated""")
        File(app.filesDir, "barcode_cache.json").writeText("NOT_JSON_AT_ALL!!!")
        File(app.filesDir, "nutrition_logs.json").writeText("""{"unexpected":"object"}""")
        File(app.filesDir, "recent_foods.json").writeText("")

        assertTrue(store.loadCustomBarcodedFoods().isEmpty())
        assertTrue(store.loadBarcodeCache().isEmpty())
        assertTrue(store.loadNutritionLogs().isEmpty())
        assertTrue(store.loadRecentFoods().isEmpty())

        // 2. JSON with explicit null on non-nullable defaulted fields coerces cleanly via coerceInputValues = true
        File(app.filesDir, "custom_barcoded_foods.json").writeText(
            """
            [
              {
                "barcode": "5000112637922",
                "name": "Coerced Oats",
                "brand": null,
                "servingSizeLabel": null,
                "servingGrams": null,
                "caloriesPer100g": 380.0,
                "sourceDatabase": null,
                "needsMacros": null
              }
            ]
            """.trimIndent()
        )
        File(app.filesDir, "nutrition_logs.json").writeText(
            """
            [
              {
                "id": "e1",
                "dateKey": "2026-12-06",
                "mealSlot": null,
                "name": "Coerced Meal",
                "brand": null,
                "servingLabel": null,
                "calories": 320,
                "source": null
              }
            ]
            """.trimIndent()
        )

        val vault = store.loadCustomBarcodedFoods()
        assertEquals(1, vault.size)
        assertEquals("Coerced Oats", vault[0].name)
        assertEquals("", vault[0].brand)
        assertEquals("100g", vault[0].servingSizeLabel)
        assertEquals(100.0, vault[0].servingGrams, 0.01)
        assertEquals("Open Food Facts", vault[0].sourceDatabase)
        assertFalse(vault[0].needsMacros)

        val logs = store.loadNutritionLogs()
        assertEquals(1, logs.size)
        assertEquals("snacks", logs[0].mealSlot)
        assertEquals("", logs[0].brand)
        assertEquals("1 serving", logs[0].servingLabel)
        assertEquals("manual", logs[0].source)
    }

    @Test
    fun saveCustomFoodLookupFromVaultAndDeleteEvictsBothVaultAndCacheAcrossEquivalentGtins() = runBlocking {
        val vm = IronPulseViewModel(app)
        val store = LocalStore(app)

        // Save with 13-digit 0-prefixed EAN-13 barcode
        val customProduct = ScannedFoodProduct(
            barcode = "0049000042566",
            name = "My Vault Whey Isolate",
            brand = "IronLabs",
            servingSizeLabel = "1 scoop (30g)",
            servingGrams = 30.0,
            caloriesPer100g = 380.0,
            proteinPer100g = 85.0,
            carbsPer100g = 4.0,
            fatPer100g = 2.0,
        )
        vm.saveCustomBarcodedFood(customProduct)

        assertTrue(vm.customBarcodedFoods.value.any { it.barcode == "0049000042566" })
        assertTrue(vm.barcodeCache.value.any { it.barcode == "0049000042566" })

        // Lookup with equivalent 12-digit UPC-A hits Vault immediately
        val lookupResult = vm.lookupFoodBarcode("049000042566")
        assertTrue(lookupResult.isSuccess)
        val found = lookupResult.getOrThrow()
        assertEquals("My Vault Whey Isolate", found.name)
        assertEquals("My Vault", found.sourceDatabase)

        // Wait for async cacheBarcodedProduct IO write to settle before testing synchronous eviction
        val deadline = System.currentTimeMillis() + 2000L
        while (store.loadBarcodeCache().isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }
        Thread.sleep(50)

        // Delete using equivalent 12-digit UPC-A -> evicts from BOTH Vault AND Cache (memory + disk)
        vm.deleteCustomBarcodedFood("049000042566")

        assertTrue(vm.customBarcodedFoods.value.none { it.name == "My Vault Whey Isolate" })
        assertTrue(vm.barcodeCache.value.none { it.name == "My Vault Whey Isolate" })
        vm.flushWrites() // saves now run on a background writer
        assertTrue(store.loadCustomBarcodedFoods().none { it.name == "My Vault Whey Isolate" })
        assertTrue(store.loadBarcodeCache().none { it.name == "My Vault Whey Isolate" })

        // Saving again and deleting by product name also evicts its barcode from cache
        vm.saveCustomBarcodedFood(customProduct)
        assertTrue(vm.barcodeCache.value.any { it.barcode == "0049000042566" })
        val deadline2 = System.currentTimeMillis() + 2000L
        while (store.loadBarcodeCache().isEmpty() && System.currentTimeMillis() < deadline2) {
            Thread.sleep(20)
        }
        Thread.sleep(50)
        vm.deleteCustomBarcodedFood("My Vault Whey Isolate")
        assertTrue(vm.customBarcodedFoods.value.none { it.barcode == "0049000042566" })
        assertTrue(vm.barcodeCache.value.none { it.barcode == "0049000042566" })
    }

    @Test
    fun logScannedFoodSanitizesNonFiniteZeroNegativeAndNormalGramsWithMatchingServingLabel() {
        val vm = IronPulseViewModel(app)
        val store = LocalStore(app)
        val product = ScannedFoodProduct(
            barcode = "5000112637922",
            name = "Chicken Breast",
            brand = "Halal Farms",
            servingSizeLabel = "50g",
            servingGrams = 50.0,
            caloriesPer100g = 200.0,
            proteinPer100g = 30.0,
            carbsPer100g = 0.0,
            fatPer100g = 4.0,
        )

        vm.logScannedFood(product, Double.NaN, "Lunch")
        vm.logScannedFood(product, Double.POSITIVE_INFINITY, "Lunch")
        vm.logScannedFood(product, 0.0, "Lunch")
        vm.logScannedFood(product, -5.0, "Lunch")
        vm.logScannedFood(product, 150.0, "Dinner")

        val logs = vm.nutritionLogs.value
        assertEquals(5, logs.size)

        // Most recently logged is at index 0
        val entry150 = logs[0]
        assertEquals("150g", entry150.servingLabel)
        assertEquals(300, entry150.calories)
        assertEquals(45.0, entry150.proteinGrams, 0.01)
        assertEquals("dinner", entry150.mealSlot)

        val entryNeg = logs[1]
        assertEquals("1g", entryNeg.servingLabel)
        assertEquals(2, entryNeg.calories)
        assertEquals(0.3, entryNeg.proteinGrams, 0.01)

        val entryZero = logs[2]
        assertEquals("1g", entryZero.servingLabel)
        assertEquals(2, entryZero.calories)

        // NaN and Infinity fall back to product.servingGrams (50g)
        val entryInf = logs[3]
        assertEquals("50g", entryInf.servingLabel)
        assertEquals(100, entryInf.calories)
        assertEquals(15.0, entryInf.proteinGrams, 0.01)

        val entryNaN = logs[4]
        assertEquals("50g", entryNaN.servingLabel)
        assertEquals(100, entryNaN.calories)
        assertEquals(15.0, entryNaN.proteinGrams, 0.01)

        for (entry in logs) {
            assertTrue(entry.servings.isFinite() && entry.servings > 0.0)
            assertTrue(entry.proteinGrams.isFinite() && entry.proteinGrams >= 0.0)
            assertTrue(entry.carbsGrams.isFinite() && entry.carbsGrams >= 0.0)
            assertTrue(entry.fatGrams.isFinite() && entry.fatGrams >= 0.0)
            assertTrue(entry.calories >= 0)
        }

        // Verify persisted cleanly to LocalStore
        vm.flushWrites() // saves run on a background thread
        val persisted = store.loadNutritionLogs()
        assertEquals(5, persisted.size)
        assertEquals("150g", persisted[0].servingLabel)
    }

    @Test
    fun logScanBasketBatchesMultipleItemsAndPersistsLogsAndRecentFoods() {
        val vm = IronPulseViewModel(app)
        val store = LocalStore(app)

        val oats = ScannedFoodProduct(
            barcode = "5000112637922",
            name = "Rolled Oats",
            brand = "Quaker",
            servingGrams = 40.0,
            caloriesPer100g = 375.0,
            proteinPer100g = 12.0,
            carbsPer100g = 60.0,
            fatPer100g = 8.0,
        )
        val whey = ScannedFoodProduct(
            barcode = "049000042566",
            name = "Whey Protein",
            brand = "ON",
            servingGrams = 30.0,
            caloriesPer100g = 400.0,
            proteinPer100g = 80.0,
            carbsPer100g = 10.0,
            fatPer100g = 4.0,
        )
        val banana = ScannedFoodProduct(
            barcode = "96385074",
            name = "Banana",
            brand = "Fresh",
            servingGrams = 100.0,
            caloriesPer100g = 90.0,
            proteinPer100g = 1.0,
            carbsPer100g = 23.0,
            fatPer100g = 0.3,
        )

        // Empty basket is a safe no-op
        vm.logScanBasket(emptyList(), "Breakfast")
        assertTrue(vm.nutritionLogs.value.isEmpty())

        vm.logScanBasket(
            items = listOf(oats to 80.0, whey to 35.0, banana to 120.0),
            mealSlot = "Breakfast",
        )

        val logs = vm.nutritionLogs.value
        assertEquals(3, logs.size)
        assertTrue(logs.all { it.mealSlot == "breakfast" && it.source == "barcode" })
        val byName = logs.associateBy { it.name }
        assertEquals("80g", byName["Rolled Oats"]!!.servingLabel)
        assertEquals(300, byName["Rolled Oats"]!!.calories)
        assertEquals("35g", byName["Whey Protein"]!!.servingLabel)
        assertEquals(140, byName["Whey Protein"]!!.calories)
        assertEquals(28.0, byName["Whey Protein"]!!.proteinGrams, 0.01)
        assertEquals("120g", byName["Banana"]!!.servingLabel)
        assertEquals(108, byName["Banana"]!!.calories)

        // Recent foods updated and both collections persisted to LocalStore
        val recents = vm.recentFoods.value
        assertEquals(3, recents.size)
        assertEquals(setOf("Rolled Oats", "Whey Protein", "Banana"), recents.map { it.name }.toSet())

        vm.flushWrites() // saves run on a background thread
        assertEquals(3, store.loadNutritionLogs().size)
        assertEquals(3, store.loadRecentFoods().size)
    }

    @Test
    fun logQuickMacrosSanitizesNaNInfinityAndNegativeValuesBeforeSaving() {
        val vm = IronPulseViewModel(app)
        val store = LocalStore(app)

        vm.logQuickMacros(
            name = "   ",
            calories = -500,
            protein = Double.NaN,
            carbs = Double.POSITIVE_INFINITY,
            fat = -12.5,
            mealSlot = "",
            fiber = Double.NEGATIVE_INFINITY,
        )

        val entry = vm.nutritionLogs.value.first()
        assertEquals("Quick Entry", entry.name)
        assertEquals("snacks", entry.mealSlot)
        assertEquals("quick_add", entry.source)
        assertEquals(0, entry.calories)
        assertEquals(0.0, entry.proteinGrams, 0.01)
        assertEquals(0.0, entry.carbsGrams, 0.01)
        assertEquals(0.0, entry.fatGrams, 0.01)
        assertEquals(0.0, entry.fiberGrams, 0.01)

        // Persisted JSON must be valid and round-trippable (no NaN/Infinity in JSON!)
        vm.flushWrites() // saves run on a background thread
        val persisted = store.loadNutritionLogs()
        assertEquals(1, persisted.size)
        assertEquals(0, persisted[0].calories)
        assertTrue(persisted[0].proteinGrams.isFinite())
        assertTrue(persisted[0].carbsGrams.isFinite())
        assertTrue(persisted[0].fatGrams.isFinite())
        assertTrue(persisted[0].fiberGrams.isFinite())
    }
}
