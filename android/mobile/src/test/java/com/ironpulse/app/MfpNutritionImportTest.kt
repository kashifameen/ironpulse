package com.ironpulse.app

import androidx.health.connect.client.records.MealType
import com.ironpulse.app.data.HealthConnectSyncManager
import com.ironpulse.app.data.HealthConnectSyncManager.HcMeal
import com.ironpulse.app.data.NutritionImportMerger
import com.ironpulse.shared.NutritionLogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MfpNutritionImportTest {

    private val today = LocalDate.of(2026, 12, 16)
    private val window = HealthConnectSyncManager.nutritionWindowDates(today)

    private fun imported(id: String, date: String, kcal: Int = 500) = NutritionLogEntry(
        id = NutritionLogEntry.IMPORTED_ID_PREFIX + id, dateKey = date, name = "MFP $id", calories = kcal,
        source = "myfitnesspal_hc", loggedAtEpochMs = kcal.toLong(),
    )

    private fun local(id: String, date: String) = NutritionLogEntry(id = id, dateKey = date, name = "Local $id", calories = 300)

    @Test
    fun windowCoversSevenDaysEndingToday() {
        assertEquals(7, window.size)
        assertTrue("2026-12-16" in window)
        assertTrue("2026-12-10" in window)
        assertFalse("2026-12-09" in window)
    }

    @Test
    fun deleteInMfpIsMirrored() {
        val existing = listOf(imported("a", "2026-12-16"), imported("b", "2026-12-16"))
        val r = NutritionImportMerger.merge(existing, fresh = listOf(imported("a", "2026-12-16")), windowDates = window)
        assertEquals(listOf("hc_nut_a"), r.entries.map { it.id })
        assertEquals(1, r.removed)
    }

    @Test
    fun editInMfpReplacesEntryWithoutDuplicating() {
        val existing = listOf(imported("a", "2026-12-15", kcal = 400))
        val r = NutritionImportMerger.merge(existing, listOf(imported("a", "2026-12-15", kcal = 650)), window)
        assertEquals(1, r.entries.size)
        assertEquals(650, r.entries.single().calories)
        assertEquals(1, r.updated)
        assertEquals(0, r.added)
    }

    @Test
    fun mfpDeleteAndReinsertWithNewIdIsNotDoubleCounted() {
        val existing = listOf(imported("old", "2026-12-16", kcal = 400))
        val r = NutritionImportMerger.merge(existing, listOf(imported("new", "2026-12-16", kcal = 450)), window)
        assertEquals(listOf(450), r.entries.map { it.calories })
    }

    @Test
    fun localEntriesAndHistoryOutsideWindowAreUntouched() {
        val existing = listOf(
            local("mine", "2026-12-16"),
            imported("ancient", "2026-11-01"),
            imported("gone", "2026-12-14"),
        )
        val r = NutritionImportMerger.merge(existing, fresh = emptyList(), windowDates = window)
        assertEquals(setOf("mine", "hc_nut_ancient"), r.entries.map { it.id }.toSet())
    }

    @Test
    fun freshRecordsOutsideWindowAreIgnored() {
        val r = NutritionImportMerger.merge(emptyList(), listOf(imported("x", "2026-12-01")), window)
        assertTrue(r.entries.isEmpty())
        assertFalse(r.changed)
    }

    @Test
    fun unchangedResyncReportsNoChanges() {
        val existing = listOf(imported("a", "2026-12-16"), local("l", "2026-12-16"))
        val r = NutritionImportMerger.merge(existing, listOf(imported("a", "2026-12-16")), window)
        assertFalse(r.changed)
        assertEquals(2, r.entries.size)
    }

    @Test
    fun mapsMfpRecordIncludingSodiumAndSatFat() {
        val entry = HealthConnectSyncManager.toLogEntry(
            HcMeal(
                recordId = "r1", originPackage = "com.myfitnesspal.android", dateKey = "2026-12-16",
                startEpochMs = 10L, mealType = MealType.MEAL_TYPE_DINNER, name = "Chicken & rice",
                kcal = 612.4, proteinG = 45.26, carbsG = 70.0, fatG = 12.0,
                saturatedFatG = 3.44, sodiumMg = 812.6,
            ),
        )!!
        assertEquals("hc_nut_r1", entry.id)
        assertTrue(entry.isImported)
        assertEquals("dinner", entry.mealSlot)
        assertEquals(612, entry.calories)
        assertEquals(45.3, entry.proteinGrams, 0.001)
        assertEquals(3.4, entry.saturatedFatGrams, 0.001)
        assertEquals(813.0, entry.sodiumMg, 0.001)
        assertEquals("MyFitnessPal", entry.brand)
        assertEquals("myfitnesspal_hc", entry.source)
    }

    @Test
    fun emptyOrInvalidRecordsAreDropped() {
        assertNull(
            HealthConnectSyncManager.toLogEntry(
                HcMeal("r", "x", "2026-12-16", 0L, MealType.MEAL_TYPE_UNKNOWN, null, kcal = Double.NaN, proteinG = -1.0, carbsG = null, fatG = 0.0),
            ),
        )
    }

    @Test
    fun strengthCaloriesEstimateIsSane() {
        assertEquals(400, HealthConnectSyncManager.estimateStrengthKcal(durationSeconds = 3600, bodyWeightKg = 80.0))
        assertEquals(0, HealthConnectSyncManager.estimateStrengthKcal(0, 80.0))
        // Garbage bodyweight falls back to 80 kg
        assertEquals(400, HealthConnectSyncManager.estimateStrengthKcal(3600, Double.NaN))
    }
}
