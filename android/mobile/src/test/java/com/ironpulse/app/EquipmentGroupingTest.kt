package com.ironpulse.app

import com.ironpulse.app.data.EquipmentFilter
import com.ironpulse.app.data.EquipmentGroup
import com.ironpulse.app.data.EquipmentGrouping
import com.ironpulse.shared.Exercise
import org.junit.Assert.assertEquals
import org.junit.Test

class EquipmentGroupingTest {

    private val sample = listOf(
        Exercise(id = "1", name = "Barbell Bench Press", equipment = "barbell", primaryMuscles = listOf("chest")),
        Exercise(id = "2", name = "EZ-Bar Curl", equipment = "e-z curl bar", primaryMuscles = listOf("biceps")),
        Exercise(id = "3", name = "Dumbbell Flyes", equipment = "dumbbell", primaryMuscles = listOf("chest")),
        Exercise(id = "4", name = "Kettlebell Swing", equipment = "kettlebells", primaryMuscles = listOf("hamstrings")),
        Exercise(id = "5", name = "Chest Press Machine", equipment = "machine", primaryMuscles = listOf("chest")),
        Exercise(id = "6", name = "Cable Crossover", equipment = "cable", primaryMuscles = listOf("chest")),
        Exercise(id = "7", name = "Pushups", equipment = "body only", primaryMuscles = listOf("chest")),
        Exercise(id = "8", name = "Air Squats", equipment = null, primaryMuscles = listOf("quadriceps")),
        Exercise(id = "9", name = "Band Pull Apart", equipment = "bands", primaryMuscles = listOf("shoulders")),
    )

    @Test
    fun `maps all equipment strings to expected categories`() {
        assertEquals(EquipmentGroup.BARBELL, EquipmentGrouping.groupOf("barbell"))
        assertEquals(EquipmentGroup.BARBELL, EquipmentGrouping.groupOf("e-z curl bar"))
        assertEquals(EquipmentGroup.DUMBBELL, EquipmentGrouping.groupOf("dumbbell"))
        assertEquals(EquipmentGroup.KETTLEBELLS, EquipmentGrouping.groupOf("kettlebells"))
        assertEquals(EquipmentGroup.MACHINES, EquipmentGrouping.groupOf("machine"))
        assertEquals(EquipmentGroup.CABLES, EquipmentGrouping.groupOf("cable"))
        assertEquals(EquipmentGroup.BODYWEIGHT, EquipmentGrouping.groupOf("body only"))
        assertEquals(EquipmentGroup.BODYWEIGHT, EquipmentGrouping.groupOf(null))
        assertEquals(EquipmentGroup.BANDS_OTHER, EquipmentGrouping.groupOf("bands"))
        assertEquals(EquipmentGroup.BANDS_OTHER, EquipmentGrouping.groupOf("medicine ball"))
    }

    @Test
    fun `free weights filter includes barbell ez-bar dumbbell and kettlebells`() {
        val freeWeights = EquipmentGrouping.filter(sample, EquipmentFilter.FREE_WEIGHTS)
        assertEquals(listOf("1", "2", "3", "4"), freeWeights.map { it.id })
    }

    @Test
    fun `machines and cables filters isolate exact equipment`() {
        assertEquals(listOf("5"), EquipmentGrouping.filter(sample, EquipmentFilter.MACHINES).map { it.id })
        assertEquals(listOf("6"), EquipmentGrouping.filter(sample, EquipmentFilter.CABLES).map { it.id })
        assertEquals(listOf("7", "8"), EquipmentGrouping.filter(sample, EquipmentFilter.BODYWEIGHT).map { it.id })
    }

    @Test
    fun `grouped returns ordered non-empty sections and accurate counts`() {
        val sections = EquipmentGrouping.grouped(sample)
        assertEquals(
            listOf(
                EquipmentGroup.DUMBBELL,
                EquipmentGroup.BARBELL,
                EquipmentGroup.KETTLEBELLS,
                EquipmentGroup.MACHINES,
                EquipmentGroup.CABLES,
                EquipmentGroup.BODYWEIGHT,
                EquipmentGroup.BANDS_OTHER,
            ),
            sections.map { it.first },
        )
        val counts = EquipmentGrouping.countsByFilter(sample)
        assertEquals(9, counts[EquipmentFilter.ALL])
        assertEquals(4, counts[EquipmentFilter.FREE_WEIGHTS])
        assertEquals(1, counts[EquipmentFilter.DUMBBELL])
        assertEquals(2, counts[EquipmentFilter.BARBELL])
        assertEquals(1, counts[EquipmentFilter.MACHINES])
        assertEquals(1, counts[EquipmentFilter.CABLES])
        assertEquals(2, counts[EquipmentFilter.BODYWEIGHT])
    }
}
