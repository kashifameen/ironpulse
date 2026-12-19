package com.ironpulse.app

import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.app.data.NutritionLabelOcrParser
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.ScannedFoodProduct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** The food bugs found in the phone app review. */
class FoodReviewFixesTest {

    private val apple = NutritionLogEntry(
        id = "a", dateKey = "2026-12-01", name = "Apple", servings = 1.5, servingLabel = "150g",
        calories = 78, proteinGrams = 0.4, carbsGrams = 20.7, fatGrams = 0.3, fiberGrams = 3.6, sugarGrams = 15.6,
    )

    @Test
    fun shrinkingAnEntryAndGrowingItBackGivesTheOriginalNumbers() {
        val tiny = NutritionEngine.rescaleEntry(apple, 1.0 / 150.0)
        assertEquals("1g", tiny.servingLabel)
        val back = NutritionEngine.rescaleEntry(tiny, 150.0)
        assertEquals("150g", back.servingLabel)
        assertEquals(78, back.calories)
        assertEquals(0.4, back.proteinGrams, 0.001)
        assertEquals(0.3, back.fatGrams, 0.001)
        assertEquals(3.6, back.fiberGrams, 0.001)
        assertEquals(1.5, back.servings, 0.001)
    }

    /** What the edit dialog does: the typed amount over the amount shown. */
    private fun setGrams(e: NutritionLogEntry, grams: Double) =
        NutritionEngine.rescaleEntry(e, grams / NutritionEngine.entryGrams(e)!!)

    @Test
    fun manySmallEditsDoNotDrift() {
        var e = apple
        repeat(10) { e = setGrams(setGrams(e, 161.0), 150.0) }
        assertEquals(78, e.calories)
        assertEquals(20.7, e.carbsGrams, 0.001)
        val doubled = setGrams(apple, 300.0)
        assertEquals(156, doubled.calories)
        assertEquals(78, setGrams(doubled, 150.0).calories)
    }

    @Test
    fun aHalfGramSpiceKeepsItsDecimal() {
        val spice = NutritionLogEntry(id = "s", dateKey = "2026-12-01", name = "Cinnamon", servingLabel = "10g", calories = 25)
        val pinch = NutritionEngine.rescaleEntry(spice, 0.05)
        assertEquals("0.5g", pinch.servingLabel)
    }

    @Test
    fun aOneGramServingLabelGivesTheRightPer100Values() {
        val sweetener = """
            Nutrition Facts
            Serving size 1 packet (1g)
            Calories 4
            Total Fat 0g
            Total Carbohydrate 1g
            Protein 0g
        """.trimIndent()
        val parsed = NutritionLabelOcrParser.parse(sweetener)
        assertNotNull(parsed)
        assertEquals(1.0, parsed!!.servingGrams, 0.01)
        assertEquals(400.0, parsed.caloriesPer100g, 1.0)
    }

    @Test
    fun scalingAProductToHalfAGramIsNotRoundedUpToOne() {
        val salt = ScannedFoodProduct(barcode = "1", name = "Salt", servingGrams = 1.0, caloriesPer100g = 0.0, sodiumMgPer100g = 38_000.0)
        assertEquals(190, NutritionEngine.scaleProductByGrams(salt, 0.5).sodiumMg.toInt())
    }
}
