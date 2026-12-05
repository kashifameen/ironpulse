package com.ironpulse.app.data

import android.content.Context
import com.ironpulse.shared.Exercise
import kotlinx.serialization.json.Json

class ExerciseRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private var bundledExercises: List<Exercise>? = null

    fun loadBundled(): List<Exercise> {
        bundledExercises?.let { return it }
        val raw = context.assets.open("exercises.json").bufferedReader().use { it.readText() }
        val parsed = json.decodeFromString<List<Exercise>>(raw).sortedBy { it.name }
        bundledExercises = parsed
        return parsed
    }

    fun search(
        allExercises: List<Exercise>,
        query: String = "",
        muscle: String? = null,
        equipment: String? = null,
        category: String? = null,
        onlyFavorites: Boolean = false,
        favoriteIds: Set<String> = emptySet(),
    ): List<Exercise> {
        val q = query.trim().lowercase()
        val m = muscle?.lowercase()
        val eq = equipment?.lowercase()
        val cat = category?.lowercase()

        return allExercises.filter { ex ->
            val exEq = ex.equipment
            (!onlyFavorites || ex.id in favoriteIds) &&
                (q.isEmpty() || ex.name.lowercase().contains(q) ||
                    ex.primaryMuscles.any { it.lowercase().contains(q) } ||
                    (exEq != null && exEq.lowercase().contains(q))) &&
                (m == null || ex.primaryMuscles.any { it.equals(m, ignoreCase = true) } ||
                    ex.secondaryMuscles.any { it.equals(m, ignoreCase = true) }) &&
                (eq == null || (exEq != null && exEq.equals(eq, ignoreCase = true))) &&
                (cat == null || ex.category.equals(cat, ignoreCase = true))
        }
    }

    /** Smart alternatives sharing the same primary muscle group for instant mid-workout swapping. */
    fun alternativesFor(exercise: Exercise?, allExercises: List<Exercise>, limit: Int = 25): List<Exercise> {
        if (exercise == null) return allExercises.take(limit)
        val primaries = exercise.primaryMuscles.map { it.lowercase() }.toSet()
        return allExercises
            .filter { it.id != exercise.id && it.primaryMuscles.any { m -> m.lowercase() in primaries } }
            .sortedWith(
                compareBy<Exercise>(
                    { if (it.mechanic == exercise.mechanic) 0 else 1 },
                    { if (it.equipment != exercise.equipment) 0 else 1 }, // offer different equipment first if machine is busy
                    { it.name },
                )
            )
            .take(limit)
    }

    fun allMuscleGroups(all: List<Exercise>): List<String> =
        all.flatMap { it.primaryMuscles }.distinct().sorted()

    fun allEquipment(all: List<Exercise>): List<String> =
        all.mapNotNull { it.equipment }.distinct().sorted()

    fun allCategories(all: List<Exercise>): List<String> =
        all.map { it.category }.distinct().sorted()
}
