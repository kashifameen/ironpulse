package com.ironpulse.app.data

import com.ironpulse.app.data.NutritionEngine.MIN_SERVING_GRAMS
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.FoodServing
import com.ironpulse.shared.ScannedFoodProduct
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Multi-Database Food & Barcode Waterfall Engine.
 *
 * Cascade order for barcode scans:
 * 1. Personal Barcode Vault (user-created / edited / OCR-scanned barcoded foods — 0 ms offline)
 * 2. Local Offline Barcode Cache (recently scanned products — 0 ms offline)
 * 3. Open Food Facts v2 (4M+ UK, EU & Global products — free, no key required)
 * 4. USDA FoodData Central (400K+ Branded & Foundation foods — free DEMO_KEY or personal key)
 * 5. FatSecret Platform API (1.9M+ UK/Global supermarket barcodes — via VPS proxy or OAuth2 keys)
 * 6. Nutritionix API v2 (800K+ branded & restaurant items — optional App ID + Key)
 * 7. Edamam Food Database API v2 (900K+ foods — optional App ID + Key)
 * 8. UPCitemdb Fallback (free 100/day product name/brand/photo lookup -> prompts Label OCR!)
 */
/** FatSecret extras available with the keys in use. */
data class FoodAddOns(
    val suggestions: Boolean = false,
    val describe: Boolean = false,
    val photo: Boolean = false,
)

class OpenFoodFactsClient(
    client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val openFoodFactsBaseUrl: String = DEFAULT_OFF_BASE_URL,
    private val usdaBaseUrl: String = DEFAULT_USDA_BASE_URL,
    private val fatSecretApiBaseUrl: String = DEFAULT_FATSECRET_API_BASE_URL,
    private val fatSecretTokenUrl: String = DEFAULT_FATSECRET_TOKEN_URL,
    private val nutritionixBaseUrl: String = DEFAULT_NUTRITIONIX_BASE_URL,
    private val edamamBaseUrl: String = DEFAULT_EDAMAM_BASE_URL,
    private val upcItemDbBaseUrl: String = DEFAULT_UPCITEMDB_BASE_URL,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val http: OkHttpClient = client

    /** Recognising a meal takes the server up to ~30 s, far longer than a barcode lookup. */
    private val slowHttp: OkHttpClient by lazy {
        client.newBuilder()
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private val tokenLock = Any()
    private val fatSecretTokenCache = HashMap<String, Pair<String, Long>>()

    suspend fun lookupBarcode(
        barcode: String,
        settings: AppSettings = AppSettings(),
        personalVault: List<ScannedFoodProduct> = emptyList(),
        localCache: List<ScannedFoodProduct> = emptyList(),
        onStageUpdate: ((String) -> Unit)? = null,
    ): Result<ScannedFoodProduct> = withContext(Dispatchers.IO) {
        runCatchingNonCancel {
            val clean = BarcodeNormalizer.cleanDigits(barcode)
            if (clean.length < 6) error("Enter a valid barcode (at least 6 digits)")
            val candidates = BarcodeNormalizer.candidateBarcodes(clean)
            if (candidates.isEmpty()) error("Enter a valid barcode (at least 6 digits)")

            // 1. Personal Barcode Vault (instant offline, overrides online DBs)
            personalVault.firstOrNull { item -> BarcodeNormalizer.matchesSameGtin(item.barcode, clean) }
                ?.let { return@runCatchingNonCancel it.copy(sourceDatabase = "My Vault") }

            // 2. Local Offline Cache (instant offline repeat scans)
            localCache.firstOrNull { item -> !item.needsMacros && BarcodeNormalizer.matchesSameGtin(item.barcode, clean) }
                ?.let { return@runCatchingNonCancel it.copy(sourceDatabase = "Cached • ${it.sourceDatabase.removePrefix("Cached • ")}") }

            // 3. Open Food Facts v2 (World endpoint + network/5xx fallback across normalized EAN-13/UPC-A/UPC-E candidates)
            onStageUpdate?.invoke("Searching Open Food Facts (4M+ foods)...")
            lookupOpenFoodFacts(candidates)?.let { return@runCatchingNonCancel it }

            // 4. USDA FoodData Central (Branded Foods — works out-of-the-box with DEMO_KEY or user key!)
            onStageUpdate?.invoke("Checking USDA FoodData Central...")
            lookupUsdaBarcode(candidates, settings.usdaApiKey.trim())?.let { return@runCatchingNonCancel it }

            // 5. FatSecret Platform API (UK/Global supermarket barcodes via VPS proxy or direct OAuth2)
            val hasFatSecretDirect = sanitizeHeaderValue(settings.fatSecretClientId).isNotEmpty() &&
                sanitizeHeaderValue(settings.fatSecretClientSecret).isNotEmpty()
            val canTryFatSecretProxy = settings.useServerBarcodeProxy && sanitizeBaseUrl(settings.serverUrl) != null
            if (hasFatSecretDirect || canTryFatSecretProxy) {
                onStageUpdate?.invoke("Checking FatSecret Global DB...")
                lookupFatSecretBarcode(clean, settings)?.let { return@runCatchingNonCancel it }
            }

            // 6. Nutritionix API v2 (when configured)
            val nixId = sanitizeHeaderValue(settings.nutritionixAppId)
            val nixKey = sanitizeHeaderValue(settings.nutritionixAppKey)
            if (nixId.isNotEmpty() && nixKey.isNotEmpty()) {
                onStageUpdate?.invoke("Checking Nutritionix Branded DB...")
                lookupNutritionixBarcode(candidates, nixId, nixKey)
                    ?.let { return@runCatchingNonCancel it }
            }

            // 7. Edamam Food Database API v2 (when configured)
            val edId = settings.edamamAppId.trim()
            val edKey = settings.edamamAppKey.trim()
            if (edId.isNotEmpty() && edKey.isNotEmpty()) {
                onStageUpdate?.invoke("Checking Edamam Food DB...")
                lookupEdamamBarcode(candidates, edId, edKey)
                    ?.let { return@runCatchingNonCancel it }
            }

            // 8. UPCitemdb Free Product Identification Fallback (gets product Name, Brand & Photo for quick Label OCR!)
            onStageUpdate?.invoke("Checking UPCitemdb retail catalog...")
            lookupUpcItemDb(candidates, settings.upcItemDbApiKey.trim())?.let { return@runCatchingNonCancel it }

            error("Barcode $clean wasn't in our connected databases yet — tap 'Scan Nutrition Label (OCR)' to capture & save it forever!")
        }
    }

    /**
     * Parallel Multi-Source Food Search (Personal Vault + Open Food Facts + USDA FDC + Nutritionix + Edamam).
     */
    suspend fun searchFoods(
        query: String,
        settings: AppSettings = AppSettings(),
        personalVault: List<ScannedFoodProduct> = emptyList(),
    ): Result<List<ScannedFoodProduct>> = withContext(Dispatchers.IO) {
        runCatchingNonCancel {
            val q = query.trim()
            if (q.length < 2) return@runCatchingNonCancel emptyList()

            val vaultMatches = personalVault.filter {
                it.name.contains(q, ignoreCase = true) || it.brand.contains(q, ignoreCase = true)
            }.map { it.copy(sourceDatabase = "My Vault") }

            val nixId = sanitizeHeaderValue(settings.nutritionixAppId)
            val nixKey = sanitizeHeaderValue(settings.nutritionixAppKey)
            val edId = settings.edamamAppId.trim()
            val edKey = settings.edamamAppKey.trim()

            coroutineScope {
                val offDeferred = async { runCatchingNonCancel { searchOpenFoodFacts(q) }.getOrDefault(emptyList()) }
                val usdaDeferred = async { runCatchingNonCancel { searchUsdaFoods(q, settings.usdaApiKey.trim()) }.getOrDefault(emptyList()) }
                val fsDeferred = async {
                    val viaProxy = if (settings.useServerBarcodeProxy && sanitizeBaseUrl(settings.serverUrl) != null) {
                        runCatchingNonCancel { searchFatSecretViaProxy(q, settings) }.getOrDefault(emptyList())
                    } else emptyList()
                    // With the proxy off or empty-handed, the app's own FatSecret keys are used directly.
                    viaProxy.ifEmpty {
                        runCatchingNonCancel { searchFatSecretDirect(q, settings) }.getOrDefault(emptyList())
                    }
                }
                val nixDeferred = async {
                    if (nixId.isNotEmpty() && nixKey.isNotEmpty()) {
                        runCatchingNonCancel { searchNutritionixFoods(q, nixId, nixKey) }
                            .getOrDefault(emptyList())
                    } else emptyList()
                }
                val edamamDeferred = async {
                    if (edId.isNotEmpty() && edKey.isNotEmpty()) {
                        runCatchingNonCancel { searchEdamamFoods(q, edId, edKey) }
                            .getOrDefault(emptyList())
                    } else emptyList()
                }

                val combined = buildList {
                    addAll(vaultMatches)
                    addAll(fsDeferred.await())
                    addAll(offDeferred.await())
                    addAll(usdaDeferred.await())
                    addAll(nixDeferred.await())
                    addAll(edamamDeferred.await())
                }

                // Deduplicate by barcode (if non-empty and non-all-zero) or normalized name+brand
                val seen = HashSet<String>()
                combined.filter { prod ->
                    val strippedBarcode = BarcodeNormalizer.cleanDigits(prod.barcode).trimStart('0')
                    val key = if (strippedBarcode.length >= 6) {
                        "bc:$strippedBarcode"
                    } else {
                        "nm:${prod.name.lowercase().trim()}|${prod.brand.lowercase().trim()}"
                    }
                    seen.add(key)
                }.take(45)
            }
        }
    }

    /**
     * Live diagnostics check for every configured food barcode API provider (shown in Settings).
     */
    suspend fun testProviders(settings: AppSettings): String = withContext(Dispatchers.IO) {
        val sampleBarcode = "5449000131805" // Coca-Cola Zero (UK/EU EAN-13)
        val usSample = "049000042566" // Coca-Cola Zero (US UPC-A)
        val lines = mutableListOf<String>()

        val offOk = lookupOpenFoodFacts(listOf(sampleBarcode)) != null
        lines.add("${if (offOk) "✓" else "✗"} Open Food Facts (4M+ global, free)")

        val usdaKeyLabel = if (settings.usdaApiKey.isNotBlank()) "personal key" else "DEMO_KEY"
        val usdaOk = lookupUsdaBarcode(listOf(usSample, "0$usSample"), settings.usdaApiKey.trim()) != null
        lines.add("${if (usdaOk) "✓" else "⚠"} USDA FoodData Central ($usdaKeyLabel)")

        val fsStatus = checkFatSecretProxyStatus(settings)
        when {
            fsStatus != null -> lines.add(fsStatus)
            sanitizeHeaderValue(settings.fatSecretClientId).isNotEmpty() &&
                sanitizeHeaderValue(settings.fatSecretClientSecret).isNotEmpty() -> {
                val fsOk = lookupFatSecretBarcode(sampleBarcode, settings) != null
                lines.add("${if (fsOk) "✓" else "✗"} FatSecret Platform (${normalizeRegion(settings.fatSecretRegion)})")
            }
            else -> lines.add("○ FatSecret — add Client ID & Secret (or configure on VPS) for 1.9M UK/global foods")
        }

        val nixId = sanitizeHeaderValue(settings.nutritionixAppId)
        val nixKey = sanitizeHeaderValue(settings.nutritionixAppKey)
        if (nixId.isNotEmpty() && nixKey.isNotEmpty()) {
            val nixOk = lookupNutritionixBarcode(listOf(usSample), nixId, nixKey) != null
            lines.add("${if (nixOk) "✓" else "✗"} Nutritionix Branded & Restaurant DB")
        } else {
            lines.add("○ Nutritionix — optional (add App ID & Key)")
        }

        val edId = settings.edamamAppId.trim()
        val edKey = settings.edamamAppKey.trim()
        if (edId.isNotEmpty() && edKey.isNotEmpty()) {
            val edOk = lookupEdamamBarcode(listOf(usSample), edId, edKey) != null
            lines.add("${if (edOk) "✓" else "✗"} Edamam Food Database")
        } else {
            lines.add("○ Edamam — optional (add App ID & Key)")
        }

        val upcOk = lookupUpcItemDb(listOf(usSample), settings.upcItemDbApiKey.trim()) != null
        lines.add("${if (upcOk) "✓" else "⚠"} UPCitemdb Retail Fallback (free 100/day)")

        lines.joinToString("\n")
    }

    // ==================== 1. OPEN FOOD FACTS v2 ====================

    private fun lookupOpenFoodFacts(candidates: List<String>): ScannedFoodProduct? {
        val fields = "code,product_name,product_name_en,brands,image_front_small_url,image_front_url,serving_size,serving_quantity,nutriments,nutriscore_grade,nova_group,labels_tags,ingredients_text,ingredients_text_en"
        val primaryBase = openFoodFactsBaseUrl.trim().trimEnd('/')
        val allowUkFallback = primaryBase.equals(DEFAULT_OFF_BASE_URL, ignoreCase = true)

        for (code in candidates) {
            val (primaryProduct, shouldFallback) = fetchOffProduct(primaryBase, code, fields)
            if (primaryProduct != null) return primaryProduct
            // world.openfoodfacts.org already indexes UK products: only fall back to uk mirror on network/5xx failure.
            if (allowUkFallback && shouldFallback) {
                val (ukProduct, _) = fetchOffProduct("https://uk.openfoodfacts.org", code, fields)
                if (ukProduct != null) return ukProduct
            }
        }
        return null
    }

    private fun fetchOffProduct(host: String, code: String, fields: String): Pair<ScannedFoodProduct?, Boolean> {
        return try {
            val encodedCode = encodeQueryParam(code)
            val url = "$host/api/v2/product/$encodedCode.json?fields=$fields"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.code >= 500) return@use null to true
                if (!resp.isSuccessful) return@use null to false
                val body = resp.body?.string().orEmpty()
                val root = parseJsonObjectOrNull(body) ?: return@use null to false
                val status = root.safeInt("status") ?: 0
                if (status != 1) return@use null to false
                val prod = root.obj("product") ?: return@use null to false
                parseOffProduct(code, prod) to false
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null to true
        }
    }

    private fun searchOpenFoodFacts(query: String): List<ScannedFoodProduct> {
        val encoded = encodeQueryParam(query)
        val base = openFoodFactsBaseUrl.trim().trimEnd('/')
        val url = "$base/cgi/search.pl?search_terms=$encoded&search_simple=1&action=process&json=1&page_size=15" +
            "&fields=code,product_name,product_name_en,brands,image_front_small_url,serving_size,serving_quantity,nutriments,nutriscore_grade,nova_group,labels_tags,ingredients_text,ingredients_text_en"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val body = resp.body?.string().orEmpty()
            val root = parseJsonObjectOrNull(body) ?: return@use emptyList()
            val arr = root.arr("products") ?: return@use emptyList()
            arr.mapNotNull { el ->
                runCatchingNonCancel {
                    val obj = el.asObjectOrNull() ?: return@runCatchingNonCancel null
                    // Skip nameless OFF records so they don't pollute search results as "Food Item (...)"
                    val hasName = obj.str("product_name_en") != null || obj.str("product_name") != null
                    if (!hasName) return@runCatchingNonCancel null
                    val code = obj.str("code").orEmpty()
                    parseOffProduct(code, obj)
                }.getOrNull()
            }
        }
    }

    private fun parseOffProduct(fallbackCode: String, prod: JsonObject): ScannedFoodProduct {
        val code = prod.str("code") ?: fallbackCode
        val name = prod.str("product_name_en")
            ?: prod.str("product_name")
            ?: "Food Item ($code)"
        val brand = prod.str("brands").orEmpty()
        val imageUrl = prod.str("image_front_small_url") ?: prod.str("image_front_url")

        val servingLabel = prod.str("serving_size") ?: "100g"
        val servingQty = (prod.finiteDouble("serving_quantity")?.takeIf { it > 0.0 }
            ?: extractGramsFromServingLabel(servingLabel)
            ?: 100.0).coerceIn(MIN_SERVING_GRAMS, 2000.0)

        val nut = prod.obj("nutriments")

        fun per100(key100: String, keyServing: String, keyPlain: String): Double {
            nut?.finiteDouble(key100)?.let { return it.clampNutrient() }
            nut?.finiteDouble(keyServing)?.let { srvVal ->
                if (servingQty > 0.0) return round1((srvVal / servingQty) * 100.0)
            }
            return (nut?.finiteDouble(keyPlain) ?: 0.0).clampNutrient()
        }

        val kcal100 = (nut?.finiteDouble("energy-kcal_100g")
            ?: nut?.finiteDouble("energy-kcal_serving")?.let { round1((it / servingQty) * 100.0) }
            ?: nut?.finiteDouble("energy-kcal")
            ?: nut?.finiteDouble("energy-kj_100g")?.let { round1(it / 4.184) }
            ?: nut?.finiteDouble("energy-kj_serving")?.let { round1(((it / servingQty) * 100.0) / 4.184) }
            ?: nut?.finiteDouble("energy_100g")?.let { round1(it / 4.184) }
            ?: nut?.finiteDouble("energy_serving")?.let { round1(((it / servingQty) * 100.0) / 4.184) }
            ?: 0.0).clampNutrient()

        val protein100 = per100("proteins_100g", "proteins_serving", "proteins")
        val carbs100 = per100("carbohydrates_100g", "carbohydrates_serving", "carbohydrates")
        val fat100 = per100("fat_100g", "fat_serving", "fat")
        val satFat100 = per100("saturated-fat_100g", "saturated-fat_serving", "saturated-fat")
        val fiber100 = per100("fiber_100g", "fiber_serving", "fiber")
        val sugar100 = per100("sugars_100g", "sugars_serving", "sugars")
        val sodiumMg100 = (nut?.finiteDouble("sodium_100g")?.let { round1(it * 1000.0) }
            ?: nut?.finiteDouble("salt_100g")?.let { round1(it * 393.4) }
            ?: nut?.finiteDouble("sodium_serving")?.let { round1(((it / servingQty) * 100.0) * 1000.0) }
            ?: nut?.finiteDouble("salt_serving")?.let { round1(((it / servingQty) * 100.0) * 393.4) }
            ?: nut?.finiteDouble("sodium")?.let { round1(it * 1000.0) }
            ?: nut?.finiteDouble("salt")?.let { round1(it * 393.4) }
            ?: 0.0).clampNutrient()

        val nutriScore = prod.str("nutriscore_grade")?.uppercase()?.takeIf { it in setOf("A", "B", "C", "D", "E") }
        val novaGroup = prod.safeInt("nova_group")?.takeIf { it in 1..4 }
        val labels = prod.arr("labels_tags")?.mapNotNull { it.asStringOrNull() } ?: emptyList()
        val ingredients = prod.str("ingredients_text_en") ?: prod.str("ingredients_text").orEmpty()
        val (halalBadge, halalWarning) = NutritionEngine.evaluateHalalStatus(labels, ingredients)

        val effectiveKcal = if (kcal100 > 0.0) kcal100 else round1((protein100 * 4.0) + (carbs100 * 4.0) + (fat100 * 9.0))

        return ScannedFoodProduct(
            barcode = code,
            name = name,
            brand = brand,
            imageUrl = imageUrl,
            servingSizeLabel = servingLabel,
            servingGrams = servingQty,
            caloriesPer100g = effectiveKcal.clampNutrient(),
            proteinPer100g = protein100.clampNutrient(),
            carbsPer100g = carbs100.clampNutrient(),
            fatPer100g = fat100.clampNutrient(),
            fiberPer100g = fiber100.clampNutrient(),
            sugarPer100g = sugar100.clampNutrient(),
            saturatedFatPer100g = satFat100.clampNutrient(),
            sodiumMgPer100g = sodiumMg100.clampNutrient(),
            nutriScore = nutriScore,
            novaGroup = novaGroup,
            ingredientsText = ingredients,
            halalBadge = halalBadge,
            halalWarning = halalWarning,
            sourceDatabase = "Open Food Facts",
        )
    }

    // ==================== 2. USDA FOODDATA CENTRAL (400K+ BRANDED & FOUNDATION) ====================

    private fun lookupUsdaBarcode(candidates: List<String>, apiKeyRaw: String): ScannedFoodProduct? {
        val key = encodeQueryParam(apiKeyRaw.ifBlank { "DEMO_KEY" })
        val base = usdaBaseUrl.trim().trimEnd('/')
        for (queryCode in candidates.take(2)) {
            val found = runCatchingNonCancel {
                val encoded = encodeQueryParam(queryCode)
                val url = "$base/fdc/v1/foods/search?api_key=$key&query=$encoded&dataType=Branded&pageSize=10"
                val req = Request.Builder().url(url).get().build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    val root = parseJsonObjectOrNull(body) ?: return@use null
                    val foods = root.arr("foods") ?: return@use null
                    val matched = foods.mapNotNull { it.asObjectOrNull() }
                        .firstOrNull { food ->
                            val gtin = food.str("gtinUpc").orEmpty()
                            gtin.isNotBlank() && BarcodeNormalizer.matchesSameGtin(gtin, queryCode)
                        } ?: return@use null
                    parseUsdaFood(matched, queryCode)
                }
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun searchUsdaFoods(query: String, apiKeyRaw: String): List<ScannedFoodProduct> {
        val key = encodeQueryParam(apiKeyRaw.ifBlank { "DEMO_KEY" })
        val encoded = encodeQueryParam(query)
        val base = usdaBaseUrl.trim().trimEnd('/')
        val url = "$base/fdc/v1/foods/search?api_key=$key&query=$encoded&dataType=Foundation,SR%20Legacy,Branded&pageSize=12"
        val req = Request.Builder().url(url).get().build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val body = resp.body?.string().orEmpty()
            val root = parseJsonObjectOrNull(body) ?: return@use emptyList()
            val foods = root.arr("foods") ?: return@use emptyList()
            foods.mapNotNull { el ->
                runCatchingNonCancel {
                    val obj = el.asObjectOrNull() ?: return@runCatchingNonCancel null
                    parseUsdaFood(obj, "")
                }.getOrNull()
            }
        }
    }

    private fun parseUsdaFood(food: JsonObject, fallbackCode: String): ScannedFoodProduct {
        val code = food.str("gtinUpc") ?: fallbackCode
        val rawDesc = food.str("description").orEmpty()
        val name = rawDesc.ifBlank { "USDA Food ($code)" }
            .let { if (it == it.uppercase() && it.length > 4) it.lowercase().replaceFirstChar { c -> c.uppercase() } else it }
        val brand = food.str("brandName") ?: food.str("brandOwner").orEmpty()
        val rawServingSize = food.finiteDouble("servingSize")?.takeIf { it > 0.0 }
        val servingUnit = food.str("servingSizeUnit") ?: "g"
        val convertedServing = rawServingSize?.let { amt ->
            when (servingUnit.lowercase()) {
                "oz", "fl oz", "fl. oz" -> amt * 28.3495
                "cl" -> amt * 10.0
                "l", "kg" -> amt * 1000.0
                else -> amt
            }
        }
        val servingSize = (convertedServing ?: 100.0).coerceIn(MIN_SERVING_GRAMS, 2000.0)
        val householdServing = food.str("householdServingFullText").orEmpty()
        val servingLabel = if (householdServing.isNotBlank()) {
            "$householdServing (${servingSize.roundToInt()}g)"
        } else {
            "${servingSize.roundToInt()}${if (servingUnit.lowercase() in setOf("g", "ml")) servingUnit.lowercase() else "g"}"
        }

        val nutrients = food.arr("foodNutrients")?.mapNotNull { it.asObjectOrNull() }.orEmpty()
        fun findNutrient(ids: Set<Int>, numbers: Set<String>): Double {
            val match = nutrients.firstOrNull { n ->
                val nid = n.safeInt("nutrientId")
                val nnum = n.str("nutrientNumber")
                (nid != null && nid in ids) || (nnum != null && nnum in numbers)
            }
            return (match?.finiteDouble("value") ?: 0.0).clampNutrient()
        }

        val kcal100 = findNutrient(setOf(1008, 2047, 2048), setOf("208", "957", "958"))
        val pro100 = findNutrient(setOf(1003), setOf("203"))
        val carb100 = findNutrient(setOf(1005), setOf("205"))
        val fat100 = findNutrient(setOf(1004), setOf("204"))
        val fib100 = findNutrient(setOf(1079), setOf("291"))
        val sug100 = findNutrient(setOf(2000), setOf("269"))
        val sat100 = findNutrient(setOf(1258), setOf("606"))
        val sod100 = findNutrient(setOf(1093), setOf("307"))

        val ingredients = food.str("ingredients").orEmpty()
        val (halalBadge, halalWarning) = NutritionEngine.evaluateHalalStatus(emptyList(), ingredients)

        return ScannedFoodProduct(
            barcode = code,
            name = name,
            brand = brand,
            servingSizeLabel = servingLabel,
            servingGrams = servingSize,
            caloriesPer100g = kcal100,
            proteinPer100g = pro100,
            carbsPer100g = carb100,
            fatPer100g = fat100,
            fiberPer100g = fib100,
            sugarPer100g = sug100,
            saturatedFatPer100g = sat100,
            sodiumMgPer100g = sod100,
            ingredientsText = ingredients,
            halalBadge = halalBadge,
            halalWarning = halalWarning,
            sourceDatabase = "USDA FDC",
        )
    }

    /** Sends the IronPulse login token so the server may use its own FatSecret keys for us. */
    private fun applyProxyAuth(builder: Request.Builder, settings: AppSettings) {
        val token = sanitizeHeaderValue(settings.authToken)
        if (token.isNotEmpty()) builder.header("Authorization", "Bearer $token")
    }

    // ==================== 3. FATSECRET PLATFORM API (1.9M+ UK/GLOBAL SUPERMARKETS) ====================

    private fun lookupFatSecretBarcode(rawBarcode: String, settings: AppSettings): ScannedFoodProduct? {
        val gtin13 = BarcodeNormalizer.toGtin13(rawBarcode)
        if (gtin13.isEmpty()) return null
        val region = normalizeRegion(settings.fatSecretRegion)
        val cleanClientId = sanitizeHeaderValue(settings.fatSecretClientId)
        val cleanClientSecret = sanitizeHeaderValue(settings.fatSecretClientSecret)

        // Path A: Try self-hosted VPS proxy first (handles FatSecret static IP whitelist!)
        val proxyBase = if (settings.useServerBarcodeProxy) sanitizeBaseUrl(settings.serverUrl) else null
        if (proxyBase != null) {
            val proxied = runCatchingNonCancel {
                val url = "$proxyBase/api/v1/nutrition/fatsecret/barcode/${encodeQueryParam(gtin13)}?region=${encodeQueryParam(region)}"
                val builder = Request.Builder().url(url).get()
                if (cleanClientId.isNotEmpty()) builder.header("X-FatSecret-Client-Id", cleanClientId)
                if (cleanClientSecret.isNotEmpty()) builder.header("X-FatSecret-Client-Secret", cleanClientSecret)
                applyProxyAuth(builder, settings)
                http.newCall(builder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    val obj = parseJsonObjectOrNull(body) ?: return@use null
                    parseFatSecretFoodResponse(gtin13, obj)
                }
            }.getOrNull()
            if (proxied != null) return proxied
        }

        // Path B: Direct OAuth2 call if client credentials are supplied
        if (cleanClientId.isEmpty() || cleanClientSecret.isEmpty()) return null
        val token = fetchFatSecretOAuthToken(cleanClientId, cleanClientSecret) ?: return null
        val cleanToken = sanitizeHeaderValue(token)
        if (cleanToken.isEmpty()) return null
        val apiBase = fatSecretApiBaseUrl.trim().trimEnd('/')

        for (reg in listOf(region, "US").distinct()) {
            val found = runCatchingNonCancel {
                val url = "$apiBase/rest/food/barcode/find-by-id/v2?barcode=${encodeQueryParam(gtin13)}&region=${encodeQueryParam(reg)}&format=json"
                val req = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $cleanToken")
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    val obj = parseJsonObjectOrNull(body) ?: return@use null
                    parseFatSecretFoodResponse(gtin13, obj)
                }
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun searchFatSecretViaProxy(query: String, settings: AppSettings): List<ScannedFoodProduct> {
        val proxyBase = sanitizeBaseUrl(settings.serverUrl) ?: return emptyList()
        val encoded = encodeQueryParam(query)
        val region = encodeQueryParam(normalizeRegion(settings.fatSecretRegion))
        val url = "$proxyBase/api/v1/nutrition/fatsecret/search?q=$encoded&limit=12&region=$region"
        val builder = proxyRequest(url, settings).get()
        return http.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val root = parseJsonObjectOrNull(resp.body?.string().orEmpty()) ?: return@use emptyList()
            val arr = root.arr("items") ?: return@use emptyList()
            arr.mapNotNull { el ->
                runCatchingNonCancel {
                    val obj = el.asObjectOrNull() ?: return@runCatchingNonCancel null
                    parseFatSecretFoodResponse("", obj)
                }.getOrNull()
            }
        }
    }

    /** A request to the IronPulse server's FatSecret proxy, carrying the user's own keys and login. */
    private fun proxyRequest(url: String, settings: AppSettings): Request.Builder {
        val builder = Request.Builder().url(url)
        val cleanClientId = sanitizeHeaderValue(settings.fatSecretClientId)
        val cleanClientSecret = sanitizeHeaderValue(settings.fatSecretClientSecret)
        if (cleanClientId.isNotEmpty()) builder.header("X-FatSecret-Client-Id", cleanClientId)
        if (cleanClientSecret.isNotEmpty()) builder.header("X-FatSecret-Client-Secret", cleanClientSecret)
        applyProxyAuth(builder, settings)
        return builder
    }

    /** FatSecret search with the app's own keys: one v3 call on Premier, else v1 plus details. */
    private fun searchFatSecretDirect(query: String, settings: AppSettings): List<ScannedFoodProduct> {
        val token = sanitizeHeaderValue(
            fetchFatSecretOAuthToken(settings.fatSecretClientId, settings.fatSecretClientSecret) ?: return emptyList(),
        )
        if (token.isEmpty()) return emptyList()
        val apiBase = fatSecretApiBaseUrl.trim().trimEnd('/')
        val q = encodeQueryParam(query)

        fun get(url: String): JsonObject? = runCatchingNonCancel {
            val req = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else parseJsonObjectOrNull(resp.body?.string().orEmpty())
            }
        }.getOrNull()

        fun foodsOf(node: JsonElement?): List<JsonObject> = when (node) {
            is JsonArray -> node.mapNotNull { it.asObjectOrNull() }
            is JsonObject -> listOf(node)
            else -> emptyList()
        }

        val v3 = get("$apiBase/rest/foods/search/v3?search_expression=$q&max_results=12&flag_default_serving=true&format=json")
        val v3Foods = foodsOf(v3?.obj("foods_search")?.obj("results")?.get("food"))
        if (v3Foods.isNotEmpty()) {
            return v3Foods.mapNotNull { parseFatSecretFoodResponse("", JsonObject(mapOf("food" to it))) }
        }

        val v1 = get("$apiBase/rest/foods/search/v1?search_expression=$q&max_results=6&format=json")
        return foodsOf(v1?.obj("foods")?.get("food")).take(5).mapNotNull { item ->
            val id = item.str("food_id") ?: return@mapNotNull null
            get("$apiBase/rest/food/v4?food_id=${encodeQueryParam(id)}&format=json")
                ?.let { parseFatSecretFoodResponse("", it) }
        }
    }

    /** Which FatSecret extras the keys in use allow (search suggestions, describe a meal, meal photo). */
    suspend fun foodAddOns(settings: AppSettings): FoodAddOns = withContext(Dispatchers.IO) {
        val proxyBase = (if (settings.useServerBarcodeProxy) sanitizeBaseUrl(settings.serverUrl) else null)
            ?: return@withContext FoodAddOns()
        runCatchingNonCancel {
            val req = proxyRequest("$proxyBase/api/v1/nutrition/fatsecret/status", settings).get().build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use FoodAddOns()
                val obj = parseJsonObjectOrNull(resp.body?.string().orEmpty()) ?: return@use FoodAddOns()
                FoodAddOns(
                    suggestions = obj.safeBool("premier_scope") == true,
                    describe = obj.safeBool("nlp_scope") == true,
                    photo = obj.safeBool("image_scope") == true,
                )
            }
        }.getOrDefault(FoodAddOns())
    }

    /** Search suggestions as the user types. Empty on any failure: suggestions are a nicety. */
    suspend fun autocompleteFoods(query: String, settings: AppSettings): List<String> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2 || !settings.useServerBarcodeProxy) return@withContext emptyList()
        val proxyBase = sanitizeBaseUrl(settings.serverUrl) ?: return@withContext emptyList()
        runCatchingNonCancel {
            val region = encodeQueryParam(normalizeRegion(settings.fatSecretRegion))
            val url = "$proxyBase/api/v1/nutrition/fatsecret/autocomplete?q=${encodeQueryParam(q)}&limit=6&region=$region"
            http.newCall(proxyRequest(url, settings).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val root = parseJsonObjectOrNull(resp.body?.string().orEmpty()) ?: return@use emptyList()
                root.arr("suggestions").orEmpty().mapNotNull { it.asStringOrNull()?.trim()?.takeIf(String::isNotEmpty) }
            }
        }.getOrDefault(emptyList())
    }

    /** "2 eggs and a slice of toast" → foods with amounts, ready to review and log. */
    suspend fun describeMeal(text: String, settings: AppSettings): Result<List<Pair<ScannedFoodProduct, Double>>> =
        postMealRecognition("describe", """{"text":${JsonPrimitive(text.trim().take(1000))},"region":${JsonPrimitive(normalizeRegion(settings.fatSecretRegion))}}""", settings)

    /** A photo of a plate (base64 JPEG) → foods with amounts, ready to review and log. */
    suspend fun recogniseMealPhoto(imageB64: String, settings: AppSettings): Result<List<Pair<ScannedFoodProduct, Double>>> =
        postMealRecognition("photo", """{"image_b64":${JsonPrimitive(imageB64)},"region":${JsonPrimitive(normalizeRegion(settings.fatSecretRegion))}}""", settings)

    private suspend fun postMealRecognition(
        endpoint: String,
        jsonBody: String,
        settings: AppSettings,
    ): Result<List<Pair<ScannedFoodProduct, Double>>> = withContext(Dispatchers.IO) {
        runCatchingNonCancel {
            val proxyBase = (if (settings.useServerBarcodeProxy) sanitizeBaseUrl(settings.serverUrl) else null)
                ?: error("Turn on the IronPulse server in Settings to use this.")
            val req = proxyRequest("$proxyBase/api/v1/nutrition/fatsecret/$endpoint", settings)
                .post(jsonBody.toRequestBody("application/json".toMediaType()))
                .build()
            val response = try {
                slowHttp.newCall(req).execute()
            } catch (e: java.io.IOException) {
                error("Couldn't reach the food service. Check your connection and try again.")
            }
            response.use { resp ->
                when (resp.code) {
                    401 -> error("Sign in to your IronPulse account in Settings to use this.")
                    413 -> error("That photo is too large. Try again a little further from the plate.")
                    501 -> error("Your FatSecret plan doesn't include this feature.")
                }
                if (!resp.isSuccessful) error("The food service didn't answer (${resp.code}). Try again in a moment.")
                val root = parseJsonObjectOrNull(resp.body?.string().orEmpty()) ?: error("Unreadable answer from the server.")
                val items = root.arr("items").orEmpty().mapNotNull { it.asObjectOrNull()?.let(::parseRecognisedFood) }
                if (items.isEmpty()) error("No foods recognised. Try describing it differently.")
                items
            }
        }
    }

    /** A recognised food with the amount eaten; per-100g values are derived from that amount. */
    internal fun parseRecognisedFood(item: JsonObject): Pair<ScannedFoodProduct, Double>? {
        val name = item.str("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // Without a metric amount the totals are stored as "per 100" and logged at 100, i.e. unchanged.
        val grams = item.finiteDouble("grams")?.takeIf { it > 0.0 }?.coerceIn(1.0, 5000.0) ?: 100.0
        val scale = 100.0 / grams
        fun per100(key: String): Double = round1((item.finiteDouble(key) ?: 0.0).coerceAtLeast(0.0) * scale)
        val label = item.str("serving_label")?.trim().orEmpty().ifBlank { "${grams.roundToInt()}g" }
        val product = ScannedFoodProduct(
            barcode = "",
            name = name,
            brand = item.str("brand").orEmpty(),
            servingSizeLabel = label,
            servingGrams = round1(grams),
            caloriesPer100g = per100("calories"),
            proteinPer100g = per100("protein"),
            carbsPer100g = per100("carbs"),
            fatPer100g = per100("fat"),
            fiberPer100g = per100("fiber"),
            sugarPer100g = per100("sugar"),
            saturatedFatPer100g = per100("saturated_fat"),
            sodiumMgPer100g = per100("sodium_mg"),
            sourceDatabase = "FatSecret",
        )
        return product to grams
    }

    private fun checkFatSecretProxyStatus(settings: AppSettings): String? {
        if (!settings.useServerBarcodeProxy) return null
        val proxyBase = sanitizeBaseUrl(settings.serverUrl) ?: return null
        return runCatchingNonCancel {
            val url = "$proxyBase/api/v1/nutrition/fatsecret/status"
            val builder = Request.Builder().url(url).get()
            val cleanClientId = sanitizeHeaderValue(settings.fatSecretClientId)
            val cleanClientSecret = sanitizeHeaderValue(settings.fatSecretClientSecret)
            if (cleanClientId.isNotEmpty()) builder.header("X-FatSecret-Client-Id", cleanClientId)
            if (cleanClientSecret.isNotEmpty()) builder.header("X-FatSecret-Client-Secret", cleanClientSecret)
            applyProxyAuth(builder, settings)
            http.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val obj = parseJsonObjectOrNull(resp.body?.string().orEmpty()) ?: return@use null
                val configured = obj.safeBool("configured") == true
                val connected = obj.safeBool("connected") == true
                val barcodeScope = obj.safeBool("barcode_scope") == true
                val scope = obj.str("granted_scope").orEmpty()
                when {
                    connected && barcodeScope -> "✓ FatSecret VPS Proxy (Direct Barcode + 1.9M Search • $scope)"
                    connected -> "✓ FatSecret VPS Proxy (1.9M Search + UPC Bridge • scope: $scope)"
                    configured -> "✗ FatSecret VPS Proxy — credentials configured but OAuth2 failed"
                    else -> null
                }
            }
        }.getOrNull()
    }

    private fun fetchFatSecretOAuthToken(clientId: String, clientSecret: String): String? {
        val cleanId = sanitizeHeaderValue(clientId)
        val cleanSecret = sanitizeHeaderValue(clientSecret)
        if (cleanId.isEmpty() || cleanSecret.isEmpty()) return null

        val cacheKey = "$cleanId:$cleanSecret"
        val now = System.currentTimeMillis()
        synchronized(tokenLock) {
            fatSecretTokenCache[cacheKey]?.let { (tok, exp) ->
                if (now < exp - 60_000L) return tok
            }
        }

        val tokenEndpoint = fatSecretTokenUrl.trim()
        for (scope in listOf("premier barcode localization", "barcode", "basic")) {
            val tok = runCatchingNonCancel {
                val form = FormBody.Builder()
                    .add("grant_type", "client_credentials")
                    .add("scope", scope)
                    .build()
                val req = Request.Builder()
                    .url(tokenEndpoint)
                    .header("Authorization", Credentials.basic(cleanId, cleanSecret))
                    .post(form)
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val obj = parseJsonObjectOrNull(resp.body?.string().orEmpty()) ?: return@use null
                    val access = obj.str("access_token") ?: return@use null
                    val expiresIn = (obj.safeInt("expires_in") ?: 3600).coerceIn(60, 86_400)
                    synchronized(tokenLock) {
                        fatSecretTokenCache[cacheKey] = access to (System.currentTimeMillis() + expiresIn * 1000L)
                    }
                    access
                }
            }.getOrNull()
            if (tok != null) return tok
        }
        return null
    }

    private fun parseFatSecretFoodResponse(barcode: String, root: JsonObject): ScannedFoodProduct? {
        val food = root.obj("food") ?: return null
        val name = food.str("food_name") ?: return null
        val brand = food.str("brand_name").orEmpty()
        val servingsNode = food.obj("servings")?.get("serving") ?: return null
        val servingsList: List<JsonObject> = when (servingsNode) {
            is JsonArray -> servingsNode.mapNotNull { it.asObjectOrNull() }
            is JsonObject -> listOf(servingsNode)
            else -> emptyList()
        }
        if (servingsList.isEmpty()) return null

        fun metricServingGrams(s: JsonObject): Double? {
            val amt = s.finiteDouble("metric_serving_amount")?.takeIf { it > 0.0 } ?: return null
            val unit = s.str("metric_serving_unit")?.lowercase() ?: "g"
            val grams = when (unit) {
                "g", "ml" -> amt
                "oz", "fl oz", "fl. oz" -> amt * 28.3495
                "cl" -> amt * 10.0
                "l", "kg" -> amt * 1000.0
                "lb", "lbs" -> amt * 453.592
                else -> return null
            }
            return grams.takeIf { it.isFinite() && it > 0.0 }
        }

        // Prefer a standardized 100g/100ml serving if FatSecret provides one
        val per100Serving = servingsList.firstOrNull { s ->
            val amt = s.finiteDouble("metric_serving_amount")
            val unit = s.str("metric_serving_unit")?.lowercase()
            amt != null && abs(amt - 100.0) < 0.01 && (unit == "g" || unit == "ml")
        }
        // Search v3 flags the serving people normally eat; otherwise the first one is used.
        val primary = servingsList.firstOrNull { it.str("is_default") == "1" } ?: servingsList.first()
        val rawSrvLabel = primary.str("serving_description").orEmpty()
        val primaryGrams = plausibleServingGrams(
            metricServingGrams(primary) ?: extractGramsFromServingLabel(rawSrvLabel) ?: 100.0,
            kcal = primary.finiteDouble("calories"),
            macroGrams = listOf("protein", "carbohydrate", "fat").sumOf { primary.finiteDouble(it)?.coerceAtLeast(0.0) ?: 0.0 },
        )
        val srvGrams = round1(primaryGrams)
        val srvLabel = rawSrvLabel.ifBlank { "${srvGrams.roundToInt()}g" }

        val src = per100Serving ?: primary
        val scale = if (per100Serving != null) 1.0 else (100.0 / primaryGrams)

        fun num(key: String): Double = round1((src.finiteDouble(key) ?: 0.0).coerceAtLeast(0.0) * scale)

        return ScannedFoodProduct(
            barcode = barcode,
            name = name,
            brand = brand,
            servingSizeLabel = srvLabel,
            servingGrams = srvGrams,
            caloriesPer100g = num("calories"),
            proteinPer100g = num("protein"),
            carbsPer100g = num("carbohydrate"),
            fatPer100g = num("fat"),
            fiberPer100g = num("fiber"),
            sugarPer100g = num("sugar"),
            saturatedFatPer100g = num("saturated_fat"),
            sodiumMgPer100g = num("sodium"),
            sourceDatabase = "FatSecret",
            servings = servingsList.mapNotNull { s ->
                val label = s.str("serving_description")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val grams = (metricServingGrams(s) ?: extractGramsFromServingLabel(label)) ?: return@mapNotNull null
                FoodServing(label = label.take(40), grams = round1(grams.coerceIn(1.0, 5000.0)))
            }.distinctBy { it.label.lowercase() }.take(8),
        )
    }

    // ==================== 4. NUTRITIONIX API v2 (800K+ BRANDED & RESTAURANTS) ====================

    private fun lookupNutritionixBarcode(candidates: List<String>, appId: String, appKey: String): ScannedFoodProduct? {
        val cleanId = sanitizeHeaderValue(appId)
        val cleanKey = sanitizeHeaderValue(appKey)
        if (cleanId.isEmpty() || cleanKey.isEmpty()) return null
        val base = nutritionixBaseUrl.trim().trimEnd('/')

        for (code in candidates) {
            val found = runCatchingNonCancel {
                val url = "$base/v2/search/item?upc=${encodeQueryParam(code)}"
                val req = Request.Builder()
                    .url(url)
                    .header("x-app-id", cleanId)
                    .header("x-app-key", cleanKey)
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val root = parseJsonObjectOrNull(resp.body?.string().orEmpty()) ?: return@use null
                    val food = root.arr("foods")?.firstOrNull()?.asObjectOrNull() ?: return@use null
                    parseNutritionixFood(code, food)
                }
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun searchNutritionixFoods(query: String, appId: String, appKey: String): List<ScannedFoodProduct> {
        val cleanId = sanitizeHeaderValue(appId)
        val cleanKey = sanitizeHeaderValue(appKey)
        if (cleanId.isEmpty() || cleanKey.isEmpty()) return emptyList()
        val encoded = encodeQueryParam(query)
        val base = nutritionixBaseUrl.trim().trimEnd('/')
        val url = "$base/v2/search/instant?query=$encoded&detailed=true"
        val req = Request.Builder()
            .url(url)
            .header("x-app-id", cleanId)
            .header("x-app-key", cleanKey)
            .get()
            .build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val root = parseJsonObjectOrNull(resp.body?.string().orEmpty()) ?: return@use emptyList()
            val branded = root.arr("branded").orEmpty().take(8)
            branded.mapNotNull { el ->
                runCatchingNonCancel {
                    val obj = el.asObjectOrNull() ?: return@runCatchingNonCancel null
                    parseNutritionixFood("", obj)
                }.getOrNull()
            }
        }
    }

    private fun parseNutritionixFood(fallbackCode: String, food: JsonObject): ScannedFoodProduct {
        val name = food.str("food_name") ?: "Food Item"
        val brand = food.str("brand_name").orEmpty()
        val srvQty = (food.finiteDouble("serving_qty")?.takeIf { it > 0.0 } ?: 1.0).coerceIn(0.1, 1000.0)
        val srvUnit = food.str("serving_unit").orEmpty()
        // Coerce srvGrams BEFORE computing scale so tiny/zero serving weights never explode macros to Infinity
        val rawSrvGrams = food.finiteDouble("serving_weight_grams")?.takeIf { it > 0.0 } ?: 100.0
        val srvGrams = plausibleServingGrams(
            rawSrvGrams,
            kcal = food.finiteDouble("nf_calories"),
            macroGrams = listOf("nf_protein", "nf_total_carbohydrate", "nf_total_fat").sumOf { food.finiteDouble(it)?.coerceAtLeast(0.0) ?: 0.0 },
        )
        val scale = 100.0 / srvGrams
        val imageUrl = food.obj("photo")?.str("thumb")
        val ingredients = food.str("nf_ingredient_statement").orEmpty()
        val (halalBadge, halalWarning) = NutritionEngine.evaluateHalalStatus(emptyList(), ingredients)

        fun n(key: String): Double = round1((food.finiteDouble(key) ?: 0.0).coerceAtLeast(0.0) * scale)

        val servingLabel = if (srvUnit.isNotBlank()) {
            "$srvQty $srvUnit (${srvGrams.roundToInt()}g)".trim()
        } else {
            "${srvGrams.roundToInt()}g"
        }

        return ScannedFoodProduct(
            barcode = fallbackCode,
            name = name,
            brand = brand,
            imageUrl = imageUrl,
            servingSizeLabel = servingLabel,
            servingGrams = srvGrams,
            caloriesPer100g = n("nf_calories"),
            proteinPer100g = n("nf_protein"),
            carbsPer100g = n("nf_total_carbohydrate"),
            fatPer100g = n("nf_total_fat"),
            fiberPer100g = n("nf_dietary_fiber"),
            sugarPer100g = n("nf_sugars"),
            saturatedFatPer100g = n("nf_saturated_fat"),
            sodiumMgPer100g = n("nf_sodium"),
            ingredientsText = ingredients,
            halalBadge = halalBadge,
            halalWarning = halalWarning,
            sourceDatabase = "Nutritionix",
        )
    }

    // ==================== 5. EDAMAM FOOD DATABASE API v2 (900K+ FOODS) ====================

    private fun lookupEdamamBarcode(candidates: List<String>, appId: String, appKey: String): ScannedFoodProduct? {
        val encId = encodeQueryParam(appId)
        val encKey = encodeQueryParam(appKey)
        val base = edamamBaseUrl.trim().trimEnd('/')
        for (code in candidates) {
            val found = runCatchingNonCancel {
                val url = "$base/api/food-database/v2/parser?upc=${encodeQueryParam(code)}&app_id=$encId&app_key=$encKey"
                val req = Request.Builder().url(url).get().build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val root = parseJsonObjectOrNull(resp.body?.string().orEmpty()) ?: return@use null
                    val hintFood = root.arr("hints")?.firstOrNull()?.asObjectOrNull()?.obj("food")
                        ?: root.arr("parsed")?.firstOrNull()?.asObjectOrNull()?.obj("food")
                        ?: return@use null
                    parseEdamamFood(code, hintFood)
                }
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun searchEdamamFoods(query: String, appId: String, appKey: String): List<ScannedFoodProduct> {
        val encoded = encodeQueryParam(query)
        val encId = encodeQueryParam(appId)
        val encKey = encodeQueryParam(appKey)
        val base = edamamBaseUrl.trim().trimEnd('/')
        val url = "$base/api/food-database/v2/parser?ingr=$encoded&app_id=$encId&app_key=$encKey"
        val req = Request.Builder().url(url).get().build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val root = parseJsonObjectOrNull(resp.body?.string().orEmpty()) ?: return@use emptyList()
            root.arr("hints").orEmpty().take(10).mapNotNull { el ->
                runCatchingNonCancel {
                    val food = el.asObjectOrNull()?.obj("food") ?: return@runCatchingNonCancel null
                    parseEdamamFood("", food)
                }.getOrNull()
            }
        }
    }

    private fun parseEdamamFood(fallbackCode: String, food: JsonObject): ScannedFoodProduct {
        val name = food.str("label") ?: "Food Item"
        val brand = food.str("brand").orEmpty()
        val imageUrl = food.str("image")
        val ingredients = food.str("foodContentsLabel").orEmpty()
        val nut = food.obj("nutrients")
        val (halalBadge, halalWarning) = NutritionEngine.evaluateHalalStatus(emptyList(), ingredients)

        return ScannedFoodProduct(
            barcode = fallbackCode,
            name = name,
            brand = brand,
            imageUrl = imageUrl,
            servingSizeLabel = "100g",
            servingGrams = 100.0,
            caloriesPer100g = (nut?.finiteDouble("ENERC_KCAL") ?: 0.0).clampNutrient(),
            proteinPer100g = (nut?.finiteDouble("PROCNT") ?: 0.0).clampNutrient(),
            carbsPer100g = (nut?.finiteDouble("CHOCDF") ?: 0.0).clampNutrient(),
            fatPer100g = (nut?.finiteDouble("FAT") ?: 0.0).clampNutrient(),
            fiberPer100g = (nut?.finiteDouble("FIBTG") ?: 0.0).clampNutrient(),
            ingredientsText = ingredients,
            halalBadge = halalBadge,
            halalWarning = halalWarning,
            sourceDatabase = "Edamam",
        )
    }

    // ==================== 6. UPCITEMDB FREE PRODUCT IDENTIFICATION FALLBACK ====================

    private fun lookupUpcItemDb(candidates: List<String>, apiKey: String): ScannedFoodProduct? {
        val cleanKey = sanitizeHeaderValue(apiKey)
        val base = upcItemDbBaseUrl.trim().trimEnd('/')
        for (code in candidates.take(2)) {
            val found = runCatchingNonCancel {
                val encodedCode = encodeQueryParam(code)
                val url = if (cleanKey.isNotEmpty()) "$base/prod/v1/lookup?upc=$encodedCode"
                else "$base/prod/trial/lookup?upc=$encodedCode"
                val builder = Request.Builder().url(url).get()
                if (cleanKey.isNotEmpty()) builder.header("user_key", cleanKey)
                http.newCall(builder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val root = parseJsonObjectOrNull(resp.body?.string().orEmpty()) ?: return@use null
                    val item = root.arr("items")?.firstOrNull()?.asObjectOrNull() ?: return@use null
                    val title = item.str("title") ?: return@use null
                    val brand = item.str("brand").orEmpty()
                    val img = item.arr("images")?.firstOrNull()?.asStringOrNull()
                    val sizeLabel = item.str("size") ?: "100g"
                    val estGrams = extractGramsFromServingLabel(sizeLabel) ?: extractGramsFromServingLabel(title) ?: 100.0
                    ScannedFoodProduct(
                        barcode = code,
                        name = title,
                        brand = brand,
                        imageUrl = img,
                        servingSizeLabel = sizeLabel,
                        servingGrams = estGrams.coerceIn(MIN_SERVING_GRAMS, 2000.0),
                        sourceDatabase = "UPCitemdb",
                        needsMacros = true,
                    )
                }
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun extractGramsFromServingLabel(label: String): Double? {
        if (label.isBlank()) return null
        val norm = label.replace(Regex("""(\d),(\d{1,2})(?!\d)"""), "$1.$2")
        // Prefer explicit metric g/ml when dual units exist (e.g. "1.6 oz (45g)")
        Regex("""(\d+(?:\.\d+)?)\s*(g|ml)\b""", RegexOption.IGNORE_CASE).find(norm)?.let { m ->
            val v = m.groupValues[1].toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
            if (v != null) return v
        }
        val m = Regex("""(\d+(?:\.\d+)?)\s*(fl\.?\s*oz|oz|kg|cl|l)\b""", RegexOption.IGNORE_CASE)
            .find(norm) ?: return null
        val value = m.groupValues[1].toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val unit = m.groupValues[2].lowercase().replace(Regex("""\s+|\."""), "")
        val grams = when (unit) {
            "oz", "floz" -> value * 28.3495
            "cl" -> value * 10.0
            "l", "kg" -> value * 1000.0
            else -> return null
        }
        return grams.takeIf { it.isFinite() && it > 0.0 }
    }

    // ==================== SAFE JSON & HTTP HELPERS ====================

    private fun parseJsonObjectOrNull(body: String): JsonObject? {
        if (body.isBlank()) return null
        return runCatchingNonCancel { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.obj(key: String): JsonObject? =
        this[key] as? JsonObject

    private fun JsonObject.arr(key: String): JsonArray? =
        this[key] as? JsonArray

    private fun JsonObject.finiteDouble(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }

    private fun JsonObject.safeInt(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.safeBool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun JsonElement.asObjectOrNull(): JsonObject? =
        this as? JsonObject

    private fun JsonElement.asStringOrNull(): String? =
        (this as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun sanitizeBaseUrl(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
            return null
        }
        if (trimmed.any { it.code < 0x20 || it.code == 0x7F }) return null
        return trimmed
    }

    private fun sanitizeHeaderValue(raw: String): String =
        raw.trim().filter { it.code in 0x20..0x7E }

    private fun encodeQueryParam(value: String): String =
        URLEncoder.encode(value.trim(), "UTF-8")

    private fun normalizeRegion(raw: String): String {
        val cleaned = raw.trim().uppercase()
        return if (cleaned in ALLOWED_REGIONS) cleaned else "GB"
    }

    /**
     * A serving's weight, raised to what its own nutrients prove it must weigh: at least the grams
     * of protein + carbs + fat, and at least kcal / 9 (nothing has more than 9 kcal per gram).
     * Stops a bad "0.0001 g" weight from turning into thousands of kcal per 100 g.
     */
    internal fun plausibleServingGrams(raw: Double, kcal: Double?, macroGrams: Double): Double {
        val r = raw.takeIf { it.isFinite() && it > 0.0 } ?: 100.0
        val byKcal = (kcal?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0) / 9.0
        val byMacros = macroGrams.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        return maxOf(r, byKcal, byMacros).coerceIn(MIN_SERVING_GRAMS, 2000.0)
    }

    private fun Double.clampNutrient(max: Double = 100_000.0): Double =
        if (isFinite()) coerceIn(0.0, max) else 0.0

    private fun round1(v: Double): Double {
        if (!v.isFinite()) return 0.0
        val clamped = v.coerceIn(0.0, 100_000.0)
        return round(clamped * 10.0) / 10.0
    }

    private inline fun <T> runCatchingNonCancel(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }

    companion object {
        private const val USER_AGENT = "IronPulse/3.2 (Android Fitness & Meal Prep)"
        private const val DEFAULT_OFF_BASE_URL = "https://world.openfoodfacts.org"
        private const val DEFAULT_USDA_BASE_URL = "https://api.nal.usda.gov"
        private const val DEFAULT_FATSECRET_API_BASE_URL = "https://platform.fatsecret.com"
        private const val DEFAULT_FATSECRET_TOKEN_URL = "https://oauth.fatsecret.com/connect/token"
        private const val DEFAULT_NUTRITIONIX_BASE_URL = "https://trackapi.nutritionix.com"
        private const val DEFAULT_EDAMAM_BASE_URL = "https://api.edamam.com"
        private const val DEFAULT_UPCITEMDB_BASE_URL = "https://api.upcitemdb.com"
        private val ALLOWED_REGIONS = setOf("GB", "US", "CA", "AU", "IE", "DE", "FR", "ES", "IT", "NL", "AE", "SA")
    }
}
