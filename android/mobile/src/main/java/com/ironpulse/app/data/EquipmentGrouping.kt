package com.ironpulse.app.data

import com.ironpulse.shared.Exercise

enum class EquipmentGroup(
    val label: String,
    val emoji: String,
    val isFreeWeight: Boolean,
) {
    DUMBBELL("Dumbbell", "💪", true),
    BARBELL("Barbell & EZ-Bar", "🏋️", true),
    KETTLEBELLS("Kettlebells", "🔔", true),
    MACHINES("Machines", "⚙️", false),
    CABLES("Cables", "🔗", false),
    BODYWEIGHT("Bodyweight", "🤸", false),
    BANDS_OTHER("Bands & Other", "🎗️", false),
}

enum class EquipmentFilter(
    val label: String,
    val emoji: String,
) {
    ALL("All", "✨"),
    FREE_WEIGHTS("Free Weights", "🏋️"),
    DUMBBELL("Dumbbell", "💪"),
    BARBELL("Barbell", "🏋️"),
    MACHINES("Machines", "⚙️"),
    CABLES("Cables", "🔗"),
    KETTLEBELLS("Kettlebells", "🔔"),
    BODYWEIGHT("Bodyweight", "🤸"),
    BANDS_OTHER("Bands & Other", "🎗️");

    fun matches(group: EquipmentGroup): Boolean = when (this) {
        ALL -> true
        FREE_WEIGHTS -> group.isFreeWeight
        DUMBBELL -> group == EquipmentGroup.DUMBBELL
        BARBELL -> group == EquipmentGroup.BARBELL
        MACHINES -> group == EquipmentGroup.MACHINES
        CABLES -> group == EquipmentGroup.CABLES
        KETTLEBELLS -> group == EquipmentGroup.KETTLEBELLS
        BODYWEIGHT -> group == EquipmentGroup.BODYWEIGHT
        BANDS_OTHER -> group == EquipmentGroup.BANDS_OTHER
    }
}

object EquipmentGrouping {

    fun groupOf(equipment: String?): EquipmentGroup {
        val norm = equipment?.trim()?.lowercase().orEmpty()
        return when {
            norm.isEmpty() || norm == "body only" || norm == "bodyweight" -> EquipmentGroup.BODYWEIGHT
            norm.contains("dumbbell") -> EquipmentGroup.DUMBBELL
            norm.contains("barbell") || norm.contains("e-z") || norm.contains("ez") -> EquipmentGroup.BARBELL
            norm.contains("kettlebell") -> EquipmentGroup.KETTLEBELLS
            norm.contains("machine") -> EquipmentGroup.MACHINES
            norm.contains("cable") -> EquipmentGroup.CABLES
            else -> EquipmentGroup.BANDS_OTHER
        }
    }

    fun filter(exercises: List<Exercise>, filter: EquipmentFilter): List<Exercise> {
        if (filter == EquipmentFilter.ALL) return exercises
        return exercises.filter { filter.matches(groupOf(it.equipment)) }
    }

    fun grouped(exercises: List<Exercise>): List<Pair<EquipmentGroup, List<Exercise>>> {
        val byGroup = exercises.groupBy { groupOf(it.equipment) }
        return EquipmentGroup.entries.mapNotNull { group ->
            val items = byGroup[group]
            if (items.isNullOrEmpty()) null else group to items
        }
    }

    fun countsByFilter(exercises: List<Exercise>): Map<EquipmentFilter, Int> {
        val groupCounts = exercises.groupingBy { groupOf(it.equipment) }.eachCount()
        return EquipmentFilter.entries.associateWith { filter ->
            when (filter) {
                EquipmentFilter.ALL -> exercises.size
                else -> groupCounts.entries
                    .filter { (grp, _) -> filter.matches(grp) }
                    .sumOf { it.value }
            }
        }
    }
}
