package com.ironpulse.app.data

import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.SavedCustomMeal
import com.ironpulse.shared.ScannedFoodProduct
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import kotlin.math.roundToInt

/**
 * One-tap logging of favourite foods and usual meals (home-screen widget). Kept free of Android
 * types so the choice of items and the entries they produce can be unit tested.
 */
object QuickLog {
    const val KIND_FOOD = "food"
    const val KIND_MEAL = "meal"
    const val SOURCE = "quick_widget"

    data class Item(
        val kind: String,
        val key: String,
        val title: String,
        val detail: String,
    )

    fun foodKey(p: ScannedFoodProduct): String =
        "${p.barcode}|${p.name.trim().lowercase()}|${p.brand.trim().lowercase()}"

    /** Favourite foods first (one serving each), then usual meals, up to [limit]. */
    fun items(
        favorites: List<ScannedFoodProduct>,
        meals: List<SavedCustomMeal>,
        limit: Int = 4,
    ): List<Item> {
        val foods = favorites.map { p ->
            val grams = p.servingGrams.takeIf { it.isFinite() && it > 0.0 } ?: 100.0
            val m = NutritionEngine.scaleProductByGrams(p, grams)
            Item(
                kind = KIND_FOOD,
                key = foodKey(p),
                title = p.name,
                detail = "${m.calories} kcal · ${m.proteinGrams.roundToInt()}g protein",
            )
        }
        val usual = meals.map { meal ->
            Item(
                kind = KIND_MEAL,
                key = meal.id,
                title = meal.name,
                detail = "${meal.totalCalories} kcal · ${meal.totalProtein.roundToInt()}g protein",
            )
        }
        return (foods + usual).take(limit.coerceAtLeast(0))
    }

    /** The diary entries a tap on [kind]/[key] logs at [now]; empty when the item no longer exists. */
    fun entriesFor(
        kind: String,
        key: String,
        favorites: List<ScannedFoodProduct>,
        meals: List<SavedCustomMeal>,
        now: LocalDateTime = LocalDateTime.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<NutritionLogEntry> {
        val dateKey = now.toLocalDate().toString()
        val slot = NutritionEngine.mealSlotForHour(now.hour)
        val stamp = now.atZone(zone).toInstant().toEpochMilli()
        return when (kind) {
            KIND_FOOD -> {
                val product = favorites.firstOrNull { foodKey(it) == key } ?: return emptyList()
                val grams = product.servingGrams.takeIf { it.isFinite() && it > 0.0 } ?: 100.0
                listOf(
                    IronPulseViewModel.buildScannedNutritionEntry(
                        product = product,
                        grams = grams,
                        mealSlot = slot,
                        source = SOURCE,
                        dateKey = dateKey,
                        timestampMs = stamp,
                    ).first,
                )
            }
            KIND_MEAL -> {
                val meal = meals.firstOrNull { it.id == key } ?: return emptyList()
                meal.items.mapIndexed { idx, item ->
                    item.copy(
                        id = UUID.randomUUID().toString(),
                        dateKey = dateKey,
                        mealSlot = slot,
                        source = SOURCE,
                        loggedAtEpochMs = stamp + idx,
                    )
                }
            }
            else -> emptyList()
        }
    }
}
