package com.ironpulse.app.data

import com.ironpulse.shared.ScannedFoodProduct
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class OpenFoodFactsClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    suspend fun lookupBarcode(barcode: String): Result<ScannedFoodProduct> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = barcode.trim().filter { it.isDigit() }
            if (clean.length < 6) error("Enter a valid barcode (at least 6 digits)")
            val url = "https://world.openfoodfacts.org/api/v2/product/$clean.json" +
                "?fields=code,product_name,product_name_en,brands,image_front_small_url,image_front_url,serving_size,serving_quantity,nutriments,nutriscore_grade,labels_tags,ingredients_text,ingredients_text_en"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "IronPulse/3.0 (Android Fitness & Meal Prep)")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Product not found (HTTP ${resp.code})")
                val body = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonObject
                val status = root["status"]?.jsonPrimitive?.intOrNull ?: 0
                if (status != 1) error("Barcode $clean not found in Open Food Facts — try Food Search or Quick Add!")
                val prod = root["product"]?.jsonObject ?: error("Missing product payload")
                parseProduct(clean, prod)
            }
        }
    }

    suspend fun searchFoods(query: String): Result<List<ScannedFoodProduct>> = withContext(Dispatchers.IO) {
        runCatching {
            val q = query.trim()
            if (q.length < 2) return@runCatching emptyList()
            val encoded = URLEncoder.encode(q, "UTF-8")
            val url = "https://world.openfoodfacts.org/cgi/search.pl?search_terms=$encoded&search_simple=1&action=process&json=1&page_size=20" +
                "&fields=code,product_name,product_name_en,brands,image_front_small_url,serving_size,serving_quantity,nutriments,nutriscore_grade,labels_tags,ingredients_text,ingredients_text_en"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "IronPulse/3.0 (Android Fitness & Meal Prep)")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Search failed (HTTP ${resp.code})")
                val body = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonObject
                val arr = root["products"]?.jsonArray ?: return@runCatching emptyList()
                arr.mapNotNull { el ->
                    runCatching {
                        val obj = el.jsonObject
                        val code = obj["code"]?.jsonPrimitive?.content.orEmpty()
                        val parsed = parseProduct(code, obj)
                        if (parsed.name.isBlank()) null else parsed
                    }.getOrNull()
                }
            }
        }
    }

    private fun parseProduct(fallbackCode: String, prod: JsonObject): ScannedFoodProduct {
        val code = prod["code"]?.jsonPrimitive?.content?.ifBlank { fallbackCode } ?: fallbackCode
        val name = prod["product_name_en"]?.jsonPrimitive?.content?.trim().orEmpty()
            .ifBlank { prod["product_name"]?.jsonPrimitive?.content?.trim().orEmpty() }
            .ifBlank { "Food Item ($code)" }
        val brand = prod["brands"]?.jsonPrimitive?.content?.trim().orEmpty()
        val imageUrl = prod["image_front_small_url"]?.jsonPrimitive?.content?.ifBlank { null }
            ?: prod["image_front_url"]?.jsonPrimitive?.content?.ifBlank { null }

        val servingLabel = prod["serving_size"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { "100g" }
        val servingQty = prod["serving_quantity"]?.jsonPrimitive?.doubleOrNull
            ?: extractGramsFromServingLabel(servingLabel)
            ?: 100.0

        val nut = prod["nutriments"]?.jsonObject
        val kcal100 = nut?.get("energy-kcal_100g")?.jsonPrimitive?.doubleOrNull
            ?: nut?.get("energy-kcal")?.jsonPrimitive?.doubleOrNull
            ?: ((nut?.get("energy_100g")?.jsonPrimitive?.doubleOrNull ?: 0.0) / 4.184)
        val protein100 = nut?.get("proteins_100g")?.jsonPrimitive?.doubleOrNull
            ?: nut?.get("proteins")?.jsonPrimitive?.doubleOrNull ?: 0.0
        val carbs100 = nut?.get("carbohydrates_100g")?.jsonPrimitive?.doubleOrNull
            ?: nut?.get("carbohydrates")?.jsonPrimitive?.doubleOrNull ?: 0.0
        val fat100 = nut?.get("fat_100g")?.jsonPrimitive?.doubleOrNull
            ?: nut?.get("fat")?.jsonPrimitive?.doubleOrNull ?: 0.0
        val fiber100 = nut?.get("fiber_100g")?.jsonPrimitive?.doubleOrNull
            ?: nut?.get("fiber")?.jsonPrimitive?.doubleOrNull ?: 0.0
        val sugar100 = nut?.get("sugars_100g")?.jsonPrimitive?.doubleOrNull
            ?: nut?.get("sugars")?.jsonPrimitive?.doubleOrNull ?: 0.0

        val nutriScore = prod["nutriscore_grade"]?.jsonPrimitive?.content?.uppercase()?.takeIf { it in setOf("A", "B", "C", "D", "E") }
        val labels = prod["labels_tags"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content } ?: emptyList()
        val ingredients = prod["ingredients_text_en"]?.jsonPrimitive?.content
            ?: prod["ingredients_text"]?.jsonPrimitive?.content ?: ""
        val (halalBadge, halalWarning) = NutritionEngine.evaluateHalalStatus(labels, ingredients)

        return ScannedFoodProduct(
            barcode = code,
            name = name,
            brand = brand,
            imageUrl = imageUrl,
            servingSizeLabel = servingLabel,
            servingGrams = servingQty.coerceIn(5.0, 2000.0),
            caloriesPer100g = kcal100.coerceAtLeast(0.0),
            proteinPer100g = protein100.coerceAtLeast(0.0),
            carbsPer100g = carbs100.coerceAtLeast(0.0),
            fatPer100g = fat100.coerceAtLeast(0.0),
            fiberPer100g = fiber100.coerceAtLeast(0.0),
            sugarPer100g = sugar100.coerceAtLeast(0.0),
            nutriScore = nutriScore,
            halalBadge = halalBadge,
            halalWarning = halalWarning,
        )
    }

    private fun extractGramsFromServingLabel(label: String): Double? {
        val m = Regex("""(\d+(?:\.\d+)?)\s*(?:g|ml)\b""", RegexOption.IGNORE_CASE).find(label)
        return m?.groupValues?.getOrNull(1)?.toDoubleOrNull()
    }
}
