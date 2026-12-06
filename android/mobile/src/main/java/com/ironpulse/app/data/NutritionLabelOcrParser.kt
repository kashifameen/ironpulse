package com.ironpulse.app.data

import kotlin.math.roundToInt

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

    fun parse(rawOcrText: String): ParsedNutritionLabel? {
        if (rawOcrText.isBlank()) return null

        // Normalize common OCR artifacts: European decimals "15,2g" -> "15.2g", stray O/l near digits
        val normalized = rawOcrText
            .replace("\r\n", "\n")
            .replace(Regex("""(\d),(\d)"""), "$1.$2")
            .replace("kcal", "kcal", ignoreCase = true)

        val lower = normalized.lowercase()

        // Detect serving size in grams/ml (e.g. "Serving size: 2/3 cup (55g)" or "Per 30g serving")
        val servingGrams = extractServingGrams(lower) ?: 100.0

        // Detect whether the label's primary column is per 100g/100ml (UK/EU standard) vs per serving (US)
        val hasPer100 = Regex("""per\s*100\s*(?:g|ml)""").containsMatchIn(lower) ||
            Regex("""100\s*(?:g|ml)\b""").containsMatchIn(lower)
        val isUsServingOnly = !hasPer100 && servingGrams in 5.0..1000.0 && servingGrams != 100.0
        val scaleTo100 = if (isUsServingOnly) 100.0 / servingGrams else 1.0

        // Calories: prefer explicit kcal (e.g. "1650kJ / 392kcal", "Energy 392 kcal", "Calories 230")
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

        // If kcal wasn't detected cleanly, estimate from 4P + 4C + 9F
        val kcal100 = if (kcalRaw != null && kcalRaw > 0.0) {
            round1(kcalRaw * scaleTo100)
        } else {
            round1((pro100 * 4.0) + (carb100 * 4.0) + (fat100 * 9.0))
        }

        return ParsedNutritionLabel(
            caloriesPer100g = kcal100.coerceIn(0.0, 950.0),
            proteinPer100g = pro100.coerceIn(0.0, 100.0),
            carbsPer100g = carb100.coerceIn(0.0, 100.0),
            fatPer100g = fat100.coerceIn(0.0, 100.0),
            fiberPer100g = fib100.coerceIn(0.0, 100.0),
            sugarPer100g = sug100.coerceIn(0.0, 100.0),
            saturatedFatPer100g = sat100.coerceIn(0.0, 100.0),
            sodiumMgPer100g = sod100.coerceIn(0.0, 10000.0),
            servingGrams = servingGrams.coerceIn(5.0, 2000.0),
            detectedBasis = if (isUsServingOnly) "scaled from ${servingGrams.toInt()}g serving" else "per 100g",
            fieldsDetectedCount = detectedCount,
        )
    }

    private fun extractServingGrams(lower: String): Double? {
        val patterns = listOf(
            Regex("""serving\s*size[^(\n]{0,30}\((\d+(?:\.\d+)?)\s*(?:g|ml)\)"""),
            Regex("""serving\s*size\s*[:\-]?\s*(\d+(?:\.\d+)?)\s*(?:g|ml)\b"""),
            Regex("""per\s*(\d+(?:\.\d+)?)\s*(?:g|ml)\s*(?:serving|pack|portion|bar|scoop|bottle|can)"""),
            Regex("""\b(\d+(?:\.\d+)?)\s*(?:g|ml)\s*serving\b"""),
        )
        for (p in patterns) {
            val v = p.find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            if (v != null && v in 5.0..2000.0 && v != 100.0) return v
        }
        return null
    }

    private fun extractKcal(lower: String): Double? {
        // 1. Explicit "392 kcal" or "1650kJ / 392kcal"
        Regex("""(\d+(?:\.\d+)?)\s*kcal\b""").find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            ?.takeIf { it in 1.0..1200.0 }?.let { return it }

        // 2. US style: "Calories 230" or "Calories: 230"
        Regex("""calories\s*[:\-]?\s*(\d+(?:\.\d+)?)""").find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            ?.takeIf { it in 1.0..1500.0 }?.let { return it }

        // 3. Fallback: Energy in kJ only -> divide by 4.184
        Regex("""(\d+(?:\.\d+)?)\s*kj\b""").find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            ?.takeIf { it in 10.0..4500.0 }?.let { return round1(it / 4.184) }

        return null
    }

    private fun extractMacroGrams(lower: String, labels: List<String>): Double? {
        for (label in labels) {
            val escaped = Regex.escape(label)
            // Avoid matching "saturated fat" when looking for plain "fat"
            val prefixGuard = if (label == "fat") """(?<!saturated\s)(?<!trans\s)(?<!total\s)\b""" else """\b"""
            val regex = Regex("""$prefixGuard$escaped\b[^\d\n<]{0,20}<?\s*(\d+(?:\.\d+)?)\s*g\b""")
            val match = regex.find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            if (match != null && match in 0.0..105.0) return match
        }
        // Secondary pass without requiring trailing 'g' (e.g. tabular column "Protein   24.5")
        for (label in labels) {
            val escaped = Regex.escape(label)
            val prefixGuard = if (label == "fat") """(?<!saturated\s)(?<!trans\s)(?<!total\s)\b""" else """\b"""
            val regex = Regex("""$prefixGuard$escaped\b\s*[:\-]?\s*(\d+(?:\.\d+)?)\b""")
            val match = regex.find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            if (match != null && match in 0.0..100.0) return match
        }
        return null
    }

    private fun extractSodiumMg(lower: String): Double? {
        // US style: "Sodium 160mg"
        Regex("""\bsodium\b[^\d\n]{0,16}(\d+(?:\.\d+)?)\s*mg\b""").find(lower)
            ?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { return it }
        // UK/EU style: "Salt 0.45g" -> mg sodium = salt_g * 393.4
        Regex("""\bsalt\b[^\d\n<]{0,16}<?\s*(\d+(?:\.\d+)?)\s*g\b""").find(lower)
            ?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { return round1(it * 393.4) }
        return null
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
}
