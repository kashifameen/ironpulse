package com.ironpulse.app

import com.ironpulse.app.data.BarcodeNormalizer
import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.app.data.NutritionLabelOcrParser
import com.ironpulse.app.data.RedditAllStarAnalytics
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.ScannedFoodProduct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeEngineTest {

    // ==================== BARCODE NORMALIZER ====================

    @Test
    fun cleanDigitsStripsFormattingLettersAndNonAsciiDigits() {
        assertEquals("5000112637922", BarcodeNormalizer.cleanDigits(" 5000-1126 37922 "))
        assertEquals("049000042566", BarcodeNormalizer.cleanDigits("UPC: 049000-042566 (US)"))
        // Arabic-Indic and full-width Unicode digits must NOT leak into ASCII GTINs
        assertEquals("", BarcodeNormalizer.cleanDigits("٥٠١٢٣٤٥٦"))
        assertEquals("", BarcodeNormalizer.cleanDigits("５０１２"))
        assertEquals("5012", BarcodeNormalizer.cleanDigits("٥50١12"))
        assertEquals("", BarcodeNormalizer.cleanDigits("   "))
    }

    @Test
    fun isValidGtinCheckDigitValidatesAllFourFormatsAndRejectsInvalidInputs() {
        // Valid EAN-13, UPC-A, EAN-8, UPC-E, and GTIN-14
        assertTrue(BarcodeNormalizer.isValidGtinCheckDigit("5000112637922"))
        assertTrue(BarcodeNormalizer.isValidGtinCheckDigit("5449000131805"))
        assertTrue(BarcodeNormalizer.isValidGtinCheckDigit("049000042566"))
        assertTrue(BarcodeNormalizer.isValidGtinCheckDigit("96385074"))
        assertTrue(BarcodeNormalizer.isValidGtinCheckDigit("04252614")) // UPC-E
        assertTrue(BarcodeNormalizer.isValidGtinCheckDigit("01234565")) // UPC-E
        assertTrue(BarcodeNormalizer.isValidGtinCheckDigit("05000112637922")) // GTIN-14
        // Spaces/dashes allowed when digits are valid
        assertTrue(BarcodeNormalizer.isValidGtinCheckDigit("5000-1126 37922"))

        // Invalid check digits for all 4 standard lengths (8, 12, 13, 14) + UPC-E
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("5000112637923")) // bad EAN-13
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("5449000131809")) // bad EAN-13
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("049000042567")) // bad UPC-A
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("96385075")) // bad EAN-8
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("04252615")) // fails both EAN-8 and UPC-E
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("05000112637923")) // bad GTIN-14

        // All-zero barcodes rejected
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("00000000"))
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("000000000000"))
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("0000000000000"))

        // Rejects URLs / QR payloads, letters, non-ASCII digits, and out-of-range lengths
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("https://ex.com/p/123456789"))
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("https://ex.com/p/5000112637922"))
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("ABC12345678"))
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("ABC049000042566"))
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("٥٠١٢٣٤٥٦"))
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("1234567")) // < 8
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("123456789")) // 9
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("12345678901")) // 11
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("01050001126379221234")) // 20-digit GS1-128
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit(""))
    }

    @Test
    fun expandUpcEtoUpcACoversAllD6BranchesAndInvalidInputs() {
        // d6 in 0..2
        assertEquals("012000003455", BarcodeNormalizer.expandUpcEtoUpcA("01234505")) // d6 = '0'
        assertEquals("042100005264", BarcodeNormalizer.expandUpcEtoUpcA("04252614")) // d6 = '1'
        assertEquals("042200005263", BarcodeNormalizer.expandUpcEtoUpcA("04252623")) // d6 = '2'
        // d6 == 3
        assertEquals("012300000451", BarcodeNormalizer.expandUpcEtoUpcA("01234531"))
        // d6 == 4
        assertEquals("012340000053", BarcodeNormalizer.expandUpcEtoUpcA("01234543"))
        // d6 in 5..9 (number system 0 and 1)
        assertEquals("012345000065", BarcodeNormalizer.expandUpcEtoUpcA("01234565"))
        assertEquals("123456000094", BarcodeNormalizer.expandUpcEtoUpcA("12345694"))

        // Invalid cases return null
        assertNull(BarcodeNormalizer.expandUpcEtoUpcA("04252615")) // bad check digit
        assertNull(BarcodeNormalizer.expandUpcEtoUpcA("0425261")) // too short (7)
        assertNull(BarcodeNormalizer.expandUpcEtoUpcA("042526140")) // too long (9)
        assertNull(BarcodeNormalizer.expandUpcEtoUpcA("049000042566")) // 12 digits
        assertNull(BarcodeNormalizer.expandUpcEtoUpcA("24252614")) // number system != 0 or 1
        assertNull(BarcodeNormalizer.expandUpcEtoUpcA("96385074")) // EAN-8 starting with 9
        assertNull(BarcodeNormalizer.expandUpcEtoUpcA("A04252614")) // embedded letter
        assertNull(BarcodeNormalizer.expandUpcEtoUpcA(""))
    }

    @Test
    fun toGtin13HandlesAllStandardAndBoundaryLengthsSafely() {
        assertEquals("0049000042566", BarcodeNormalizer.toGtin13("049000042566")) // 12-digit UPC-A
        assertEquals("5000112637922", BarcodeNormalizer.toGtin13("5000112637922")) // 13-digit EAN-13
        assertEquals("5000112637922", BarcodeNormalizer.toGtin13("05000112637922")) // 14-digit leading-0 GTIN-14
        assertEquals("0042100005264", BarcodeNormalizer.toGtin13("04252614")) // 8-digit UPC-E expanded then padded
        assertEquals("0000096385074", BarcodeNormalizer.toGtin13("96385074")) // 8-digit EAN-8 padded
        assertEquals("", BarcodeNormalizer.toGtin13(""))
        assertEquals("", BarcodeNormalizer.toGtin13("   "))
        // >14 digits must never throw and returns cleaned digits unchanged
        assertEquals("01050001126379221234", BarcodeNormalizer.toGtin13("01050001126379221234"))
    }

    @Test
    fun matchesSameGtinAndCandidatesHandleEquivalenceAndZeroSafety() {
        // UPC-A <-> EAN-13 candidate generation and equivalence
        val candidates = BarcodeNormalizer.candidateBarcodes("049000042566")
        assertTrue("049000042566" in candidates)
        assertTrue("0049000042566" in candidates)
        assertTrue(BarcodeNormalizer.matchesSameGtin("049000042566", "0049000042566"))
        assertTrue(BarcodeNormalizer.matchesSameGtin("0049000042566", "049000042566"))

        // UPC-E matches expanded UPC-A and 13-digit EAN-13
        assertTrue(BarcodeNormalizer.matchesSameGtin("04252614", "042100005264"))
        assertTrue(BarcodeNormalizer.matchesSameGtin("04252614", "0042100005264"))

        // All-zeros and blank/empty must NEVER match
        assertFalse(BarcodeNormalizer.matchesSameGtin("000000", "00000000"))
        assertFalse(BarcodeNormalizer.matchesSameGtin("", ""))
        assertFalse(BarcodeNormalizer.matchesSameGtin("   ", "049000042566"))
        assertFalse(BarcodeNormalizer.matchesSameGtin("5000112637922", "5449000131805"))
    }

    // ==================== NUTRITION LABEL OCR PARSER ====================

    @Test
    fun ocrParserReadsUkTypicalValuesPer100gTable() {
        val ukLabel = """
            NUTRITION INFORMATION
            Typical Values Per 100g
            Energy 1650kJ / 392kcal
            Fat 7.2g
            of which saturates 1.8g
            Carbohydrate 62.5g
            of which sugars 4.5g
            Fibre 8.1g
            Protein 15.2g
            Salt 0.5g
        """.trimIndent()

        val parsed = NutritionLabelOcrParser.parse(ukLabel)
        assertNotNull(parsed)
        assertEquals(392.0, parsed!!.caloriesPer100g, 0.5)
        assertEquals(15.2, parsed.proteinPer100g, 0.1)
        assertEquals(62.5, parsed.carbsPer100g, 0.1)
        assertEquals(7.2, parsed.fatPer100g, 0.1)
        assertEquals(1.8, parsed.saturatedFatPer100g, 0.1)
        assertEquals(8.1, parsed.fiberPer100g, 0.1)
        assertEquals(4.5, parsed.sugarPer100g, 0.1)
        // 0.5g salt -> ~196.7mg sodium
        assertTrue(parsed.sodiumMgPer100g in 190.0..205.0)
        assertEquals("per 100g", parsed.detectedBasis)
    }

    @Test
    fun ocrParserScalesUsNutritionFactsServingsIncludingDualUnitsLargeServingsAndProse100g() {
        // Standard US serving
        val usLabel = """
            Nutrition Facts
            Serving size 1 bar (50g)
            Calories 200
            Total Fat 6g
            Saturated Fat 2g
            Sodium 180mg
            Total Carbohydrate 22g
            Dietary Fiber 5g
            Total Sugars 3g
            Protein 20g
        """.trimIndent()

        val parsed = NutritionLabelOcrParser.parse(usLabel)
        assertNotNull(parsed)
        assertEquals(50.0, parsed!!.servingGrams, 0.1)
        assertEquals(400.0, parsed.caloriesPer100g, 0.5)
        assertEquals(40.0, parsed.proteinPer100g, 0.1)
        assertEquals(44.0, parsed.carbsPer100g, 0.1)
        assertEquals(12.0, parsed.fatPer100g, 0.1)
        assertEquals(10.0, parsed.fiberPer100g, 0.1)
        assertEquals(360.0, parsed.sodiumMgPer100g, 1.0)

        // Dual-unit parentheses "(45g / 1.6oz)" AND prose mentioning "made with 100g fruit"
        val dualUnitProseLabel = """
            Made with 100g fruit per batch!
            Nutrition Facts
            Serving size 1 scoop (45g / 1.6oz)
            Calories 180
            Total Fat 4.5g
            Total Carbohydrate 18g
            Protein 18g
        """.trimIndent()

        val parsedDual = NutritionLabelOcrParser.parse(dualUnitProseLabel)
        assertNotNull(parsedDual)
        assertEquals(45.0, parsedDual!!.servingGrams, 0.1)
        assertEquals(400.0, parsedDual.caloriesPer100g, 0.5)
        assertEquals(40.0, parsedDual.proteinPer100g, 0.2)
        assertEquals(40.0, parsedDual.carbsPer100g, 0.2)
        assertEquals(10.0, parsedDual.fatPer100g, 0.2)
        assertTrue(parsedDual.detectedBasis.contains("45g"))

        // Large serving > 1000g up to 2000g (e.g. 1500ml jug)
        val largeServingLabel = """
            Nutrition Facts
            Serving size 1 jug (1500ml)
            Calories 300
            Total Fat 0g
            Total Carbohydrate 75g
            Protein 15g
        """.trimIndent()

        val parsedLarge = NutritionLabelOcrParser.parse(largeServingLabel)
        assertNotNull(parsedLarge)
        assertEquals(1500.0, parsedLarge!!.servingGrams, 0.1)
        assertEquals(20.0, parsedLarge.caloriesPer100g, 0.5)
        assertEquals(5.0, parsedLarge.carbsPer100g, 0.2)
        assertEquals(1.0, parsedLarge.proteinPer100g, 0.2)
        assertEquals("scaled from 1500g serving", parsedLarge.detectedBasis)
    }

    @Test
    fun ocrParserHandlesMultiLineMlKitOutput() {
        val mlKitText = "Typical Values per 100g\nEnergy\n1650 kJ / 390 kcal\nTotal Fat\n6.5g\nCarbohydrate\n45g\nProtein\n22g\nSalt\n0.8g"
        val parsed = NutritionLabelOcrParser.parse(mlKitText)
        assertNotNull(parsed)
        assertEquals(390.0, parsed!!.caloriesPer100g, 0.5)
        assertEquals(6.5, parsed.fatPer100g, 0.1)
        assertEquals(45.0, parsed.carbsPer100g, 0.1)
        assertEquals(22.0, parsed.proteinPer100g, 0.1)
        // 0.8g salt * 393.4 = 314.7mg
        assertEquals(314.7, parsed.sodiumMgPer100g, 1.0)
        assertEquals("per 100g", parsed.detectedBasis)
    }

    @Test
    fun ocrParserHandlesThousandsCommasAlongsideEuropeanDecimalCommas() {
        // Thousands commas ("1,650 kJ", "Sodium 1,250mg") must NOT turn into 1.65 / 1.25
        val mixedCommaLabel = """
            Typical Values per 100g
            Energy 1,650 kJ
            Fat 6,5g
            Carbohydrate 45,2g
            Protein 24,5g
            Sodium 1,250mg
        """.trimIndent()

        val parsed = NutritionLabelOcrParser.parse(mixedCommaLabel)
        assertNotNull(parsed)
        // 1650 kJ / 4.184 = 394.4 kcal
        assertEquals(394.4, parsed!!.caloriesPer100g, 1.0)
        assertEquals(6.5, parsed.fatPer100g, 0.1)
        assertEquals(45.2, parsed.carbsPer100g, 0.1)
        assertEquals(24.5, parsed.proteinPer100g, 0.1)
        assertEquals(1250.0, parsed.sodiumMgPer100g, 1.0)

        // European decimal comma on salt ("0,8g")
        val euSaltLabel = """
            Per 100g
            Energy 1674 kJ
            Fat 10,5g
            Carbohydrate 45,0g
            Protein 24,5g
            Salt 0,8g
        """.trimIndent()
        val parsedEu = NutritionLabelOcrParser.parse(euSaltLabel)
        assertNotNull(parsedEu)
        assertTrue(parsedEu!!.caloriesPer100g in 395.0..405.0)
        assertEquals(10.5, parsedEu.fatPer100g, 0.1)
        assertEquals(24.5, parsedEu.proteinPer100g, 0.1)
        assertEquals(314.7, parsedEu.sodiumMgPer100g, 1.0)
    }

    @Test
    fun ocrParserPreservesZeroCalorieDrinks() {
        val zeroDrink = "Energy 0 kcal\nFat 0g\nCarbohydrate 0g\nProtein 0g\nSalt 0.1g"
        val parsed = NutritionLabelOcrParser.parse(zeroDrink)
        assertNotNull(parsed)
        assertEquals(0.0, parsed!!.caloriesPer100g, 0.01)
        assertEquals(0.0, parsed.fatPer100g, 0.01)
        assertEquals(0.0, parsed.carbsPer100g, 0.01)
        assertEquals(0.0, parsed.proteinPer100g, 0.01)
        assertEquals(39.3, parsed.sodiumMgPer100g, 0.5)
    }

    @Test
    fun ocrParserFatRegexIgnoresSubtypesWithMultipleSpaces() {
        val subtypeOnlyLabel = """
            Typical Values per 100g
            Energy 250 kcal
            Monounsaturated Fat 8g
            Polyunsaturated Fat 4g
            Saturated  Fat 3g
            Trans Fat 0.5g
            Carbohydrate 30g
            Protein 12g
        """.trimIndent()

        val parsed = NutritionLabelOcrParser.parse(subtypeOnlyLabel)
        assertNotNull(parsed)
        assertEquals(0.0, parsed!!.fatPer100g, 0.01)
        assertEquals(3.0, parsed.saturatedFatPer100g, 0.1)
        assertEquals(250.0, parsed.caloriesPer100g, 0.5)
        assertEquals(30.0, parsed.carbsPer100g, 0.1)
        assertEquals(12.0, parsed.proteinPer100g, 0.1)

        // When standalone Fat follows subtypes, it picks the true total fat value
        val subtypesBeforeTotalLabel = """
            Typical Values per 100g
            Energy 300 kcal
            Monounsaturated Fat 8g
            Polyunsaturated Fat 4g
            Saturated  Fat 3g
            Trans Fat 0.5g
            Fat 15.5g
            Protein 12g
        """.trimIndent()
        val parsedWithTotal = NutritionLabelOcrParser.parse(subtypesBeforeTotalLabel)
        assertNotNull(parsedWithTotal)
        assertEquals(15.5, parsedWithTotal!!.fatPer100g, 0.1)
    }

    @Test
    fun ocrParserSafelyRejectsAbsurdBarcodeDigitsGarbageAndExtremeNumbers() {
        // Barcode digits placed right next to Salt must not yield wild sodium values
        val barcodeNextToSalt = """
            Per 100g
            Energy 210 kcal
            Protein 14g
            Carbohydrate 25g
            Fat 6g
            Salt 5000112637922g
            Salt 5000112637922
        """.trimIndent()
        val parsed = NutritionLabelOcrParser.parse(barcodeNextToSalt)
        assertNotNull(parsed)
        assertEquals(0.0, parsed!!.sodiumMgPer100g, 0.01)
        assertTrue(parsed.caloriesPer100g.isFinite())

        // Empty / blank / garbage never throw and return null
        assertNull(NutritionLabelOcrParser.parse(""))
        assertNull(NutritionLabelOcrParser.parse("   \n\t  "))
        assertNull(NutritionLabelOcrParser.parse("%%% random text without numbers @@@"))

        // 310-digit numbers (overflow Double to Infinity) never throw and stay finite or null
        val hugeNum = "9".repeat(310)
        val hugeLabel = """
            Serving size (${hugeNum}g)
            Calories $hugeNum
            Total Fat ${hugeNum}g
            Carbohydrate ${hugeNum}g
            Protein ${hugeNum}g
            Sodium ${hugeNum}mg
        """.trimIndent()
        val parsedHuge = NutritionLabelOcrParser.parse(hugeLabel)
        if (parsedHuge != null) {
            assertTrue(parsedHuge.caloriesPer100g.isFinite())
            assertTrue(parsedHuge.proteinPer100g.isFinite())
            assertTrue(parsedHuge.carbsPer100g.isFinite())
            assertTrue(parsedHuge.fatPer100g.isFinite())
            assertTrue(parsedHuge.sodiumMgPer100g.isFinite())
            assertTrue(parsedHuge.servingGrams.isFinite())
        }
    }

    // ==================== MATH EVALUATOR & NUTRITION ENGINE ====================

    @Test
    fun evaluateMathExpressionRejectsNonFiniteAndComputesArithmeticAccurately() {
        // Non-finite, overflow, and division by zero must ALL return null
        assertNull(RedditAllStarAnalytics.evaluateMathExpression("NaN"))
        assertNull(RedditAllStarAnalytics.evaluateMathExpression("Infinity"))
        assertNull(RedditAllStarAnalytics.evaluateMathExpression("-Infinity"))
        assertNull(RedditAllStarAnalytics.evaluateMathExpression("1e309"))
        assertNull(RedditAllStarAnalytics.evaluateMathExpression("10/0"))
        assertNull(RedditAllStarAnalytics.evaluateMathExpression("1e300*1e300"))
        assertNull(RedditAllStarAnalytics.evaluateMathExpression("10/0+5"))
        assertNull(RedditAllStarAnalytics.evaluateMathExpression(""))
        assertNull(RedditAllStarAnalytics.evaluateMathExpression("   "))

        // Normal arithmetic
        assertEquals(225.0, RedditAllStarAnalytics.evaluateMathExpression("150+75")!!, 0.01)
        assertEquals(170.0, RedditAllStarAnalytics.evaluateMathExpression("2*85")!!, 0.01)
        assertEquals(150.0, RedditAllStarAnalytics.evaluateMathExpression("300/2")!!, 0.01)
        assertEquals(75.0, RedditAllStarAnalytics.evaluateMathExpression("100-25")!!, 0.01)
        assertEquals(170.0, RedditAllStarAnalytics.evaluateMathExpression("2×85")!!, 0.01)
        assertEquals(150.0, RedditAllStarAnalytics.evaluateMathExpression("300÷2")!!, 0.01)
    }

    @Test
    fun nutritionEngineScaleAndSummarizeSanitizeNonFiniteAndNegativeInputs() {
        val corruptedProduct = ScannedFoodProduct(
            barcode = "5000112637922",
            name = "Edge Product",
            servingGrams = 0.0,
            caloriesPer100g = Double.NaN,
            proteinPer100g = Double.POSITIVE_INFINITY,
            carbsPer100g = Double.NEGATIVE_INFINITY,
            fatPer100g = -50.0,
            fiberPer100g = Double.NaN,
            sugarPer100g = Double.POSITIVE_INFINITY,
            saturatedFatPer100g = -12.0,
            sodiumMgPer100g = Double.NaN,
        )

        for (grams in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -50.0, 0.0, 100.0)) {
            val scaled = NutritionEngine.scaleProductByGrams(corruptedProduct, grams)
            assertTrue(scaled.calories >= 0)
            assertTrue(scaled.proteinGrams.isFinite() && scaled.proteinGrams >= 0.0)
            assertTrue(scaled.carbsGrams.isFinite() && scaled.carbsGrams >= 0.0)
            assertTrue(scaled.fatGrams.isFinite() && scaled.fatGrams >= 0.0)
            assertTrue(scaled.fiberGrams.isFinite() && scaled.fiberGrams >= 0.0)
            assertTrue(scaled.sugarGrams.isFinite() && scaled.sugarGrams >= 0.0)
            assertTrue(scaled.saturatedFatGrams.isFinite() && scaled.saturatedFatGrams >= 0.0)
            assertTrue(scaled.sodiumMg >= 0)
        }

        // Valid product with servingGrams = 0.0 falls back to 100g when grams is NaN, and clamps <= 0 to 1g
        val normalProduct = ScannedFoodProduct(
            barcode = "5000112637922",
            name = "Oats",
            servingGrams = 0.0,
            caloriesPer100g = 300.0,
            proteinPer100g = 12.0,
            carbsPer100g = 60.0,
            fatPer100g = 6.0,
        )
        val scaledNaN = NutritionEngine.scaleProductByGrams(normalProduct, Double.NaN)
        assertEquals(300, scaledNaN.calories)
        assertEquals(12.0, scaledNaN.proteinGrams, 0.01)

        val scaledZero = NutritionEngine.scaleProductByGrams(normalProduct, 0.0)
        assertEquals(0, scaledZero.calories) // clamped to 0.1 g -> 0.3 kcal
        val scaledNeg = NutritionEngine.scaleProductByGrams(normalProduct, -50.0)
        assertEquals(0, scaledNeg.calories)
        assertEquals(2, NutritionEngine.scaleProductByGrams(normalProduct, 0.5).calories) // a half-gram pinch: 1.5 kcal

        // summarizeDay with NaN, Infinity, negative macros, and negative calories
        val entries = listOf(
            NutritionLogEntry(
                id = "bad-1",
                dateKey = "2026-12-06",
                name = "Bad Entry",
                calories = -150,
                proteinGrams = Double.NaN,
                carbsGrams = Double.POSITIVE_INFINITY,
                fatGrams = Double.NEGATIVE_INFINITY,
                fiberGrams = -5.0,
                sugarGrams = Double.NaN,
            ),
            NutritionLogEntry(
                id = "good-1",
                dateKey = "2026-12-06",
                name = "Good Entry",
                calories = 420,
                proteinGrams = 35.0,
                carbsGrams = 40.0,
                fatGrams = 10.0,
                fiberGrams = 6.0,
                sugarGrams = 4.0,
            ),
        )
        val summary = NutritionEngine.summarizeDay(entries, "2026-12-06")
        assertEquals(2, summary.entryCount)
        assertEquals(420, summary.calories)
        assertEquals(35.0, summary.proteinGrams, 0.01)
        assertEquals(40.0, summary.carbsGrams, 0.01)
        assertEquals(10.0, summary.fatGrams, 0.01)
        assertEquals(6.0, summary.fiberGrams, 0.01)
        assertEquals(4.0, summary.sugarGrams, 0.01)
    }

    @Test
    fun expandedHalalCheckerFlagsNonHalalAdditivesAndAllowsSafeAlternatives() {
        val (_, warn1) = NutritionEngine.evaluateHalalStatus(
            labelsTags = emptyList(),
            ingredientsText = "Sugar, glucose syrup, colour (carmine, E120), pork gelatin",
        )
        assertNotNull(warn1)
        assertTrue(warn1!!.contains("carmine", ignoreCase = true))
        assertTrue(warn1.contains("e120", ignoreCase = true))

        val (badge2, warn2) = NutritionEngine.evaluateHalalStatus(
            labelsTags = listOf("en:halal"),
            ingredientsText = "Turkey bacon, apple cider vinegar, halal beef gelatin, red wine vinegar, 0% alcohol",
        )
        assertEquals("✓ Halal Certified", badge2)
        assertNull(warn2)
    }
}
