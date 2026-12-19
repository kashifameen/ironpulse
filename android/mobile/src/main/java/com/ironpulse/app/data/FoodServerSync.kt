package com.ironpulse.app.data

import com.ironpulse.shared.NutritionLogEntry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Food diary sync with the IronPulse server, so food logged on the phone shows on the website
 * and food logged on the website shows here.
 *
 * On the server each food carries the device it came from in its external id: "phone:<id>" for
 * this app, "web:<id>" for the website. The phone sends its complete diary for the last [DAYS]
 * days with a replace window, so foods deleted here are deleted there too; it reads back only the
 * website's foods, which it keeps as read-only entries with ids starting "web_".
 */
object FoodServerSync {
    const val DAYS = 30
    const val PHONE_PREFIX = "phone:"
    const val WEBSITE_PREFIX = "web:"

    fun window(today: LocalDate): Pair<String, String> =
        today.minusDays((DAYS - 1).toLong()).toString() to today.toString()

    /** The body for POST /api/v1/nutrition/logs/sync. */
    fun uploadBody(logs: List<NutritionLogEntry>, today: LocalDate): JsonObject {
        val (from, to) = window(today)
        val own = logs.filter { !it.isFromWebsite && it.dateKey in from..to }
        return buildJsonObject {
            put(
                "entries",
                buildJsonArray {
                    own.forEach { e ->
                        add(
                            buildJsonObject {
                                put("external_id", PHONE_PREFIX + e.id)
                                put("date_str", e.dateKey)
                                put("meal_slot", e.mealSlot)
                                put("name", e.name.take(200))
                                put("brand", e.brand.ifBlank { null })
                                put("calories", e.calories.toDouble())
                                put("protein_g", e.proteinGrams)
                                put("carbs_g", e.carbsGrams)
                                put("fat_g", e.fatGrams)
                                put("fiber_g", e.fiberGrams)
                                put("sugar_g", e.sugarGrams)
                                put("sodium_mg", e.sodiumMg)
                                put("source", e.source)
                            },
                        )
                    }
                },
            )
            put(
                "replace",
                buildJsonObject {
                    put("external_id_prefix", PHONE_PREFIX)
                    put("from_date", from)
                    put("to_date", to)
                },
            )
        }
    }

    /** The website's foods in the window, from GET /api/v1/nutrition/logs, as diary entries. */
    fun websiteEntries(rows: JsonElement, today: LocalDate): List<NutritionLogEntry> {
        val (from, to) = window(today)
        val list = rows as? JsonArray ?: return emptyList()
        return list.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            fun str(key: String) = o[key]?.let { (it as? JsonPrimitive)?.contentOrNull }
            fun dbl(key: String) = o[key]?.let { (it as? JsonPrimitive)?.doubleOrNull } ?: 0.0
            val ext = str("external_id") ?: return@mapNotNull null
            if (!ext.startsWith(WEBSITE_PREFIX) || ext.length <= WEBSITE_PREFIX.length) return@mapNotNull null
            val date = str("date_str")?.takeIf { it.length == 10 && it in from..to } ?: return@mapNotNull null
            NutritionLogEntry(
                id = NutritionLogEntry.WEBSITE_ID_PREFIX + ext.removePrefix(WEBSITE_PREFIX),
                dateKey = date,
                mealSlot = normalizeSlot(str("meal_slot")),
                name = (str("name") ?: "Food").take(200),
                brand = str("brand").orEmpty(),
                servingLabel = "logged on the website",
                calories = dbl("calories").roundToInt().coerceAtLeast(0),
                proteinGrams = dbl("protein_g").coerceAtLeast(0.0),
                carbsGrams = dbl("carbs_g").coerceAtLeast(0.0),
                fatGrams = dbl("fat_g").coerceAtLeast(0.0),
                fiberGrams = dbl("fiber_g").coerceAtLeast(0.0),
                sugarGrams = dbl("sugar_g").coerceAtLeast(0.0),
                sodiumMg = dbl("sodium_mg").coerceAtLeast(0.0),
                source = "website",
            )
        }
    }

    /**
     * The diary with the website's foods in the window replaced by [fromServer]; null when nothing
     * changed, so the caller can skip a write.
     */
    fun mergeWebsiteEntries(
        current: List<NutritionLogEntry>,
        fromServer: List<NutritionLogEntry>,
        today: LocalDate,
    ): List<NutritionLogEntry>? {
        val (from, to) = window(today)
        val before = current.filter { it.isFromWebsite && it.dateKey in from..to }
        if (before.map { it.copy(loggedAtEpochMs = 0L) }.toSet() == fromServer.map { it.copy(loggedAtEpochMs = 0L) }.toSet()) return null
        val stamp = System.currentTimeMillis()
        val incoming = fromServer.map { srv ->
            current.firstOrNull { it.id == srv.id }?.let { srv.copy(loggedAtEpochMs = it.loggedAtEpochMs) }
                ?: srv.copy(loggedAtEpochMs = stamp)
        }
        return current.filterNot { it.isFromWebsite && it.dateKey in from..to } + incoming
    }

    private fun normalizeSlot(raw: String?): String = when (raw?.lowercase()) {
        "breakfast", "lunch", "dinner", "snacks" -> raw.lowercase()
        "snack" -> "snacks"
        else -> "snacks"
    }
}
