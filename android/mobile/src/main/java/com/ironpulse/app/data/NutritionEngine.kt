package com.ironpulse.app.data

import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.DailyMacroTargets
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.ScannedFoodProduct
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

    /**
     * Computes Mifflin-St Jeor BMR, TDEE, and daily macro targets aligned to the user's
     * IronPulse profile (weight, height, age, gender, weekly training frequency & goal).
     */
    fun calculateTargets(
        settings: AppSettings,
        latestMeasurement: BodyMeasurement? = null,
        isTrainingDay: Boolean = false,
    ): DailyMacroTargets {
        val rawWeight = latestMeasurement?.bodyWeight ?: settings.startingBodyWeight ?: 80.0
        val weightKg = if (settings.weightUnit.equals("lb", ignoreCase = true)) {
            rawWeight / 2.20462
        } else {
            rawWeight
        }.coerceIn(35.0, 220.0)

        val heightCm = (settings.userHeightCm ?: 176).coerceIn(130, 225)
        val age = (settings.userAge ?: 28).coerceIn(14, 95)

        // Activity multiplier scales cleanly with weekly workout goal if user kept default
        val activity = when {
            settings.weeklyWorkoutGoal >= 6 -> 1.725
            settings.weeklyWorkoutGoal >= 4 -> 1.55
            settings.weeklyWorkoutGoal >= 2 -> 1.375
            else -> settings.activityLevel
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

        val defaultCals = (tdee + goalDelta).coerceAtLeast(1400)
        val targetCals = settings.customCalorieTarget?.coerceAtLeast(1200) ?: defaultCals

        val defaultPro = (weightKg * proteinPerKg).roundToInt().coerceIn(80, 300)
        val targetPro = settings.customProteinTarget?.coerceIn(60, 350) ?: defaultPro

        // 25% calories from healthy fats (9 kcal/g), remainder from performance carbs (4 kcal/g)
        val targetFat = ((targetCals * 0.25) / 9.0).roundToInt().coerceAtLeast(40)
        val remainingCals = (targetCals - (targetPro * 4) - (targetFat * 9)).coerceAtLeast(200)
        val targetCarbs = (remainingCals / 4.0).roundToInt()

        val waterBase = ((weightKg * 35.0) / 250.0).roundToInt() * 250
        val waterTarget = (waterBase + if (isTrainingDay) 500 else 0).coerceAtLeast(settings.waterGoalMl.coerceAtLeast(2250))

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
        )
    }

    fun summarizeDay(entries: List<NutritionLogEntry>, dateKey: String): DailyMacroSummary {
        val dayEntries = entries.filter { it.dateKey == dateKey }
        return DailyMacroSummary(
            calories = dayEntries.sumOf { it.calories },
            proteinGrams = (dayEntries.sumOf { it.proteinGrams } * 10.0).roundToInt() / 10.0,
            carbsGrams = (dayEntries.sumOf { it.carbsGrams } * 10.0).roundToInt() / 10.0,
            fatGrams = (dayEntries.sumOf { it.fatGrams } * 10.0).roundToInt() / 10.0,
            fiberGrams = (dayEntries.sumOf { it.fiberGrams } * 10.0).roundToInt() / 10.0,
            sugarGrams = (dayEntries.sumOf { it.sugarGrams } * 10.0).roundToInt() / 10.0,
            entryCount = dayEntries.size,
        )
    }

    fun scaleProductByGrams(product: ScannedFoodProduct, grams: Double): ScaledMacros {
        val factor = (grams.coerceAtLeast(1.0)) / 100.0
        return ScaledMacros(
            calories = (product.caloriesPer100g * factor).roundToInt(),
            proteinGrams = ((product.proteinPer100g * factor) * 10.0).roundToInt() / 10.0,
            carbsGrams = ((product.carbsPer100g * factor) * 10.0).roundToInt() / 10.0,
            fatGrams = ((product.fatPer100g * factor) * 10.0).roundToInt() / 10.0,
            fiberGrams = ((product.fiberPer100g * factor) * 10.0).roundToInt() / 10.0,
            sugarGrams = ((product.sugarPer100g * factor) * 10.0).roundToInt() / 10.0,
            saturatedFatGrams = ((product.saturatedFatPer100g * factor) * 10.0).roundToInt() / 10.0,
            sodiumMg = (product.sodiumMgPer100g * factor).roundToInt(),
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
        val rawWeight = latestMeasurement?.bodyWeight ?: settings.startingBodyWeight ?: 80.0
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
            else -> settings.activityLevel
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
