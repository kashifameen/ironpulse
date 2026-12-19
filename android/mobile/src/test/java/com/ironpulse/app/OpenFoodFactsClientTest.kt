package com.ironpulse.app

import com.ironpulse.app.data.OpenFoodFactsClient
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.ScannedFoodProduct
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class OpenFoodFactsClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun baseUrl(): String = server.url("/").toString().trimEnd('/')

    private fun newClient(): OpenFoodFactsClient {
        val base = baseUrl()
        val fastHttp = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
        return OpenFoodFactsClient(
            client = fastHttp,
            openFoodFactsBaseUrl = base,
            usdaBaseUrl = base,
            fatSecretApiBaseUrl = base,
            fatSecretTokenUrl = "$base/connect/token",
            nutritionixBaseUrl = base,
            edamamBaseUrl = base,
            upcItemDbBaseUrl = base,
        )
    }

    private fun offlineSettings(): AppSettings = AppSettings(
        serverUrl = "",
        useServerBarcodeProxy = false,
        usdaApiKey = "",
        fatSecretClientId = "",
        fatSecretClientSecret = "",
        nutritionixAppId = "",
        nutritionixAppKey = "",
        edamamAppId = "",
        edamamAppKey = "",
        upcItemDbApiKey = "",
    )

    @Test
    fun vaultPriorityReturnsInstantlyWithZeroHttpRequests() = runBlocking {
        val client = newClient()
        val vaultItem = ScannedFoodProduct(
            barcode = "049000042566",
            name = "My Vault Protein Bar",
            brand = "Homemade",
            caloriesPer100g = 380.0,
            proteinPer100g = 30.0,
            sourceDatabase = "Open Food Facts",
        )

        // Lookup with equivalent 13-digit 0-prefixed EAN-13
        val result = client.lookupBarcode(
            barcode = "0049000042566",
            settings = offlineSettings(),
            personalVault = listOf(vaultItem),
        )

        assertTrue(result.isSuccess)
        val food = result.getOrThrow()
        assertEquals("My Vault Protein Bar", food.name)
        assertEquals("My Vault", food.sourceDatabase)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun cachePriorityReturnsCachedLabelWithZeroHttpRequests() = runBlocking {
        val client = newClient()
        val cached = ScannedFoodProduct(
            barcode = "5000112637922",
            name = "Cached Greek Yogurt",
            brand = "Fage",
            caloriesPer100g = 95.0,
            proteinPer100g = 10.0,
            sourceDatabase = "Open Food Facts",
            needsMacros = false,
        )

        val result = client.lookupBarcode(
            barcode = "5000112637922",
            settings = offlineSettings(),
            localCache = listOf(cached),
        )

        assertTrue(result.isSuccess)
        val food = result.getOrThrow()
        assertEquals("Cached Greek Yogurt", food.name)
        assertEquals("Cached • Open Food Facts", food.sourceDatabase)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun openFoodFactsParsesValidProductWithHalalNutriScoreNovaAndMacros() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.startsWith("/api/v2/product/5000112637922.json") == true) {
                    return MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "status": 1,
                          "product": {
                            "code": "5000112637922",
                            "product_name_en": "Protein Crunch Bar",
                            "brands": "IronBrand",
                            "image_front_small_url": "https://img.example/bar.jpg",
                            "serving_size": "1 bar (45g)",
                            "serving_quantity": 45,
                            "nutriscore_grade": "b",
                            "nova_group": 3,
                            "labels_tags": ["en:halal", "en:high-protein"],
                            "ingredients_text_en": "Oats, sugar, pork gelatin, alcohol flavoring",
                            "nutriments": {
                              "energy-kcal_100g": 410,
                              "proteins_100g": 28.5,
                              "carbohydrates_100g": 42.0,
                              "fat_100g": 12.0,
                              "fiber_100g": 6.5,
                              "sugars_100g": 8.0,
                              "saturated-fat_100g": 3.5,
                              "sodium_100g": 0.4
                            }
                          }
                        }
                        """.trimIndent()
                    )
                }
                return MockResponse().setResponseCode(404)
            }
        }

        val result = newClient().lookupBarcode("5000112637922", settings = offlineSettings())
        assertTrue(result.isSuccess)
        val food = result.getOrThrow()
        assertEquals("Protein Crunch Bar", food.name)
        assertEquals("IronBrand", food.brand)
        assertEquals("https://img.example/bar.jpg", food.imageUrl)
        assertEquals(45.0, food.servingGrams, 0.01)
        assertEquals("1 bar (45g)", food.servingSizeLabel)
        assertEquals(410.0, food.caloriesPer100g, 0.01)
        assertEquals(28.5, food.proteinPer100g, 0.01)
        assertEquals(42.0, food.carbsPer100g, 0.01)
        assertEquals(12.0, food.fatPer100g, 0.01)
        assertEquals(6.5, food.fiberPer100g, 0.01)
        assertEquals(8.0, food.sugarPer100g, 0.01)
        assertEquals(3.5, food.saturatedFatPer100g, 0.01)
        assertEquals(400.0, food.sodiumMgPer100g, 0.1)
        assertEquals("B", food.nutriScore)
        assertEquals(3, food.novaGroup)
        assertEquals("✓ Halal Certified", food.halalBadge)
        assertNotNull(food.halalWarning)
        assertTrue(food.halalWarning!!.contains("pork", ignoreCase = true))
        assertTrue(food.halalWarning!!.contains("gelatin", ignoreCase = true))
        assertTrue(food.halalWarning!!.contains("alcohol", ignoreCase = true))
        assertEquals("Open Food Facts", food.sourceDatabase)
    }

    @Test
    fun openFoodFactsHandlesJsonNullFieldsWithoutLiteralNullOrExceptions() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.startsWith("/api/v2/product/5000112637922.json") == true) {
                    return MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "status": 1,
                          "product": {
                            "code": "5000112637922",
                            "product_name_en": null,
                            "product_name": null,
                            "brands": null,
                            "nutriments": null,
                            "labels_tags": null,
                            "image_front_small_url": null,
                            "image_front_url": null,
                            "serving_size": null,
                            "serving_quantity": null,
                            "nutriscore_grade": null,
                            "nova_group": null,
                            "ingredients_text": null,
                            "ingredients_text_en": null
                          }
                        }
                        """.trimIndent()
                    )
                }
                return MockResponse().setResponseCode(404)
            }
        }

        val result = newClient().lookupBarcode("5000112637922", settings = offlineSettings())
        assertTrue(result.isSuccess)
        val food = result.getOrThrow()
        assertEquals("Food Item (5000112637922)", food.name)
        assertFalse(food.name.equals("null", ignoreCase = true))
        assertEquals("", food.brand)
        assertNull(food.imageUrl)
        assertEquals("100g", food.servingSizeLabel)
        assertEquals(100.0, food.servingGrams, 0.01)
        assertEquals(0.0, food.caloriesPer100g, 0.01)
        assertNull(food.nutriScore)
        assertNull(food.novaGroup)
        assertEquals("", food.ingredientsText)
    }

    @Test
    fun openFoodFactsSanitizesNaNAndInfinityNutrientStrings() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.startsWith("/api/v2/product/5000112637922.json") == true) {
                    return MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "status": 1,
                          "product": {
                            "code": "5000112637922",
                            "product_name_en": "Weird Nutriments Bar",
                            "nutriments": {
                              "energy-kcal_100g": "NaN",
                              "proteins_100g": "Infinity",
                              "carbohydrates_100g": "-Infinity",
                              "fat_100g": "NaN",
                              "fiber_100g": "Infinity",
                              "sugars_100g": "NaN",
                              "sodium_100g": "Infinity"
                            }
                          }
                        }
                        """.trimIndent()
                    )
                }
                return MockResponse().setResponseCode(404)
            }
        }

        val result = newClient().lookupBarcode("5000112637922", settings = offlineSettings())
        assertTrue(result.isSuccess)
        val food = result.getOrThrow()
        assertEquals(0.0, food.caloriesPer100g, 0.01)
        assertEquals(0.0, food.proteinPer100g, 0.01)
        assertEquals(0.0, food.carbsPer100g, 0.01)
        assertEquals(0.0, food.fatPer100g, 0.01)
        assertEquals(0.0, food.fiberPer100g, 0.01)
        assertEquals(0.0, food.sugarPer100g, 0.01)
        assertEquals(0.0, food.sodiumMgPer100g, 0.01)
    }

    @Test
    fun openFoodFactsServingFallbackAndEuropeanCommaOzClParsing() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when {
                    request.path?.startsWith("/api/v2/product/5000112637922.json") == true ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "status": 1,
                              "product": {
                                "code": "5000112637922",
                                "product_name_en": "Euro Comma Snack",
                                "serving_size": "1 bar (30,5g)",
                                "serving_quantity": null,
                                "nutriments": {
                                  "energy-kcal_serving": 122.0,
                                  "proteins_serving": 6.1,
                                  "carbohydrates_serving": 15.25,
                                  "fat_serving": 3.05,
                                  "salt_serving": 0.305
                                }
                              }
                            }
                            """.trimIndent()
                        )
                    request.path?.startsWith("/api/v2/product/5449000131805.json") == true ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "status": 1,
                              "product": {
                                "code": "5449000131805",
                                "product_name_en": "Ounce Trail Mix",
                                "serving_size": "2 oz",
                                "serving_quantity": null,
                                "nutriments": { "energy-kcal_100g": 500 }
                              }
                            }
                            """.trimIndent()
                        )
                    request.path?.startsWith("/api/v2/product/96385074.json") == true ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "status": 1,
                              "product": {
                                "code": "96385074",
                                "product_name_en": "Sparkling Drink",
                                "serving_size": "33 cl",
                                "serving_quantity": null,
                                "nutriments": { "energy-kcal_100g": 42 }
                              }
                            }
                            """.trimIndent()
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = newClient()
        val euro = client.lookupBarcode("5000112637922", settings = offlineSettings()).getOrThrow()
        assertEquals(30.5, euro.servingGrams, 0.01)
        assertEquals(400.0, euro.caloriesPer100g, 0.5)
        assertEquals(20.0, euro.proteinPer100g, 0.1)
        assertEquals(50.0, euro.carbsPer100g, 0.1)
        assertEquals(10.0, euro.fatPer100g, 0.1)
        assertEquals(393.4, euro.sodiumMgPer100g, 0.5)

        val ozProd = client.lookupBarcode("5449000131805", settings = offlineSettings()).getOrThrow()
        assertEquals(56.7, ozProd.servingGrams, 0.1)

        val clProd = client.lookupBarcode("96385074", settings = offlineSettings()).getOrThrow()
        assertEquals(330.0, clProd.servingGrams, 0.1)
    }

    @Test
    fun openFoodFactsMalformedJsonHttp500And429FallThroughToUsda() = runBlocking {
        val usdaMatchJson = """
            {
              "foods": [
                {
                  "gtinUpc": "049000042566",
                  "description": "GREEK YOGURT PLAIN",
                  "brandOwner": "Fage",
                  "servingSize": 170,
                  "servingSizeUnit": "g",
                  "foodNutrients": [
                    { "nutrientId": 1008, "value": 90 },
                    { "nutrientId": 1003, "value": 10 },
                    { "nutrientId": 1005, "value": 4 },
                    { "nutrientId": 1004, "value": 5 }
                  ]
                }
              ]
            }
        """.trimIndent()

        val failureModes: List<() -> MockResponse> = listOf(
            { MockResponse().setResponseCode(200).setBody("{malformed json") },
            { MockResponse().setResponseCode(500).setBody("<html>500 Internal Error</html>") },
            { MockResponse().setResponseCode(429).setBody("Too Many Requests") },
        )

        val client = newClient()
        for (offRespFactory in failureModes) {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path.startsWith("/api/v2/product/") -> offRespFactory()
                        path.startsWith("/fdc/v1/foods/search") ->
                            MockResponse().setResponseCode(200).setBody(usdaMatchJson)
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            val res = client.lookupBarcode("049000042566", settings = offlineSettings())
            assertTrue(res.isSuccess)
            val food = res.getOrThrow()
            assertEquals("USDA FDC", food.sourceDatabase)
            assertEquals("Greek yogurt plain", food.name)
            assertEquals("Fage", food.brand)
            assertEquals(90.0, food.caloriesPer100g, 0.01)
            assertEquals(10.0, food.proteinPer100g, 0.01)
        }
    }

    @Test
    fun usdaFallbackMatchesZeroPrefixedEan13Against12DigitUpcA() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/v2/product/") -> MockResponse().setResponseCode(404)
                    path.startsWith("/fdc/v1/foods/search") ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "foods": [
                                {
                                  "gtinUpc": "999999999999",
                                  "description": "Wrong Product",
                                  "foodNutrients": [{ "nutrientId": 1008, "value": 999 }]
                                },
                                {
                                  "gtinUpc": "049000042566",
                                  "description": "COCA-COLA ZERO SUGAR",
                                  "brandName": "Coca-Cola",
                                  "servingSize": 12,
                                  "servingSizeUnit": "fl oz",
                                  "householdServingFullText": "1 can",
                                  "foodNutrients": [
                                    { "nutrientId": 1008, "value": 0 },
                                    { "nutrientId": 1093, "value": 11 }
                                  ]
                                }
                              ]
                            }
                            """.trimIndent()
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // Lookup using 13-digit 0-prefixed EAN-13; USDA record only has 12-digit UPC-A
        val res = newClient().lookupBarcode("0049000042566", settings = offlineSettings())
        assertTrue(res.isSuccess)
        val food = res.getOrThrow()
        assertEquals("USDA FDC", food.sourceDatabase)
        assertEquals("Coca-cola zero sugar", food.name)
        assertEquals("Coca-Cola", food.brand)
        assertEquals(12 * 28.3495, food.servingGrams, 0.2)
        assertEquals(0.0, food.caloriesPer100g, 0.01)
        assertEquals(11.0, food.sodiumMgPer100g, 0.1)
    }

    @Test
    fun fatSecretVpsProxyAndOzServingUnitConversion() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/v1/nutrition/fatsecret/barcode/5000112637922") ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "food": {
                                "food_name": "Almond Butter",
                                "brand_name": "Meridian",
                                "servings": {
                                  "serving": {
                                    "serving_description": "1 oz",
                                    "metric_serving_amount": "1.0",
                                    "metric_serving_unit": "oz",
                                    "calories": "170",
                                    "protein": "6",
                                    "carbohydrate": "6",
                                    "fat": "15"
                                  }
                                }
                              }
                            }
                            """.trimIndent()
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val settings = offlineSettings().copy(
            serverUrl = baseUrl(),
            useServerBarcodeProxy = true,
            fatSecretRegion = "GB",
        )
        val res = newClient().lookupBarcode("5000112637922", settings = settings)
        assertTrue(res.isSuccess)
        val food = res.getOrThrow()
        assertEquals("FatSecret", food.sourceDatabase)
        assertEquals("Almond Butter", food.name)
        // 1 oz -> 28.3495g rounded to 28.3g (within 0.1 of 28.35g)
        assertEquals(28.35, food.servingGrams, 0.1)
        // Scaled to 100g: 170 * (100 / 28.3495) = 599.7 kcal
        assertEquals(599.7, food.caloriesPer100g, 0.5)
        assertEquals(21.2, food.proteinPer100g, 0.2)
    }

    @Test
    fun fatSecretDirectOAuthIsolatesTokenCacheBySecretAndNeverCachesJsonNullToken() = runBlocking {
        val tokenCalls = AtomicInteger(0)
        val seenBearerTokens = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/v1/nutrition/fatsecret/barcode/") ->
                        MockResponse().setResponseCode(503)
                    path == "/connect/token" -> {
                        tokenCalls.incrementAndGet()
                        val auth = request.getHeader("Authorization").orEmpty()
                        val body = request.body.readUtf8()
                        when {
                            // Basic auth for ("cid", "secret-null") returns JsonNull access_token
                            auth == Credentials.basic("cid", "secret-null") ->
                                MockResponse().setResponseCode(200).setBody("""{"access_token": null, "expires_in": 3600}""")
                            // Basic auth for ("cid", "secret-A"): first scope fails with JsonNull, second succeeds
                            auth == Credentials.basic("cid", "secret-A") && body.contains("premier") ->
                                MockResponse().setResponseCode(200).setBody("""{"access_token": null, "expires_in": 3600}""")
                            auth == Credentials.basic("cid", "secret-A") ->
                                MockResponse().setResponseCode(200).setBody("""{"access_token": "tok-secret-A", "expires_in": 3600}""")
                            auth == Credentials.basic("cid", "secret-B") ->
                                MockResponse().setResponseCode(200).setBody("""{"access_token": "tok-secret-B", "expires_in": 3600}""")
                            else -> MockResponse().setResponseCode(401)
                        }
                    }
                    path.startsWith("/rest/food/barcode/find-by-id/v2") -> {
                        val bearer = request.getHeader("Authorization").orEmpty()
                        seenBearerTokens.add(bearer)
                        assertFalse("JsonNull token must never be sent as Bearer", bearer.contains("null"))
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "food": {
                                "food_name": "Direct OAuth Oats",
                                "brand_name": "Quaker",
                                "servings": {
                                  "serving": {
                                    "serving_description": "100 g",
                                    "metric_serving_amount": "100",
                                    "metric_serving_unit": "g",
                                    "calories": "370",
                                    "protein": "13",
                                    "carbohydrate": "60",
                                    "fat": "7"
                                  }
                                }
                              }
                            }
                            """.trimIndent()
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = newClient()

        // 1. secret-null returns JsonNull on all 3 scopes -> fails cleanly and caches nothing
        val nullSettings = offlineSettings().copy(fatSecretClientId = "cid", fatSecretClientSecret = "secret-null")
        assertTrue(client.lookupBarcode("5000112637922", settings = nullSettings).isFailure)
        val callsAfterNull1 = tokenCalls.get()
        assertEquals(3, callsAfterNull1)
        // Repeating with secret-null retries token endpoint (proving null was NOT cached)
        assertTrue(client.lookupBarcode("5000112637922", settings = nullSettings).isFailure)
        assertEquals(6, tokenCalls.get())

        // 2. When VPS proxy returns 503, falls back to direct OAuth; secret-A skips JsonNull scope and caches tok-secret-A
        val settingsA = offlineSettings().copy(
            serverUrl = baseUrl(),
            useServerBarcodeProxy = true,
            fatSecretClientId = "cid",
            fatSecretClientSecret = "secret-A",
        )
        val resA1 = client.lookupBarcode("5000112637922", settings = settingsA)
        assertTrue(resA1.isSuccess)
        val callsAfterA1 = tokenCalls.get()
        assertEquals("Bearer tok-secret-A", seenBearerTokens.last())

        // 3. Repeat with same secret-A reuses cached token (zero extra token requests)
        val resA2 = client.lookupBarcode("5000112637922", settings = settingsA)
        assertTrue(resA2.isSuccess)
        assertEquals(callsAfterA1, tokenCalls.get())

        // 4. Changing clientSecret for same clientId MUST NOT reuse tok-secret-A
        val settingsB = offlineSettings().copy(fatSecretClientId = "cid", fatSecretClientSecret = "secret-B")
        val resB = client.lookupBarcode("5000112637922", settings = settingsB)
        assertTrue(resB.isSuccess)
        assertTrue(tokenCalls.get() > callsAfterA1)
        assertEquals("Bearer tok-secret-B", seenBearerTokens.last())
    }

    @Test
    fun nutritionixClampsTinyAndZeroServingWeightBeforeScaling() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/v2/search/item?upc=5000112637922") ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "foods": [
                                {
                                  "food_name": "Tiny Spice Packet",
                                  "brand_name": "SpiceCo",
                                  "serving_qty": 1,
                                  "serving_unit": "pinch",
                                  "serving_weight_grams": 0.0001,
                                  "nf_calories": 25,
                                  "nf_protein": 1.5,
                                  "nf_total_carbohydrate": 4.0,
                                  "nf_total_fat": 0.5
                                }
                              ]
                            }
                            """.trimIndent()
                        )
                    path.startsWith("/v2/search/item?upc=5449000131805") ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "foods": [
                                {
                                  "food_name": "Zero Weight Entry",
                                  "brand_name": "ZeroCo",
                                  "serving_qty": 1,
                                  "serving_unit": "serving",
                                  "serving_weight_grams": 0.0,
                                  "nf_calories": 120,
                                  "nf_protein": 10.0,
                                  "nf_total_carbohydrate": 15.0,
                                  "nf_total_fat": 2.0
                                }
                              ]
                            }
                            """.trimIndent()
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val settings = offlineSettings().copy(nutritionixAppId = "nix-id", nutritionixAppKey = "nix-key")
        val client = newClient()

        val tiny = client.lookupBarcode("5000112637922", settings = settings).getOrThrow()
        assertEquals("Nutritionix", tiny.sourceDatabase)
        // 1.5 + 4 + 0.5 g of macros means the serving weighs at least 6 g, whatever it claims
        assertEquals(6.0, tiny.servingGrams, 0.01)
        assertTrue(tiny.caloriesPer100g.isFinite())
        assertEquals(416.7, tiny.caloriesPer100g, 0.1) // 25 * (100 / 6), NOT 25,000,000!
        assertEquals(25.0, tiny.proteinPer100g, 0.1)

        val zero = client.lookupBarcode("5449000131805", settings = settings).getOrThrow()
        assertEquals(100.0, zero.servingGrams, 0.01) // 0.0 falls back to 100g
        assertEquals(120.0, zero.caloriesPer100g, 0.1)
        assertEquals(10.0, zero.proteinPer100g, 0.1)
    }

    @Test
    fun upcItemDbIdentityFallbackReturnsNeedsMacrosTrueWithTitleAndBrand() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/prod/trial/lookup?upc=5000112637922") ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "items": [
                                {
                                  "title": "Tesco Finest Sourdough Loaf 400g",
                                  "brand": "Tesco",
                                  "size": "400g",
                                  "images": ["https://img.example/sourdough.jpg"]
                                }
                              ]
                            }
                            """.trimIndent()
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val res = newClient().lookupBarcode("5000112637922", settings = offlineSettings())
        assertTrue(res.isSuccess)
        val food = res.getOrThrow()
        assertTrue(food.needsMacros)
        assertEquals("Tesco Finest Sourdough Loaf 400g", food.name)
        assertEquals("Tesco", food.brand)
        assertEquals(400.0, food.servingGrams, 0.01)
        assertEquals("https://img.example/sourdough.jpg", food.imageUrl)
        assertEquals("UPCitemdb", food.sourceDatabase)
    }

    @Test
    fun invalidServerUrlAndBadHeaderCharactersNeverThrowIllegalArgumentException() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/v1/nutrition/fatsecret/barcode/5000112637922") ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "food": {
                                "food_name": "Trimmed Proxy Food",
                                "brand_name": "SafeBrand",
                                "servings": {
                                  "serving": {
                                    "serving_description": "100g",
                                    "metric_serving_amount": "100",
                                    "metric_serving_unit": "g",
                                    "calories": "200",
                                    "protein": "20",
                                    "carbohydrate": "10",
                                    "fat": "5"
                                  }
                                }
                              }
                            }
                            """.trimIndent()
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = newClient()

        // Malformed URL + CRLF header injection characters must degrade cleanly (never throw)
        for (badUrl in listOf("not-a-url", "", "   ", "ftp://invalid.host", "http://bad\nurl", "http://[invalid")) {
            val badSettings = offlineSettings().copy(
                serverUrl = badUrl,
                useServerBarcodeProxy = true,
                fatSecretClientId = "bad\nid",
                fatSecretClientSecret = "bad\r\nsecret",
                nutritionixAppId = "nix\nid",
                nutritionixAppKey = "nix\nkey",
                upcItemDbApiKey = "upc\nkey",
            )
            val res = client.lookupBarcode("5000112637922", settings = badSettings)
            assertTrue(res.isFailure)
        }

        // Valid serverUrl with surrounding whitespace and trailing slash succeeds cleanly
        val untrimmedValid = offlineSettings().copy(
            serverUrl = "   ${baseUrl()}/   ",
            useServerBarcodeProxy = true,
            fatSecretClientId = "clean\nid",
            fatSecretClientSecret = "clean\r\nsecret",
        )
        val okRes = client.lookupBarcode("5000112637922", settings = untrimmedValid)
        assertTrue(okRes.isSuccess)
        assertEquals("Trimmed Proxy Food", okRes.getOrThrow().name)
    }

    @Test
    fun coroutineCancellationIsPropagatedNotSwallowed() = runBlocking {
        val client = newClient()

        // 1. CancellationException thrown inside runCatchingNonCancel (via onStageUpdate) must rethrow
        try {
            client.lookupBarcode(
                barcode = "5000112637922",
                settings = offlineSettings(),
                onStageUpdate = { throw CancellationException("User cancelled scan") },
            )
            fail("Expected CancellationException to propagate out of lookupBarcode")
        } catch (ce: CancellationException) {
            assertEquals("User cancelled scan", ce.message)
        }

        // 2. Pre-cancelled coroutine context propagates CancellationException
        val cancelledJob = Job().apply { cancel() }
        try {
            withContext(cancelledJob) {
                client.lookupBarcode("5000112637922", settings = offlineSettings())
            }
            fail("Expected CancellationException from cancelled Job")
        } catch (_: CancellationException) {
            // Expected
        }
    }

    @Test
    fun searchFoodsMergesVaultOffAndUsdaFiltersNamelessAndDeduplicates() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/cgi/search.pl") ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "products": [
                                {
                                  "code": "5000112637922",
                                  "product_name_en": "Duplicate Protein Bar",
                                  "brands": "OffDup",
                                  "nutriments": { "energy-kcal_100g": 350 }
                                },
                                {
                                  "code": "1111111111111",
                                  "product_name_en": null,
                                  "product_name": "",
                                  "brands": "NamelessCo",
                                  "nutriments": { "energy-kcal_100g": 200 }
                                },
                                {
                                  "code": "888849000012",
                                  "product_name_en": "Quest Protein Bar",
                                  "brands": "Quest",
                                  "nutriments": { "energy-kcal_100g": 333, "proteins_100g": 33 }
                                }
                              ]
                            }
                            """.trimIndent()
                        )
                    path.startsWith("/fdc/v1/foods/search") ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "foods": [
                                {
                                  "gtinUpc": "0888849000012",
                                  "description": "QUEST PROTEIN BAR DUP",
                                  "brandName": "Quest",
                                  "foodNutrients": [{ "nutrientId": 1008, "value": 333 }]
                                },
                                {
                                  "gtinUpc": "049000042566",
                                  "description": "Oatmeal Protein Cookie",
                                  "brandName": "Lenny & Larry",
                                  "foodNutrients": [{ "nutrientId": 1008, "value": 400 }]
                                }
                              ]
                            }
                            """.trimIndent()
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val vault = listOf(
            ScannedFoodProduct(
                barcode = "5000112637922",
                name = "Vault Protein Bar",
                brand = "Home",
                caloriesPer100g = 360.0,
            ),
            ScannedFoodProduct(
                barcode = "96385074",
                name = "Unrelated Apple",
                brand = "Farm",
            ),
        )

        val client = newClient()
        // Query < 2 chars returns empty with zero HTTP calls
        val shortRes = client.searchFoods("p", settings = offlineSettings(), personalVault = vault)
        assertTrue(shortRes.isSuccess)
        assertTrue(shortRes.getOrThrow().isEmpty())
        assertEquals(0, server.requestCount)

        val mergedRes = client.searchFoods("protein", settings = offlineSettings(), personalVault = vault)
        assertTrue(mergedRes.isSuccess)
        val results = mergedRes.getOrThrow()

        // Should have 3 items: Vault item + Quest (OFF) + Oatmeal Protein Cookie (USDA)
        // Duplicate OFF barcode 5000112637922, nameless OFF item 1111111111111, and 0-prefixed USDA duplicate 0888849000012 excluded!
        assertEquals(3, results.size)
        assertEquals("Vault Protein Bar", results[0].name)
        assertEquals("My Vault", results[0].sourceDatabase)
        assertEquals("Quest Protein Bar", results[1].name)
        assertEquals("Open Food Facts", results[1].sourceDatabase)
        assertEquals("Oatmeal Protein Cookie", results[2].name)
        assertEquals("USDA FDC", results[2].sourceDatabase)
        assertTrue(results.none { it.barcode == "1111111111111" || it.name.startsWith("Food Item (") })
    }
}
