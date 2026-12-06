package com.ironpulse.app

import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.ScannedFoodProduct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NutritionEngineTest {

    @Test
    fun `calculates higher calories for muscle building than fat loss`() {
        val base = AppSettings(
            userAge = 28,
            userHeightCm = 178,
            userGender = "male",
            startingBodyWeight = 80.0,
            weightUnit = "kg",
            weeklyWorkoutGoal = 5,
        )
        val bulk = NutritionEngine.calculateTargets(base.copy(fitnessGoal = "muscle_building"))
        val cut = NutritionEngine.calculateTargets(base.copy(fitnessGoal = "fat_loss"))

        assertTrue(bulk.targetCalories > bulk.tdee)
        assertTrue(cut.targetCalories < cut.tdee)
        assertEquals(176, bulk.targetProteinGrams) // 80 * 2.2
        assertEquals(176, cut.targetProteinGrams)
    }

    @Test
    fun `converts pounds to kilograms accurately`() {
        val kgSettings = AppSettings(userAge = 30, userHeightCm = 180, startingBodyWeight = 80.0, weightUnit = "kg", fitnessGoal = "strength")
        val lbSettings = AppSettings(userAge = 30, userHeightCm = 180, startingBodyWeight = 176.37, weightUnit = "lb", fitnessGoal = "strength")

        val kgTargets = NutritionEngine.calculateTargets(kgSettings)
        val lbTargets = NutritionEngine.calculateTargets(lbSettings)

        assertEquals(kgTargets.bmr, lbTargets.bmr)
        assertEquals(kgTargets.targetProteinGrams, lbTargets.targetProteinGrams)
    }

    @Test
    fun `scales scanned product macros by gram amount`() {
        val chicken = ScannedFoodProduct(
            barcode = "12345678",
            name = "Chicken Breast",
            caloriesPer100g = 165.0,
            proteinPer100g = 31.0,
            carbsPer100g = 0.0,
            fatPer100g = 3.6,
        )
        val scaled = NutritionEngine.scaleProductByGrams(chicken, 200.0)
        assertEquals(330, scaled.calories)
        assertEquals(62.0, scaled.proteinGrams, 0.01)
        assertEquals(7.2, scaled.fatGrams, 0.01)
    }

    @Test
    fun `detects halal label and warns on non-halal ingredients without false positives on turkey bacon`() {
        val (badge1, warn1) = NutritionEngine.evaluateHalalStatus(listOf("en:halal"), "chicken, spices, turkey bacon")
        assertNotNull(badge1)
        assertNull(warn1)

        val (badge2, warn2) = NutritionEngine.evaluateHalalStatus(emptyList(), "water, pork, salt, sugar")
        assertNull(badge2)
        assertNotNull(warn2)
        assertTrue(warn2!!.contains("pork"))
    }

    @Test
    fun `converts height accurately between feet-inches and centimetres`() {
        assertEquals(5 to 9, NutritionEngine.cmToFeetInches(175))
        assertEquals(5 to 10, NutritionEngine.cmToFeetInches(178))
        assertEquals(5 to 11, NutritionEngine.cmToFeetInches(180))
        assertEquals(6 to 0, NutritionEngine.cmToFeetInches(183))

        assertEquals(175, NutritionEngine.feetInchesToCm(5, 9))
        assertEquals(178, NutritionEngine.feetInchesToCm(5, 10))
        assertEquals(180, NutritionEngine.feetInchesToCm(5, 11))
        assertEquals(183, NutritionEngine.feetInchesToCm(6, 0))
        // Clamps out-of-range inches cleanly to 11
        assertEquals(180, NutritionEngine.feetInchesToCm(5, 15))
    }
}
