package com.ironpulse.app.data

import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.DailyMacroTargets
import com.ironpulse.shared.FitbitAirSnapshot
import com.ironpulse.shared.NutritionBase
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.ScannedFoodProduct
import java.time.LocalDate
import kotlin.math.roundToInt

data class DailyMacroSummary(
    val calories: Int,
    val proteinGrams: Double,
    val carbsGrams: Double,
    val fatGrams: Double,
    val fiberGrams: Double = 0.0,
    val sugarGrams: Double = 0.0,
    val entryCount: Int,
)

data class ScaledMacros(
    val calories: Int,
    val proteinGrams: Double,
    val carbsGrams: Double,
    val fatGrams: Double,
    val fiberGrams: Double = 0.0,
    val sugarGrams: Double = 0.0,
    val saturatedFatGrams: Double = 0.0,
    val sodiumMg: Int = 0,
)

object NutritionEngine {
    /**
     * The smallest serving a food database or label can give. Sweeteners, spices and supplements
     * come in 0.5–2 g servings; a larger floor would make their per-100 g values far too low.
     */
    const val MIN_SERVING_GRAMS = 0.5


    /** Converts centimetres to (feet, inches), e.g. 175 cm -> 5 ft 9 in, 183 cm -> 6 ft 0 in. */
    fun cmToFeetInches(cm: Int): Pair<Int, Int> {
        val totalInches = (cm.coerceIn(90, 250) / 2.54).roundToInt()
        return (totalInches / 12) to (totalInches % 12)
    }

    /** Converts feet & inches to centimetres, e.g. 5 ft 9 in -> 175 cm, 6 ft 0 in -> 183 cm. */
    fun feetInchesToCm(feet: Int, inches: Int): Int {
        val safeFeet = feet.coerceIn(3, 8)
        val safeInches = inches.coerceIn(0, 11)
        return ((safeFeet * 12 + safeInches) * 2.54).roundToInt()
    }

    /** Formats height in cm as "5'9\" (175 cm)". */
    fun formatFeetInches(cm: Int): String {
        val (ft, inch) = cmToFeetInches(cm)
        return "$ft'$inch\" ($cm cm)"
    }

    private fun Double.safeFinite(default: Double = 0.0): Double =
        if (isFinite()) this else default

    private fun safeRound1(v: Double): Double {
        val finite = v.safeFinite(0.0).coerceIn(0.0, 1_000_000.0)
        return (finite * 10.0).roundToInt() / 10.0
    }

    private fun safeRoundInt(v: Double): Int =
        v.safeFinite(0.0).coerceIn(0.0, 1_000_000.0).roundToInt()

    /**
     * Computes Mifflin-St Jeor BMR, TDEE, and daily macro targets aligned to the user's
     * IronPulse profile (weight, height, age, gender, weekly training frequency & goal).
     *
     * When [AppSettings.useWearableActivityInTdee] is on and today's [biometrics] are supplied, a
     * bounded wearable activity bonus is added to the calorie target (only when the user has NOT
     * set a custom calorie target) and to the water target.
     */
    fun calculateTargets(
        settings: AppSettings,
        latestMeasurement: BodyMeasurement? = null,
        isTrainingDay: Boolean = false,
        biometrics: FitbitAirSnapshot? = null,
        todayDateKey: String = LocalDate.now().toString(),
        adaptiveCalories: Int? = null,
        trainingDaysPerWeek: Int = 0,
    ): DailyMacroTargets {
        val rawWeight = (latestMeasurement?.bodyWeight ?: settings.startingBodyWeight ?: 80.0).safeFinite(80.0)
        val weightKg = if (settings.weightUnit.equals("lb", ignoreCase = true)) {
            rawWeight / 2.20462
        } else {
            rawWeight
        }.coerceIn(35.0, 220.0)

        val heightCm = (settings.userHeightCm ?: 176).coerceIn(130, 225)
        val age = (settings.userAge ?: 28).coerceIn(14, 95)

        // An activity level the user explicitly picked wins; only the untouched default (1.55)
        // is inferred from the weekly workout goal.
        val chosenActivity = settings.activityLevel.safeFinite(1.55)
        val activity = when {
            kotlin.math.abs(chosenActivity - 1.55) > 1e-6 -> chosenActivity.coerceIn(1.1, 2.5)
            settings.weeklyWorkoutGoal >= 6 -> 1.725
            settings.weeklyWorkoutGoal >= 4 -> 1.55
            settings.weeklyWorkoutGoal >= 2 -> 1.375
            else -> settings.activityLevel.safeFinite(1.55).coerceIn(1.1, 2.5)
        }

        val bmrBase = (10.0 * weightKg) + (6.25 * heightCm) - (5.0 * age)
        val bmr = (if (settings.userGender.equals("female", ignoreCase = true)) bmrBase - 161.0 else bmrBase + 5.0)
            .roundToInt()
            .coerceAtLeast(1100)

        val tdee = (bmr * activity).roundToInt()

        val (goalDelta, baseLabel, proteinPerKg) = when (settings.fitnessGoal.lowercase()) {
            "muscle_building" -> Triple(300, "+300 kcal Lean Bulk", 2.2)
            "strength" -> Triple(250, "+250 kcal Strength Fuel", 2.2)
            "fat_loss" -> Triple(-500, "-500 kcal Fat Loss", 2.2)
            "athletic" -> Triple(if (isTrainingDay) 200 else 0, if (isTrainingDay) "Training Day Fuel" else "Athletic Balance", 2.0)
            else -> Triple(0, "Maintenance", 2.0)
        }

        val useWearable = settings.useWearableActivityInTdee && biometrics != null
        val (rawCalBonus, waterBonus, wearableSteps) = if (useWearable) {
            BiometricsMergeEngine.computeWearableActivityAdjustment(biometrics, todayDateKey)
        } else {
            Triple(0, 0, 0)
        }
        // A user-chosen calorie target is never silently altered by wearable data.
        val calBonus = if (settings.customCalorieTarget == null) rawCalBonus else 0
        val biometricsIsToday = useWearable &&
            (biometrics!!.dateStr.isBlank() || biometrics.dateStr == todayDateKey)

        val defaultCals = (tdee + goalDelta + calBonus).coerceAtLeast(1400)
        val adaptiveCals = adaptiveCalories?.takeIf { settings.adaptiveAutoUpdate && settings.customCalorieTarget == null }
            ?.coerceIn(1200, 5000)
        val baseCals = settings.customCalorieTarget?.coerceAtLeast(1200) ?: adaptiveCals ?: defaultCals
        val cycleFactor = if (settings.trainingDayCarbCycling) carbCycleFactor(isTrainingDay, trainingDaysPerWeek) else 1.0
        val targetCals = (baseCals * cycleFactor).roundToInt()

        val defaultPro = (weightKg * proteinPerKg).roundToInt().coerceIn(80, 300)
        val targetPro = settings.customProteinTarget?.coerceIn(60, 350) ?: defaultPro

        // 25% calories from healthy fats (9 kcal/g), remainder from performance carbs (4 kcal/g).
        // Fat is set from the un-cycled target so training/rest swings land on carbs only.
        val targetFat = ((baseCals * 0.25) / 9.0).roundToInt().coerceAtLeast(40)
        val remainingCals = (targetCals - (targetPro * 4) - (targetFat * 9)).coerceAtLeast(200)
        val targetCarbs = (remainingCals / 4.0).roundToInt()

        val waterBase = ((weightKg * 35.0) / 250.0).roundToInt() * 250
        val waterTarget = (waterBase + (if (isTrainingDay) 500 else 0) + waterBonus)
            .coerceAtLeast(settings.waterGoalMl.coerceAtLeast(2250))

        return DailyMacroTargets(
            bmr = bmr,
            tdee = tdee,
            targetCalories = targetCals,
            targetProteinGrams = targetPro,
            targetCarbsGrams = targetCarbs,
            targetFatGrams = targetFat,
            waterTargetMl = waterTarget,
            goalLabel = baseLabel,
            isTrainingDayBoost = isTrainingDay,
            wearableActivityBonusKcal = calBonus,
            wearableStepsToday = if (biometricsIsToday && wearableSteps > 0) wearableSteps else null,
            wearableActiveCalories = if (biometricsIsToday) biometrics?.activeCaloriesBurned else null,
            dayType = when {
                !settings.trainingDayCarbCycling || cycleFactor == 1.0 -> ""
                isTrainingDay -> "training"
                else -> "rest"
            },
            adaptiveApplied = adaptiveCals != null && settings.customCalorieTarget == null,
            targetFiberGrams = fiberTarget(targetCals),
        )
    }

    /** 14 g of fibre per 1000 kcal (the usual dietary guideline), kept between 20 and 45 g. */
    fun fiberTarget(targetCalories: Int): Int =
        (targetCalories / 1000.0 * 14.0).roundToInt().coerceIn(20, 45)

    /**
     * Changes how much of a logged food was eaten. [factor] is new amount / old amount;
     * every nutrient scales with it and the label follows ("150g" becomes "225g").
     * Nutrients are worked out from the entry as first logged ([NutritionLogEntry.base]), so
     * shrinking an entry and growing it back gives the original numbers, not rounded-away zeros.
     */
    fun rescaleEntry(entry: NutritionLogEntry, factor: Double): NutritionLogEntry {
        val f = factor.safeFinite(1.0).coerceIn(0.001, 1000.0)
        if (f == 1.0) return entry
        val gramsLabel = GRAMS_LABEL.matchEntire(entry.servingLabel.trim())
        val currentAmount = (gramsLabel?.groupValues?.get(1)?.toDoubleOrNull() ?: entry.servings.safeFinite(1.0))
            .takeIf { it > 0.0 } ?: 1.0
        val base = entry.base?.takeIf { it.amount > 0.0 && it.amount.isFinite() } ?: NutritionBase(
            amount = currentAmount,
            servings = entry.servings.safeFinite(1.0),
            calories = entry.calories.toDouble(),
            proteinGrams = entry.proteinGrams,
            carbsGrams = entry.carbsGrams,
            fatGrams = entry.fatGrams,
            fiberGrams = entry.fiberGrams,
            sugarGrams = entry.sugarGrams,
            saturatedFatGrams = entry.saturatedFatGrams,
            sodiumMg = entry.sodiumMg,
        )
        val newAmount = currentAmount * f
        val k = (newAmount / base.amount).coerceIn(0.0001, 10_000.0)
        val newServings = (base.servings * k).coerceIn(0.001, 1000.0)
        val newLabel = if (gramsLabel != null) {
            "${formatGrams(newAmount)}${gramsLabel.groupValues[2]}"
        } else {
            "${formatAmount(newServings)} × serving"
        }
        return entry.copy(
            servings = newServings,
            servingLabel = newLabel,
            calories = safeRoundInt(base.calories * k),
            proteinGrams = safeRound1(base.proteinGrams * k),
            carbsGrams = safeRound1(base.carbsGrams * k),
            fatGrams = safeRound1(base.fatGrams * k),
            fiberGrams = safeRound1(base.fiberGrams * k),
            sugarGrams = safeRound1(base.sugarGrams * k),
            saturatedFatGrams = safeRound1(base.saturatedFatGrams * k),
            sodiumMg = safeRound1(base.sodiumMg * k),
            base = base,
        )
    }

    /** Whole grams from 10 g up; one decimal below that, so "0.5g" of a spice isn't "1g". */
    private fun formatGrams(g: Double): String =
        if (g >= 10.0) g.roundToInt().toString()
        else ((g * 10.0).roundToInt().coerceAtLeast(1) / 10.0).let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }

    /** Grams eaten for a "150g"/"250ml" label, or null when the entry is counted in servings. */
    fun entryGrams(entry: NutritionLogEntry): Double? =
        GRAMS_LABEL.matchEntire(entry.servingLabel.trim())?.groupValues?.get(1)?.toDoubleOrNull()

    fun formatAmount(v: Double): String {
        val r = (v * 100.0).roundToInt() / 100.0
        return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
    }

    private val GRAMS_LABEL = Regex("""^(\d+(?:\.\d+)?)\s*(g|ml)$""", RegexOption.IGNORE_CASE)

    /** Nutrition for [portionsEaten] portions of a recipe that makes [UserRecipe.portions] portions. */
    fun recipePortionMacros(recipe: com.ironpulse.shared.UserRecipe, portionsEaten: Double = 1.0): ScaledMacros {
        val share = portionsEaten.safeFinite(1.0).coerceIn(0.05, 100.0) /
            recipe.portions.safeFinite(1.0).coerceIn(0.25, 1000.0)
        var kcal = 0.0; var p = 0.0; var c = 0.0; var f = 0.0
        var fib = 0.0; var sug = 0.0; var sat = 0.0; var sod = 0.0
        for (ing in recipe.ingredients) {
            val m = scaleProductByGrams(ing.product, ing.grams)
            kcal += m.calories; p += m.proteinGrams; c += m.carbsGrams; f += m.fatGrams
            fib += m.fiberGrams; sug += m.sugarGrams; sat += m.saturatedFatGrams; sod += m.sodiumMg
        }
        return ScaledMacros(
            calories = safeRoundInt(kcal * share),
            proteinGrams = safeRound1(p * share),
            carbsGrams = safeRound1(c * share),
            fatGrams = safeRound1(f * share),
            fiberGrams = safeRound1(fib * share),
            sugarGrams = safeRound1(sug * share),
            saturatedFatGrams = safeRound1(sat * share),
            sodiumMg = safeRoundInt(sod * share),
        )
    }

    /** Weight of one portion in grams, for the entry label. */
    fun recipePortionGrams(recipe: com.ironpulse.shared.UserRecipe): Int =
        (recipe.ingredients.sumOf { it.grams.safeFinite() } / recipe.portions.safeFinite(1.0).coerceIn(0.25, 1000.0)).roundToInt()

    /** The meal a food is most likely for at [hour] (0-23). */
    fun mealSlotForHour(hour: Int): String = when (hour) {
        in 4..10 -> "breakfast"
        in 11..14 -> "lunch"
        in 17..21 -> "dinner"
        else -> "snacks"
    }

    /**
     * Calorie multiplier for training/rest days that keeps the weekly total unchanged:
     * T·train + (7−T)·rest = 7. Training days get up to +15%, and rest days never drop below 85%.
     */
    fun carbCycleFactor(isTrainingDay: Boolean, trainingDaysPerWeek: Int): Double {
        val t = trainingDaysPerWeek
        if (t <= 0 || t >= 7) return 1.0
        val boost = minOf(0.15, 0.15 * (7 - t) / t)
        return if (isTrainingDay) 1.0 + boost else 1.0 - boost * t / (7 - t)
    }

    /**
     * Last-7-days food stats ending at [endDateKey] (inclusive). Averages count only days that have
     * at least one entry; "on target" means within ±10% of [targetCalories].
     */
    fun weeklyStats(
        entries: List<NutritionLogEntry>,
        endDateKey: String,
        targetCalories: Int,
        targetProtein: Int,
    ): WeeklyNutritionStats {
        val end = runCatching { LocalDate.parse(endDateKey) }.getOrElse { LocalDate.now() }
        val days = (0L..6L).map { end.minusDays(it).toString() }.toSet()
        val byDay = entries.filter { it.dateKey in days }.groupBy { it.dateKey }
        val dayCals = byDay.mapValues { (_, list) -> list.sumOf { it.calories.coerceAtLeast(0) } }
        val dayPro = byDay.mapValues { (_, list) -> list.sumOf { it.proteinGrams.safeFinite().coerceAtLeast(0.0) } }
        val logged = dayCals.size
        val onTarget = dayCals.values.count { targetCalories > 0 && kotlin.math.abs(it - targetCalories) <= targetCalories * 0.10 }
        val proteinHit = dayPro.values.count { targetProtein > 0 && it >= targetProtein * 0.9 }
        return WeeklyNutritionStats(
            daysLogged = logged,
            avgCalories = if (logged == 0) 0 else (dayCals.values.sum().toDouble() / logged).roundToInt(),
            avgProteinGrams = if (logged == 0) 0 else (dayPro.values.sum() / logged).roundToInt(),
            daysOnCalorieTarget = onTarget,
            daysProteinHit = proteinHit,
        )
    }

    fun summarizeDay(entries: List<NutritionLogEntry>, dateKey: String): DailyMacroSummary {
        val dayEntries = entries.filter { it.dateKey == dateKey }
        val totalCals = dayEntries.sumOf { it.calories.coerceAtLeast(0).toLong() }
            .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        return DailyMacroSummary(
            calories = totalCals,
            proteinGrams = safeRound1(dayEntries.sumOf { it.proteinGrams.safeFinite().coerceAtLeast(0.0) }),
            carbsGrams = safeRound1(dayEntries.sumOf { it.carbsGrams.safeFinite().coerceAtLeast(0.0) }),
            fatGrams = safeRound1(dayEntries.sumOf { it.fatGrams.safeFinite().coerceAtLeast(0.0) }),
            fiberGrams = safeRound1(dayEntries.sumOf { it.fiberGrams.safeFinite().coerceAtLeast(0.0) }),
            sugarGrams = safeRound1(dayEntries.sumOf { it.sugarGrams.safeFinite().coerceAtLeast(0.0) }),
            entryCount = dayEntries.size,
        )
    }

    fun scaleProductByGrams(product: ScannedFoodProduct, grams: Double): ScaledMacros {
        val fallbackGrams = product.servingGrams.safeFinite(100.0).takeIf { it > 0.0 } ?: 100.0
        val safeGrams = grams.safeFinite(fallbackGrams).coerceIn(0.1, 10_000.0)
        val factor = safeGrams / 100.0
        return ScaledMacros(
            calories = safeRoundInt(product.caloriesPer100g.safeFinite().coerceAtLeast(0.0) * factor),
            proteinGrams = safeRound1(product.proteinPer100g.safeFinite().coerceAtLeast(0.0) * factor),
            carbsGrams = safeRound1(product.carbsPer100g.safeFinite().coerceAtLeast(0.0) * factor),
            fatGrams = safeRound1(product.fatPer100g.safeFinite().coerceAtLeast(0.0) * factor),
            fiberGrams = safeRound1(product.fiberPer100g.safeFinite().coerceAtLeast(0.0) * factor),
            sugarGrams = safeRound1(product.sugarPer100g.safeFinite().coerceAtLeast(0.0) * factor),
            saturatedFatGrams = safeRound1(product.saturatedFatPer100g.safeFinite().coerceAtLeast(0.0) * factor),
            sodiumMg = safeRoundInt(product.sodiumMgPer100g.safeFinite().coerceAtLeast(0.0) * factor),
        )
    }

    /** Inspects labels & ingredients across all barcode databases for instant Halal guidance. */
    fun evaluateHalalStatus(
        labelsTags: List<String>,
        ingredientsText: String,
    ): Pair<String?, String?> {
        val hasHalalLabel = labelsTags.any { it.contains("halal", ignoreCase = true) }
        val lowerIng = ingredientsText.lowercase()
        val nonHalalHits = listOf(
            "pork", "bacon", "lard", "ham", "prosciutto", "pancetta", "chorizo", "salami", "pepperoni",
            "gelatin", "gelatine", "e441", "carmine", "cochineal", "e120", "shellac", "e904",
            "wine", "alcohol", "ethanol", "rum", "beer", "brandy", "whisky", "whiskey", "cognac", "sherry", "cider", "mirin",
        )
            .filter { kw -> Regex("\\b$kw\\b").containsMatchIn(lowerIng) }
            .filterNot { kw ->
                // Don't flag beef/turkey/halal bacon or halal/beef/fish/plant gelatin or alcohol-free
                (kw == "bacon" && (lowerIng.contains("turkey bacon") || lowerIng.contains("beef bacon") || lowerIng.contains("halal bacon"))) ||
                    (kw == "ham" && (lowerIng.contains("turkey ham") || lowerIng.contains("chicken ham") || lowerIng.contains("halal ham"))) ||
                    ((kw == "gelatin" || kw == "gelatine") && (lowerIng.contains("halal gelatin") || lowerIng.contains("beef gelatin") || lowerIng.contains("bovine gelatin") || lowerIng.contains("fish gelatin"))) ||
                    (kw == "alcohol" && (lowerIng.contains("alcohol free") || lowerIng.contains("alcohol-free") || lowerIng.contains("0% alcohol"))) ||
                    (kw == "cider" && lowerIng.contains("cider vinegar")) ||
                    (kw == "wine" && lowerIng.contains("wine vinegar"))
            }

        val badge = if (hasHalalLabel) "✓ Halal Certified" else null
        val warning = if (nonHalalHits.isNotEmpty()) {
            "Check ingredients: mentions ${nonHalalHits.distinct().joinToString(", ")}"
        } else null
        return badge to warning
    }

    /** Builds the JSON profile payload injected into Clean Cooking's TDEE & Meal Prep engine. */
    fun buildCleanCookingProfileJson(
        settings: AppSettings,
        latestMeasurement: BodyMeasurement? = null,
    ): String {
        val rawWeight = (latestMeasurement?.bodyWeight ?: settings.startingBodyWeight ?: 80.0)
            .safeFinite(80.0)
            .coerceIn(35.0, 500.0)
        val weightKg = if (settings.weightUnit.equals("lb", ignoreCase = true)) {
            ((rawWeight / 2.20462) * 10.0).roundToInt() / 10.0
        } else {
            (rawWeight * 10.0).roundToInt() / 10.0
        }
        val height = settings.userHeightCm ?: 176
        val age = settings.userAge ?: 28
        val gender = if (settings.userGender.equals("female", ignoreCase = true)) "female" else "male"
        val activity = when {
            settings.weeklyWorkoutGoal >= 6 -> 1.725
            settings.weeklyWorkoutGoal >= 4 -> 1.55
            settings.weeklyWorkoutGoal >= 2 -> 1.375
            else -> settings.activityLevel.safeFinite(1.55).coerceIn(1.1, 2.5)
        }
        val cleanGoal = when (settings.fitnessGoal.lowercase()) {
            "muscle_building", "strength" -> "bulk"
            "fat_loss" -> "cut"
            else -> "maintain"
        }
        val prepDays = settings.weeklyWorkoutGoal.coerceIn(2, 7)
        return """{"weight":$weightKg,"height":$height,"age":$age,"gender":"$gender","activity":$activity,"unit":"kg","goal":"$cleanGoal","prepDays":$prepDays}"""
    }
}

data class WeeklyNutritionStats(
    val daysLogged: Int,
    val avgCalories: Int,
    val avgProteinGrams: Int,
    val daysOnCalorieTarget: Int,
    val daysProteinHit: Int,
)
