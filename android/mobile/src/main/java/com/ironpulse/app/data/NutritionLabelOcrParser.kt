package com.ironpulse.app.data

import com.ironpulse.app.data.NutritionEngine.MIN_SERVING_GRAMS
import kotlin.math.round

data class ParsedNutritionLabel(
    val caloriesPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val fiberPer100g: Double = 0.0,
    val sugarPer100g: Double = 0.0,
    val saturatedFatPer100g: Double = 0.0,
    val sodiumMgPer100g: Double = 0.0,
    val servingGrams: Double = 100.0,
    val detectedBasis: String = "per 100g",
    val fieldsDetectedCount: Int = 0,
)

/**
 * On-Device Nutrition Label OCR Parser (UK/EU "Typical Values" + US "Nutrition Facts").
 * Pairs with Google ML Kit Text Recognition so any food NOT in online databases can be
 * scanned straight off the back of the packet and saved to the user's Personal Barcode Vault!
 */
object NutritionLabelOcrParser {

    private val thousandsCommaRegex = Regex("""(\d),(\d{3})(?!\d)""")
    private val decimalCommaRegex = Regex("""(\d),(\d{1,2})(?!\d)""")
    private val digitThenOcrZeroRegex = Regex("""(\d)[oO](?=[\doO.,]|\s*(?:g|mg|kj|kcal|ml)\b)""")
    private val leadingOcrZeroRegex = Regex("""(^|[\s:<\-])[oO](?=[.,]\d|\s*(?:g|mg|kj|kcal)\b)""")
    private val leadingOcrOneRegex = Regex("""(^|[\s:<\-])[lI](?=\d)""")
    private val midOcrOneRegex = Regex("""(\d)[lI](?=\d)""")
    private val caloriesOcrZeroRegex = Regex("""(calories\s*[:\-]?\s*)[oO](?=\s|$)""", RegexOption.IGNORE_CASE)
    private val excludedFatPrefixRegex = Regex("""(?:saturated|unsaturated|mono[\w-]*|poly[\w-]*|trans|from)\s*$""")

    fun parse(rawOcrText: String): ParsedNutritionLabel? {
        if (rawOcrText.isBlank()) return null

        val normalized = normalizeOcrText(rawOcrText)
        val lower = normalized.lowercase()

        // Detect serving size in grams/ml (e.g. "Serving size: 2/3 cup (55g)", "(45g / 1.6oz)", or "Per 30g serving")
        val servingGrams = (extractServingGrams(lower) ?: 100.0).safeFinite(100.0).coerceIn(MIN_SERVING_GRAMS, 2000.0)

        // Detect whether the label's primary column is per 100g/100ml (UK/EU standard) vs per serving (US).
        // Require header-like context so US prose like "made with 100g fruit" doesn't override per-serving scaling.
        val hasPer100 = Regex("""(?:per|typical\s+values(?:\s+per)?|values\s+per|/|in)\s*100\s*(?:g|ml)\b""").containsMatchIn(lower) ||
            Regex("""(?m)^\s*100\s*(?:g|ml)\s*(?:$|\||/|per\b|\d+\s*(?:g|ml)\b)""").containsMatchIn(lower)
        val isUsServingOnly = !hasPer100 && servingGrams in MIN_SERVING_GRAMS..2000.0 && servingGrams != 100.0
        val scaleTo100 = if (isUsServingOnly) (100.0 / servingGrams).safeFinite(1.0) else 1.0

        // Calories: prefer explicit kcal (e.g. "1650kJ / 392kcal", "Energy 392 kcal", "Calories 230", "Calories 0")
        val kcalRaw = extractKcal(lower)
        val proteinRaw = extractMacroGrams(lower, listOf("protein", "proteins", "proteine"))
        val carbsRaw = extractMacroGrams(lower, listOf("total carbohydrate", "total carb", "carbohydrate", "carbohydrates", "carbs"))
        val fatRaw = extractMacroGrams(lower, listOf("total fat", "fat"))
        val satFatRaw = extractMacroGrams(lower, listOf("saturated fat", "of which saturates", "saturates", "saturated"))
        val fiberRaw = extractMacroGrams(lower, listOf("dietary fiber", "dietary fibre", "fibre", "fiber"))
        val sugarRaw = extractMacroGrams(lower, listOf("total sugars", "of which sugars", "sugars", "sugar"))
        val sodiumMgRaw = extractSodiumMg(lower)

        val detectedCount = listOf(kcalRaw, proteinRaw, carbsRaw, fatRaw, fiberRaw, sugarRaw).count { it != null }
        if (detectedCount < 2) return null

        val pro100 = round1((proteinRaw ?: 0.0) * scaleTo100)
        val carb100 = round1((carbsRaw ?: 0.0) * scaleTo100)
        val fat100 = round1((fatRaw ?: 0.0) * scaleTo100)
        val fib100 = round1((fiberRaw ?: 0.0) * scaleTo100)
        val sug100 = round1((sugarRaw ?: 0.0) * scaleTo100)
        val sat100 = round1((satFatRaw ?: 0.0) * scaleTo100)
        val sod100 = round1((sodiumMgRaw ?: 0.0) * scaleTo100)

        // Respect explicitly detected 0 kcal (zero-calorie foods/drinks); estimate only when kcal was not detected.
        val kcal100 = if (kcalRaw != null) {
            round1(kcalRaw * scaleTo100)
        } else {
            round1((pro100 * 4.0) + (carb100 * 4.0) + (fat100 * 9.0))
        }

        return ParsedNutritionLabel(
            caloriesPer100g = kcal100.safeFinite().coerceIn(0.0, 950.0),
            proteinPer100g = pro100.safeFinite().coerceIn(0.0, 100.0),
            carbsPer100g = carb100.safeFinite().coerceIn(0.0, 100.0),
            fatPer100g = fat100.safeFinite().coerceIn(0.0, 100.0),
            fiberPer100g = fib100.safeFinite().coerceIn(0.0, 100.0),
            sugarPer100g = sug100.safeFinite().coerceIn(0.0, 100.0),
            saturatedFatPer100g = sat100.safeFinite().coerceIn(0.0, 100.0),
            sodiumMgPer100g = sod100.safeFinite().coerceIn(0.0, 40000.0),
            servingGrams = servingGrams.safeFinite(100.0).coerceIn(MIN_SERVING_GRAMS, 2000.0),
            detectedBasis = if (isUsServingOnly) "scaled from ${servingGrams.toInt()}g serving" else "per 100g",
            fieldsDetectedCount = detectedCount,
        )
    }

    private fun normalizeOcrText(rawOcrText: String): String {
        var text = rawOcrText.replace("\r\n", "\n").replace("\r", "\n")

        // Clean common OCR letter-for-digit confusions adjacent to digits or units without corrupting English words
        repeat(3) {
            text = digitThenOcrZeroRegex.replace(text) { "${it.groupValues[1]}0" }
        }
        text = leadingOcrZeroRegex.replace(text) { "${it.groupValues[1]}0" }
        text = leadingOcrOneRegex.replace(text) { "${it.groupValues[1]}1" }
        text = midOcrOneRegex.replace(text) { "${it.groupValues[1]}1" }
        text = caloriesOcrZeroRegex.replace(text) { "${it.groupValues[1]}0" }

        // Strip thousands separators first (e.g. "1,650 kJ", "1,234,567"), then convert European decimal commas ("15,2g" -> "15.2g")
        while (thousandsCommaRegex.containsMatchIn(text)) {
            text = thousandsCommaRegex.replace(text, "$1$2")
        }
        text = decimalCommaRegex.replace(text, "$1.$2")
        return text
    }

    private fun extractServingGrams(lower: String): Double? {
        val patterns = listOf(
            Regex("""serving\s*size\s*[:\-]?[^(\n]{0,30}\([^)\n]{0,24}?(\d+(?:\.\d+)?)\s*(?:g|ml)\b"""),
            Regex("""serving\s*size\s*[:\-]?\s*(\d+(?:\.\d+)?)\s*(?:g|ml)\b"""),
            Regex("""per\s*(\d+(?:\.\d+)?)\s*(?:g|ml)\s*(?:serving|pack|portion|bar|scoop|bottle|can)"""),
            Regex("""\b(\d+(?:\.\d+)?)\s*(?:g|ml)\s*serving\b"""),
        )
        for (p in patterns) {
            val v = p.find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            if (v != null && v.isFinite() && v in MIN_SERVING_GRAMS..2000.0 && v != 100.0) return v
        }
        return null
    }

    private fun extractKcal(lower: String): Double? {
        // 1. Explicit "392 kcal", "0 kcal", or "1650kJ / 392kcal"
        Regex("""(\d+(?:\.\d+)?)\s*kcal\b""").find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it in 0.0..1200.0 }?.let { return it }

        // 2. US style: "Calories 230", "Calories: 230", "Calories 0", or multi-line "Calories\n230"
        Regex("""\bcalories\s*[:\-]?\s*(\d+(?:\.\d+)?)(?!\d|\s*%)""").find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it in 0.0..1500.0 }?.let { return it }

        // 3. Fallback: Energy in kJ only -> divide by 4.184
        Regex("""(\d+(?:\.\d+)?)\s*kj\b""").find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it in 0.0..5000.0 }?.let { return round1(it / 4.184) }

        return null
    }

    private fun extractMacroGrams(lower: String, labels: List<String>): Double? {
        // Pass 1: Same-line match with explicit 'g' unit
        for (label in labels) {
            val labelPattern = label.split(" ").joinToString("""\s+""") { Regex.escape(it) }
            val regex = Regex("""\b$labelPattern\b[^\d\n<]{0,20}<?\s*(\d+(?:\.\d+)?)\s*g\b""")
            findValidMacroMatch(lower, label, regex, 105.0)?.let { return it }
        }
        // Pass 2: Multi-line ML Kit or tabular output ("Protein\n20g", "Total Fat\n6g", "Protein   24.5")
        for (label in labels) {
            val labelPattern = label.split(" ").joinToString("""\s+""") { Regex.escape(it) }
            val regex = Regex("""\b$labelPattern\b\s*[:\-]?\s*<?\s*(\d+(?:\.\d+)?)(?!\d|\s*(?:%|mg\b|kcal\b|kj\b))""")
            findValidMacroMatch(lower, label, regex, 100.0)?.let { return it }
        }
        return null
    }

    private fun findValidMacroMatch(
        lower: String,
        label: String,
        regex: Regex,
        maxValue: Double,
    ): Double? {
        for (m in regex.findAll(lower)) {
            if (label == "fat") {
                val start = (m.range.first - 28).coerceAtLeast(0)
                val prefix = lower.substring(start, m.range.first)
                if (excludedFatPrefixRegex.containsMatchIn(prefix)) continue
            }
            val value = m.groupValues.getOrNull(1)?.toDoubleOrNull()
            if (value != null && value.isFinite() && value in 0.0..maxValue) {
                return value
            }
        }
        return null
    }

    private fun extractSodiumMg(lower: String): Double? {
        // US style: "Sodium 160mg" or multi-line "Sodium\n160mg"
        val sodiumPatterns = listOf(
            Regex("""\bsodium\b[^\d\n<]{0,16}<?\s*(\d+(?:\.\d+)?)\s*mg\b"""),
            Regex("""\bsodium\b\s*[:\-]?\s*<?\s*(\d+(?:\.\d+)?)\s*mg\b"""),
        )
        for (p in sodiumPatterns) {
            val mg = p.find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            if (mg != null && mg.isFinite() && mg in 0.0..40000.0) return round1(mg)
        }
        // UK/EU style: "Salt 0.45g" or multi-line "Salt\n0.45g" -> mg sodium = salt_g * 393.4
        val saltPatterns = listOf(
            Regex("""\bsalt\b[^\d\n<]{0,16}<?\s*(\d+(?:\.\d+)?)\s*g\b"""),
            Regex("""\bsalt\b\s*[:\-]?\s*<?\s*(\d+(?:\.\d+)?)\s*g\b"""),
        )
        for (p in saltPatterns) {
            val saltG = p.find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            if (saltG != null && saltG.isFinite() && saltG in 0.0..100.0) {
                return round1((saltG * 393.4).coerceIn(0.0, 40000.0))
            }
        }
        return null
    }

    private fun Double.safeFinite(default: Double = 0.0): Double = if (isFinite()) this else default

    private fun round1(v: Double): Double {
        if (!v.isFinite()) return 0.0
        return round(v * 10.0) / 10.0
    }
}
