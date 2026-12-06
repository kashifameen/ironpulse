package com.ironpulse.app

import com.ironpulse.app.data.BarcodeNormalizer
import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.app.data.NutritionLabelOcrParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeEngineTest {

    @Test
    fun gs1CheckDigitAndUpcNormalizationWorkAccurately() {
        // Valid UK/EU EAN-13 (Coca-Cola Zero) and US UPC-A
        assertTrue(BarcodeNormalizer.isValidGtinCheckDigit("5449000131805"))
        assertTrue(BarcodeNormalizer.isValidGtinCheckDigit("049000042566"))
        // Corrupted check digit rejected
        assertFalse(BarcodeNormalizer.isValidGtinCheckDigit("5449000131809"))

        // UPC-A <-> EAN-13 equivalence & GTIN-13 formatting
        val candidates = BarcodeNormalizer.candidateBarcodes("049000042566")
        assertTrue("049000042566" in candidates)
        assertTrue("0049000042566" in candidates)
        assertEquals("0049000042566", BarcodeNormalizer.toGtin13("049000042566"))
        assertTrue(BarcodeNormalizer.matchesSameGtin("049000042566", "0049000042566"))

        // Official GS1 UPC-E -> UPC-A expansions (d6 in 0..2 and d6 in 5..9)
        assertEquals("042100005264", BarcodeNormalizer.expandUpcEtoUpcA("04252614"))
        assertEquals("012345000065", BarcodeNormalizer.expandUpcEtoUpcA("01234565"))
    }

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
    fun ocrParserScalesUsNutritionFactsServingToPer100g() {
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
        // 50g serving scaled x2 -> per 100g
        assertEquals(400.0, parsed.caloriesPer100g, 0.5)
        assertEquals(40.0, parsed.proteinPer100g, 0.1)
        assertEquals(44.0, parsed.carbsPer100g, 0.1)
        assertEquals(12.0, parsed.fatPer100g, 0.1)
        assertEquals(10.0, parsed.fiberPer100g, 0.1)
        assertEquals(360.0, parsed.sodiumMgPer100g, 1.0)
    }

    @Test
    fun ocrParserHandlesEuropeanCommasAndKjConversion() {
        val euLabel = """
            Per 100g
            Energy 1674 kJ
            Fat 10,5g
            Carbohydrate 45,0g
            Protein 24,5g
        """.trimIndent()
        val parsed = NutritionLabelOcrParser.parse(euLabel)
        assertNotNull(parsed)
        assertTrue(parsed!!.caloriesPer100g in 395.0..405.0)
        assertEquals(24.5, parsed.proteinPer100g, 0.1)
        assertEquals(10.5, parsed.fatPer100g, 0.1)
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
