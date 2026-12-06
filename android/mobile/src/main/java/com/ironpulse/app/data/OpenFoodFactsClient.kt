package com.ironpulse.app.data

import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.ScannedFoodProduct
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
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
class OpenFoodFactsClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedFatSecretToken: String? = null

    @Volatile
    private var cachedFatSecretTokenExpiryMs: Long = 0L

    suspend fun lookupBarcode(
        barcode: String,
        settings: AppSettings = AppSettings(),
        personalVault: List<ScannedFoodProduct> = emptyList(),
        localCache: List<ScannedFoodProduct> = emptyList(),
        onStageUpdate: ((String) -> Unit)? = null,
    ): Result<ScannedFoodProduct> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = BarcodeNormalizer.cleanDigits(barcode)
            if (clean.length < 6) error("Enter a valid barcode (at least 6 digits)")
            val candidates = BarcodeNormalizer.candidateBarcodes(clean)

            // 1. Personal Barcode Vault (instant offline, overrides online DBs)
            personalVault.firstOrNull { item -> BarcodeNormalizer.matchesSameGtin(item.barcode, clean) }
                ?.let { return@runCatching it.copy(sourceDatabase = "My Vault") }

            // 2. Local Offline Cache (instant offline repeat scans)
            localCache.firstOrNull { item -> !item.needsMacros && BarcodeNormalizer.matchesSameGtin(item.barcode, clean) }
                ?.let { return@runCatching it.copy(sourceDatabase = "Cached • ${it.sourceDatabase.removePrefix("Cached • ")}") }

            // 3. Open Food Facts v2 (World + UK endpoint across normalized EAN-13/UPC-A/UPC-E candidates)
            onStageUpdate?.invoke("Searching Open Food Facts (4M+ foods)...")
            lookupOpenFoodFacts(candidates)?.let { return@runCatching it }

            // 4. USDA FoodData Central (Branded Foods — works out-of-the-box with DEMO_KEY or user key!)
            onStageUpdate?.invoke("Checking USDA FoodData Central...")
            lookupUsdaBarcode(candidates, settings.usdaApiKey.trim())?.let { return@runCatching it }

            // 5. FatSecret Platform API (UK/Global supermarket barcodes via VPS proxy or direct OAuth2)
            val hasFatSecretDirect = settings.fatSecretClientId.isNotBlank() && settings.fatSecretClientSecret.isNotBlank()
            val canTryFatSecretProxy = settings.useServerBarcodeProxy && settings.serverUrl.isNotBlank()
            if (hasFatSecretDirect || canTryFatSecretProxy) {
                onStageUpdate?.invoke("Checking FatSecret Global DB...")
                lookupFatSecretBarcode(clean, settings)?.let { return@runCatching it }
            }

            // 6. Nutritionix API v2 (when configured)
            if (settings.nutritionixAppId.isNotBlank() && settings.nutritionixAppKey.isNotBlank()) {
                onStageUpdate?.invoke("Checking Nutritionix Branded DB...")
                lookupNutritionixBarcode(candidates, settings.nutritionixAppId.trim(), settings.nutritionixAppKey.trim())
                    ?.let { return@runCatching it }
            }

            // 7. Edamam Food Database API v2 (when configured)
            if (settings.edamamAppId.isNotBlank() && settings.edamamAppKey.isNotBlank()) {
                onStageUpdate?.invoke("Checking Edamam Food DB...")
                lookupEdamamBarcode(candidates, settings.edamamAppId.trim(), settings.edamamAppKey.trim())
                    ?.let { return@runCatching it }
            }

            // 8. UPCitemdb Free Product Identification Fallback (gets product Name, Brand & Photo for quick Label OCR!)
            onStageUpdate?.invoke("Checking UPCitemdb retail catalog...")
            lookupUpcItemDb(candidates, settings.upcItemDbApiKey.trim())?.let { return@runCatching it }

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
        runCatching {
            val q = query.trim()
            if (q.length < 2) return@runCatching emptyList()

            val vaultMatches = personalVault.filter {
                it.name.contains(q, ignoreCase = true) || it.brand.contains(q, ignoreCase = true)
            }.map { it.copy(sourceDatabase = "My Vault") }

            coroutineScope {
                val offDeferred = async { runCatching { searchOpenFoodFacts(q) }.getOrDefault(emptyList()) }
                val usdaDeferred = async { runCatching { searchUsdaFoods(q, settings.usdaApiKey.trim()) }.getOrDefault(emptyList()) }
                val fsDeferred = async {
                    if (settings.useServerBarcodeProxy && settings.serverUrl.isNotBlank()) {
                        runCatching { searchFatSecretViaProxy(q, settings) }.getOrDefault(emptyList())
                    } else emptyList()
                }
                val nixDeferred = async {
                    if (settings.nutritionixAppId.isNotBlank() && settings.nutritionixAppKey.isNotBlank()) {
                        runCatching { searchNutritionixFoods(q, settings.nutritionixAppId.trim(), settings.nutritionixAppKey.trim()) }
                            .getOrDefault(emptyList())
                    } else emptyList()
                }
                val edamamDeferred = async {
                    if (settings.edamamAppId.isNotBlank() && settings.edamamAppKey.isNotBlank()) {
                        runCatching { searchEdamamFoods(q, settings.edamamAppId.trim(), settings.edamamAppKey.trim()) }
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

                // Deduplicate by barcode (if non-empty) or normalized name+brand
                val seen = HashSet<String>()
                combined.filter { prod ->
                    val key = if (prod.barcode.length >= 6) {
                        "bc:${prod.barcode.trimStart('0')}"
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
            settings.fatSecretClientId.isNotBlank() && settings.fatSecretClientSecret.isNotBlank() -> {
                val fsOk = lookupFatSecretBarcode(sampleBarcode, settings) != null
                lines.add("${if (fsOk) "✓" else "✗"} FatSecret Platform (${settings.fatSecretRegion})")
            }
            else -> lines.add("○ FatSecret — add Client ID & Secret (or configure on VPS) for 1.9M UK/global foods")
        }

        if (settings.nutritionixAppId.isNotBlank() && settings.nutritionixAppKey.isNotBlank()) {
            val nixOk = lookupNutritionixBarcode(listOf(usSample), settings.nutritionixAppId.trim(), settings.nutritionixAppKey.trim()) != null
            lines.add("${if (nixOk) "✓" else "✗"} Nutritionix Branded & Restaurant DB")
        } else {
            lines.add("○ Nutritionix — optional (add App ID & Key)")
        }

        if (settings.edamamAppId.isNotBlank() && settings.edamamAppKey.isNotBlank()) {
            val edOk = lookupEdamamBarcode(listOf(usSample), settings.edamamAppId.trim(), settings.edamamAppKey.trim()) != null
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
        val hosts = listOf("https://world.openfoodfacts.org", "https://uk.openfoodfacts.org")
        for (code in candidates) {
            for (host in hosts) {
                val parsed = runCatching {
                    val url = "$host/api/v2/product/$code.json?fields=$fields"
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "IronPulse/3.2 (Android Fitness & Meal Prep)")
                        .get()
                        .build()
                    http.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val body = resp.body?.string().orEmpty()
                        val root = json.parseToJsonElement(body).jsonObject
                        val status = root["status"]?.jsonPrimitive?.intOrNull ?: 0
                        if (status != 1) return@use null
                        val prod = root["product"]?.jsonObject ?: return@use null
                        parseOffProduct(code, prod)
                    }
                }.getOrNull()
                if (parsed != null) return parsed
            }
        }
        return null
    }

    private fun searchOpenFoodFacts(query: String): List<ScannedFoodProduct> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://world.openfoodfacts.org/cgi/search.pl?search_terms=$encoded&search_simple=1&action=process&json=1&page_size=15" +
            "&fields=code,product_name,product_name_en,brands,image_front_small_url,serving_size,serving_quantity,nutriments,nutriscore_grade,nova_group,labels_tags,ingredients_text,ingredients_text_en"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "IronPulse/3.2 (Android Fitness & Meal Prep)")
            .get()
            .build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val body = resp.body?.string().orEmpty()
            val root = json.parseToJsonElement(body).jsonObject
            val arr = root["products"]?.jsonArray ?: return@use emptyList()
            arr.mapNotNull { el ->
                runCatching {
                    val obj = el.jsonObject
                    val code = obj["code"]?.jsonPrimitive?.content.orEmpty()
                    val parsed = parseOffProduct(code, obj)
                    if (parsed.name.isBlank()) null else parsed
                }.getOrNull()
            }
        }
    }

    private fun parseOffProduct(fallbackCode: String, prod: JsonObject): ScannedFoodProduct {
        val code = prod["code"]?.jsonPrimitive?.content?.ifBlank { fallbackCode } ?: fallbackCode
        val name = prod["product_name_en"]?.jsonPrimitive?.content?.trim().orEmpty()
            .ifBlank { prod["product_name"]?.jsonPrimitive?.content?.trim().orEmpty() }
            .ifBlank { "Food Item ($code)" }
        val brand = prod["brands"]?.jsonPrimitive?.content?.trim().orEmpty()
        val imageUrl = prod["image_front_small_url"]?.jsonPrimitive?.content?.ifBlank { null }
            ?: prod["image_front_url"]?.jsonPrimitive?.content?.ifBlank { null }

        val servingLabel = prod["serving_size"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { "100g" }
        val servingQty = (prod["serving_quantity"]?.jsonPrimitive?.doubleOrNull
            ?: extractGramsFromServingLabel(servingLabel)
            ?: 100.0).coerceIn(5.0, 2000.0)

        val nut = prod["nutriments"]?.jsonObject

        fun per100(key100: String, keyServing: String, keyPlain: String): Double {
            nut?.get(key100)?.jsonPrimitive?.doubleOrNull?.let { return it }
            nut?.get(keyServing)?.jsonPrimitive?.doubleOrNull?.let { srvVal ->
                if (servingQty > 0.0) return round1((srvVal / servingQty) * 100.0)
            }
            return nut?.get(keyPlain)?.jsonPrimitive?.doubleOrNull ?: 0.0
        }

        val kcal100 = nut?.get("energy-kcal_100g")?.jsonPrimitive?.doubleOrNull
            ?: nut?.get("energy-kcal_serving")?.jsonPrimitive?.doubleOrNull?.let { round1((it / servingQty) * 100.0) }
            ?: nut?.get("energy-kcal")?.jsonPrimitive?.doubleOrNull
            ?: nut?.get("energy-kj_100g")?.jsonPrimitive?.doubleOrNull?.let { round1(it / 4.184) }
            ?: nut?.get("energy_100g")?.jsonPrimitive?.doubleOrNull?.let { round1(it / 4.184) }
            ?: 0.0

        val protein100 = per100("proteins_100g", "proteins_serving", "proteins")
        val carbs100 = per100("carbohydrates_100g", "carbohydrates_serving", "carbohydrates")
        val fat100 = per100("fat_100g", "fat_serving", "fat")
        val satFat100 = per100("saturated-fat_100g", "saturated-fat_serving", "saturated-fat")
        val fiber100 = per100("fiber_100g", "fiber_serving", "fiber")
        val sugar100 = per100("sugars_100g", "sugars_serving", "sugars")
        val sodiumMg100 = (nut?.get("sodium_100g")?.jsonPrimitive?.doubleOrNull?.times(1000.0))
            ?: (nut?.get("salt_100g")?.jsonPrimitive?.doubleOrNull?.times(393.4))
            ?: 0.0

        val nutriScore = prod["nutriscore_grade"]?.jsonPrimitive?.content?.uppercase()?.takeIf { it in setOf("A", "B", "C", "D", "E") }
        val novaGroup = prod["nova_group"]?.jsonPrimitive?.intOrNull?.takeIf { it in 1..4 }
        val labels = prod["labels_tags"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content } ?: emptyList()
        val ingredients = prod["ingredients_text_en"]?.jsonPrimitive?.content
            ?: prod["ingredients_text"]?.jsonPrimitive?.content ?: ""
        val (halalBadge, halalWarning) = NutritionEngine.evaluateHalalStatus(labels, ingredients)

        val effectiveKcal = if (kcal100 > 0.0) kcal100 else round1((protein100 * 4) + (carbs100 * 4) + (fat100 * 9))

        return ScannedFoodProduct(
            barcode = code,
            name = name,
            brand = brand,
            imageUrl = imageUrl,
            servingSizeLabel = servingLabel,
            servingGrams = servingQty,
            caloriesPer100g = effectiveKcal.coerceAtLeast(0.0),
            proteinPer100g = protein100.coerceAtLeast(0.0),
            carbsPer100g = carbs100.coerceAtLeast(0.0),
            fatPer100g = fat100.coerceAtLeast(0.0),
            fiberPer100g = fiber100.coerceAtLeast(0.0),
            sugarPer100g = sugar100.coerceAtLeast(0.0),
            saturatedFatPer100g = satFat100.coerceAtLeast(0.0),
            sodiumMgPer100g = sodiumMg100.coerceAtLeast(0.0),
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
        val key = apiKeyRaw.ifBlank { "DEMO_KEY" }
        val queryCode = candidates.first()
        return runCatching {
            val encoded = URLEncoder.encode(queryCode, "UTF-8")
            val url = "https://api.nal.usda.gov/fdc/v1/foods/search?api_key=$key&query=$encoded&dataType=Branded&pageSize=10"
            val req = Request.Builder().url(url).get().build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonObject
                val foods = root["foods"]?.jsonArray ?: return@use null
                val matched = foods.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    .firstOrNull { food ->
                        val gtin = food["gtinUpc"]?.jsonPrimitive?.content.orEmpty()
                        gtin.isNotBlank() && BarcodeNormalizer.matchesSameGtin(gtin, queryCode)
                    } ?: return@use null
                parseUsdaFood(matched, queryCode)
            }
        }.getOrNull()
    }

    private fun searchUsdaFoods(query: String, apiKeyRaw: String): List<ScannedFoodProduct> {
        val key = apiKeyRaw.ifBlank { "DEMO_KEY" }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://api.nal.usda.gov/fdc/v1/foods/search?api_key=$key&query=$encoded&dataType=Foundation,SR%20Legacy,Branded&pageSize=12"
        val req = Request.Builder().url(url).get().build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val body = resp.body?.string().orEmpty()
            val root = json.parseToJsonElement(body).jsonObject
            val foods = root["foods"]?.jsonArray ?: return@use emptyList()
            foods.mapNotNull { el ->
                runCatching { parseUsdaFood(el.jsonObject, "") }.getOrNull()
            }
        }
    }

    private fun parseUsdaFood(food: JsonObject, fallbackCode: String): ScannedFoodProduct {
        val code = food["gtinUpc"]?.jsonPrimitive?.content?.ifBlank { fallbackCode } ?: fallbackCode
        val rawDesc = food["description"]?.jsonPrimitive?.content?.trim().orEmpty()
        val name = rawDesc.ifBlank { "USDA Food ($code)" }
            .let { if (it == it.uppercase() && it.length > 4) it.lowercase().replaceFirstChar { c -> c.uppercase() } else it }
        val brand = food["brandName"]?.jsonPrimitive?.content?.trim().orEmpty()
            .ifBlank { food["brandOwner"]?.jsonPrimitive?.content?.trim().orEmpty() }
        val servingSize = food["servingSize"]?.jsonPrimitive?.doubleOrNull?.coerceIn(5.0, 2000.0) ?: 100.0
        val servingUnit = food["servingSizeUnit"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { "g" }
        val householdServing = food["householdServingFullText"]?.jsonPrimitive?.content?.trim().orEmpty()
        val servingLabel = if (householdServing.isNotBlank()) "$householdServing (${servingSize.toInt()}$servingUnit)" else "${servingSize.toInt()}$servingUnit"

        val nutrients = food["foodNutrients"]?.jsonArray.orEmpty().mapNotNull { runCatching { it.jsonObject }.getOrNull() }
        fun findNutrient(ids: Set<Int>, numbers: Set<String>): Double {
            val match = nutrients.firstOrNull { n ->
                val nid = n["nutrientId"]?.jsonPrimitive?.intOrNull
                val nnum = n["nutrientNumber"]?.jsonPrimitive?.content
                (nid != null && nid in ids) || (nnum != null && nnum in numbers)
            }
            return match?.get("value")?.jsonPrimitive?.doubleOrNull ?: 0.0
        }

        val kcal100 = findNutrient(setOf(1008, 2047, 2048), setOf("208", "957", "958"))
        val pro100 = findNutrient(setOf(1003), setOf("203"))
        val carb100 = findNutrient(setOf(1005), setOf("205"))
        val fat100 = findNutrient(setOf(1004), setOf("204"))
        val fib100 = findNutrient(setOf(1079), setOf("291"))
        val sug100 = findNutrient(setOf(2000), setOf("269"))
        val sat100 = findNutrient(setOf(1258), setOf("606"))
        val sod100 = findNutrient(setOf(1093), setOf("307"))

        val ingredients = food["ingredients"]?.jsonPrimitive?.content.orEmpty()
        val (halalBadge, halalWarning) = NutritionEngine.evaluateHalalStatus(emptyList(), ingredients)

        return ScannedFoodProduct(
            barcode = code,
            name = name,
            brand = brand,
            servingSizeLabel = servingLabel,
            servingGrams = servingSize,
            caloriesPer100g = kcal100.coerceAtLeast(0.0),
            proteinPer100g = pro100.coerceAtLeast(0.0),
            carbsPer100g = carb100.coerceAtLeast(0.0),
            fatPer100g = fat100.coerceAtLeast(0.0),
            fiberPer100g = fib100.coerceAtLeast(0.0),
            sugarPer100g = sug100.coerceAtLeast(0.0),
            saturatedFatPer100g = sat100.coerceAtLeast(0.0),
            sodiumMgPer100g = sod100.coerceAtLeast(0.0),
            ingredientsText = ingredients,
            halalBadge = halalBadge,
            halalWarning = halalWarning,
            sourceDatabase = "USDA FDC",
        )
    }

    // ==================== 3. FATSECRET PLATFORM API (1.9M+ UK/GLOBAL SUPERMARKETS) ====================

    private fun lookupFatSecretBarcode(rawBarcode: String, settings: AppSettings): ScannedFoodProduct? {
        val gtin13 = BarcodeNormalizer.toGtin13(rawBarcode)
        val region = settings.fatSecretRegion.ifBlank { "GB" }.uppercase()

        // Path A: Try self-hosted VPS proxy first (handles FatSecret static IP whitelist!)
        if (settings.useServerBarcodeProxy && settings.serverUrl.isNotBlank()) {
            val proxied = runCatching {
                val url = "${settings.serverUrl.trimEnd('/')}/api/v1/nutrition/fatsecret/barcode/$gtin13?region=$region"
                val builder = Request.Builder().url(url).get()
                if (settings.fatSecretClientId.isNotBlank()) builder.header("X-FatSecret-Client-Id", settings.fatSecretClientId.trim())
                if (settings.fatSecretClientSecret.isNotBlank()) builder.header("X-FatSecret-Client-Secret", settings.fatSecretClientSecret.trim())
                http.newCall(builder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    val obj = json.parseToJsonElement(body).jsonObject
                    parseFatSecretFoodResponse(gtin13, obj)
                }
            }.getOrNull()
            if (proxied != null) return proxied
        }

        // Path B: Direct OAuth2 call if client credentials are supplied
        if (settings.fatSecretClientId.isBlank() || settings.fatSecretClientSecret.isBlank()) return null
        val token = fetchFatSecretOAuthToken(settings.fatSecretClientId.trim(), settings.fatSecretClientSecret.trim()) ?: return null

        for (reg in listOf(region, "US").distinct()) {
            val found = runCatching {
                val url = "https://platform.fatsecret.com/rest/food/barcode/find-by-id/v2?barcode=$gtin13&region=$reg&format=json"
                val req = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    val obj = json.parseToJsonElement(body).jsonObject
                    parseFatSecretFoodResponse(gtin13, obj)
                }
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun searchFatSecretViaProxy(query: String, settings: AppSettings): List<ScannedFoodProduct> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "${settings.serverUrl.trimEnd('/')}/api/v1/nutrition/fatsecret/search?q=$encoded&limit=6"
        val builder = Request.Builder().url(url).get()
        if (settings.fatSecretClientId.isNotBlank()) builder.header("X-FatSecret-Client-Id", settings.fatSecretClientId.trim())
        if (settings.fatSecretClientSecret.isNotBlank()) builder.header("X-FatSecret-Client-Secret", settings.fatSecretClientSecret.trim())
        return http.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val arr = root["items"]?.jsonArray ?: return@use emptyList()
            arr.mapNotNull { el ->
                runCatching { parseFatSecretFoodResponse("", el.jsonObject) }.getOrNull()
            }
        }
    }

    private fun checkFatSecretProxyStatus(settings: AppSettings): String? {
        if (!settings.useServerBarcodeProxy || settings.serverUrl.isBlank()) return null
        return runCatching {
            val url = "${settings.serverUrl.trimEnd('/')}/api/v1/nutrition/fatsecret/status"
            val builder = Request.Builder().url(url).get()
            if (settings.fatSecretClientId.isNotBlank()) builder.header("X-FatSecret-Client-Id", settings.fatSecretClientId.trim())
            if (settings.fatSecretClientSecret.isNotBlank()) builder.header("X-FatSecret-Client-Secret", settings.fatSecretClientSecret.trim())
            http.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val configured = obj["configured"]?.jsonPrimitive?.booleanOrNull == true
                val connected = obj["connected"]?.jsonPrimitive?.booleanOrNull == true
                val barcodeScope = obj["barcode_scope"]?.jsonPrimitive?.booleanOrNull == true
                val scope = obj["granted_scope"]?.jsonPrimitive?.content.orEmpty()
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
        val now = System.currentTimeMillis()
        cachedFatSecretToken?.let { tok ->
            if (now < cachedFatSecretTokenExpiryMs - 60_000L) return tok
        }
        for (scope in listOf("premier barcode localization", "barcode", "basic")) {
            val tok = runCatching {
                val form = FormBody.Builder()
                    .add("grant_type", "client_credentials")
                    .add("scope", scope)
                    .build()
                val req = Request.Builder()
                    .url("https://oauth.fatsecret.com/connect/token")
                    .header("Authorization", Credentials.basic(clientId, clientSecret))
                    .post(form)
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    val access = obj["access_token"]?.jsonPrimitive?.content ?: return@use null
                    val expiresIn = obj["expires_in"]?.jsonPrimitive?.intOrNull ?: 3600
                    cachedFatSecretToken = access
                    cachedFatSecretTokenExpiryMs = now + (expiresIn * 1000L)
                    access
                }
            }.getOrNull()
            if (tok != null) return tok
        }
        return null
    }

    private fun parseFatSecretFoodResponse(barcode: String, root: JsonObject): ScannedFoodProduct? {
        val food = root["food"]?.jsonObject ?: return null
        val name = food["food_name"]?.jsonPrimitive?.content?.trim().orEmpty()
        if (name.isBlank()) return null
        val brand = food["brand_name"]?.jsonPrimitive?.content?.trim().orEmpty()
        val servingsNode = food["servings"]?.jsonObject?.get("serving") ?: return null
        val servingsList: List<JsonObject> = when {
            servingsNode is kotlinx.serialization.json.JsonArray -> servingsNode.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            servingsNode is JsonObject -> listOf(servingsNode)
            else -> emptyList()
        }
        if (servingsList.isEmpty()) return null

        // Prefer a standardized 100g/100ml serving if FatSecret provides one
        val per100Serving = servingsList.firstOrNull { s ->
            val amt = s["metric_serving_amount"]?.jsonPrimitive?.doubleOrNull
            val unit = s["metric_serving_unit"]?.jsonPrimitive?.content?.lowercase()
            amt == 100.0 && (unit == "g" || unit == "ml")
        }
        val primary = servingsList.first()
        val srvGrams = primary["metric_serving_amount"]?.jsonPrimitive?.doubleOrNull?.coerceIn(5.0, 2000.0) ?: 100.0
        val srvLabel = primary["serving_description"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { "${srvGrams.toInt()}g" }

        val src = per100Serving ?: primary
        val scale = if (per100Serving != null) 1.0 else (100.0 / srvGrams)

        fun num(key: String): Double = round1((src[key]?.jsonPrimitive?.doubleOrNull ?: 0.0) * scale)

        return ScannedFoodProduct(
            barcode = barcode,
            name = name,
            brand = brand,
            servingSizeLabel = srvLabel,
            servingGrams = srvGrams,
            caloriesPer100g = num("calories").coerceAtLeast(0.0),
            proteinPer100g = num("protein").coerceAtLeast(0.0),
            carbsPer100g = num("carbohydrate").coerceAtLeast(0.0),
            fatPer100g = num("fat").coerceAtLeast(0.0),
            fiberPer100g = num("fiber").coerceAtLeast(0.0),
            sugarPer100g = num("sugar").coerceAtLeast(0.0),
            saturatedFatPer100g = num("saturated_fat").coerceAtLeast(0.0),
            sodiumMgPer100g = num("sodium").coerceAtLeast(0.0),
            sourceDatabase = "FatSecret",
        )
    }

    // ==================== 4. NUTRITIONIX API v2 (800K+ BRANDED & RESTAURANTS) ====================

    private fun lookupNutritionixBarcode(candidates: List<String>, appId: String, appKey: String): ScannedFoodProduct? {
        for (code in candidates) {
            val found = runCatching {
                val url = "https://trackapi.nutritionix.com/v2/search/item?upc=$code"
                val req = Request.Builder()
                    .url(url)
                    .header("x-app-id", appId)
                    .header("x-app-key", appKey)
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    val food = root["foods"]?.jsonArray?.firstOrNull()?.jsonObject ?: return@use null
                    parseNutritionixFood(code, food)
                }
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun searchNutritionixFoods(query: String, appId: String, appKey: String): List<ScannedFoodProduct> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://trackapi.nutritionix.com/v2/search/instant?query=$encoded&detailed=true"
        val req = Request.Builder()
            .url(url)
            .header("x-app-id", appId)
            .header("x-app-key", appKey)
            .get()
            .build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val branded = root["branded"]?.jsonArray.orEmpty().take(8)
            branded.mapNotNull { el -> runCatching { parseNutritionixFood("", el.jsonObject) }.getOrNull() }
        }
    }

    private fun parseNutritionixFood(fallbackCode: String, food: JsonObject): ScannedFoodProduct {
        val name = food["food_name"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { "Food Item" }
        val brand = food["brand_name"]?.jsonPrimitive?.content?.trim().orEmpty()
        val srvQty = food["serving_qty"]?.jsonPrimitive?.doubleOrNull ?: 1.0
        val srvUnit = food["serving_unit"]?.jsonPrimitive?.content?.trim().orEmpty()
        val srvGrams = food["serving_weight_grams"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > 0.0 } ?: 100.0
        val scale = 100.0 / srvGrams
        val imageUrl = food["photo"]?.jsonObject?.get("thumb")?.jsonPrimitive?.content?.ifBlank { null }
        val ingredients = food["nf_ingredient_statement"]?.jsonPrimitive?.content.orEmpty()
        val (halalBadge, halalWarning) = NutritionEngine.evaluateHalalStatus(emptyList(), ingredients)

        fun n(key: String): Double = round1((food[key]?.jsonPrimitive?.doubleOrNull ?: 0.0) * scale)

        return ScannedFoodProduct(
            barcode = fallbackCode,
            name = name,
            brand = brand,
            imageUrl = imageUrl,
            servingSizeLabel = "$srvQty $srvUnit (${srvGrams.toInt()}g)".trim(),
            servingGrams = srvGrams.coerceIn(5.0, 2000.0),
            caloriesPer100g = n("nf_calories").coerceAtLeast(0.0),
            proteinPer100g = n("nf_protein").coerceAtLeast(0.0),
            carbsPer100g = n("nf_total_carbohydrate").coerceAtLeast(0.0),
            fatPer100g = n("nf_total_fat").coerceAtLeast(0.0),
            fiberPer100g = n("nf_dietary_fiber").coerceAtLeast(0.0),
            sugarPer100g = n("nf_sugars").coerceAtLeast(0.0),
            saturatedFatPer100g = n("nf_saturated_fat").coerceAtLeast(0.0),
            sodiumMgPer100g = n("nf_sodium").coerceAtLeast(0.0),
            ingredientsText = ingredients,
            halalBadge = halalBadge,
            halalWarning = halalWarning,
            sourceDatabase = "Nutritionix",
        )
    }

    // ==================== 5. EDAMAM FOOD DATABASE API v2 (900K+ FOODS) ====================

    private fun lookupEdamamBarcode(candidates: List<String>, appId: String, appKey: String): ScannedFoodProduct? {
        for (code in candidates) {
            val found = runCatching {
                val url = "https://api.edamam.com/api/food-database/v2/parser?upc=$code&app_id=$appId&app_key=$appKey"
                val req = Request.Builder().url(url).get().build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    val hintFood = root["hints"]?.jsonArray?.firstOrNull()?.jsonObject?.get("food")?.jsonObject
                        ?: root["parsed"]?.jsonArray?.firstOrNull()?.jsonObject?.get("food")?.jsonObject
                        ?: return@use null
                    parseEdamamFood(code, hintFood)
                }
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun searchEdamamFoods(query: String, appId: String, appKey: String): List<ScannedFoodProduct> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://api.edamam.com/api/food-database/v2/parser?ingr=$encoded&app_id=$appId&app_key=$appKey"
        val req = Request.Builder().url(url).get().build()
        return http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            root["hints"]?.jsonArray.orEmpty().take(10).mapNotNull { el ->
                runCatching {
                    val food = el.jsonObject["food"]?.jsonObject ?: return@mapNotNull null
                    parseEdamamFood("", food)
                }.getOrNull()
            }
        }
    }

    private fun parseEdamamFood(fallbackCode: String, food: JsonObject): ScannedFoodProduct {
        val name = food["label"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { "Food Item" }
        val brand = food["brand"]?.jsonPrimitive?.content?.trim().orEmpty()
        val imageUrl = food["image"]?.jsonPrimitive?.content?.ifBlank { null }
        val ingredients = food["foodContentsLabel"]?.jsonPrimitive?.content.orEmpty()
        val nut = food["nutrients"]?.jsonObject
        val (halalBadge, halalWarning) = NutritionEngine.evaluateHalalStatus(emptyList(), ingredients)

        return ScannedFoodProduct(
            barcode = fallbackCode,
            name = name,
            brand = brand,
            imageUrl = imageUrl,
            servingSizeLabel = "100g",
            servingGrams = 100.0,
            caloriesPer100g = (nut?.get("ENERC_KCAL")?.jsonPrimitive?.doubleOrNull ?: 0.0).coerceAtLeast(0.0),
            proteinPer100g = (nut?.get("PROCNT")?.jsonPrimitive?.doubleOrNull ?: 0.0).coerceAtLeast(0.0),
            carbsPer100g = (nut?.get("CHOCDF")?.jsonPrimitive?.doubleOrNull ?: 0.0).coerceAtLeast(0.0),
            fatPer100g = (nut?.get("FAT")?.jsonPrimitive?.doubleOrNull ?: 0.0).coerceAtLeast(0.0),
            fiberPer100g = (nut?.get("FIBTG")?.jsonPrimitive?.doubleOrNull ?: 0.0).coerceAtLeast(0.0),
            ingredientsText = ingredients,
            halalBadge = halalBadge,
            halalWarning = halalWarning,
            sourceDatabase = "Edamam",
        )
    }

    // ==================== 6. UPCITEMDB FREE PRODUCT IDENTIFICATION FALLBACK ====================

    private fun lookupUpcItemDb(candidates: List<String>, apiKey: String): ScannedFoodProduct? {
        val code = candidates.first()
        return runCatching {
            val baseUrl = if (apiKey.isNotBlank()) "https://api.upcitemdb.com/prod/v1/lookup?upc=$code"
            else "https://api.upcitemdb.com/prod/trial/lookup?upc=$code"
            val builder = Request.Builder().url(baseUrl).get()
            if (apiKey.isNotBlank()) builder.header("user_key", apiKey)
            http.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val item = root["items"]?.jsonArray?.firstOrNull()?.jsonObject ?: return@use null
                val title = item["title"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (title.isBlank()) return@use null
                val brand = item["brand"]?.jsonPrimitive?.content?.trim().orEmpty()
                val img = item["images"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.content?.ifBlank { null }
                val sizeLabel = item["size"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { "100g" }
                val estGrams = extractGramsFromServingLabel(sizeLabel) ?: extractGramsFromServingLabel(title) ?: 100.0
                ScannedFoodProduct(
                    barcode = code,
                    name = title,
                    brand = brand,
                    imageUrl = img,
                    servingSizeLabel = sizeLabel,
                    servingGrams = estGrams.coerceIn(5.0, 2000.0),
                    sourceDatabase = "UPCitemdb",
                    needsMacros = true,
                )
            }
        }.getOrNull()
    }

    private fun extractGramsFromServingLabel(label: String): Double? {
        val m = Regex("""(\d+(?:\.\d+)?)\s*(?:g|ml)\b""", RegexOption.IGNORE_CASE).find(label)
        return m?.groupValues?.getOrNull(1)?.toDoubleOrNull()
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
}
