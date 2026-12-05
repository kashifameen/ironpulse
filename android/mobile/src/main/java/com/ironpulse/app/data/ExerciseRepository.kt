package com.ironpulse.app.data

import android.content.Context
import com.ironpulse.shared.Exercise
import kotlinx.serialization.json.Json

class ExerciseRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private var cachedExercises: List<Exercise>? = null

    fun loadAll(): List<Exercise> {
        cachedExercises?.let { return it }
        val raw = context.assets.open("exercises.json").bufferedReader().use { it.readText() }
        val parsed = json.decodeFromString<List<Exercise>>(raw).sortedBy { it.name }
        cachedExercises = parsed
        return parsed
    }

    fun search(
        query: String = "",
        muscle: String? = null,
        equipment: String? = null,
        category: String? = null,
    ): List<Exercise> {
        val all = loadAll()
        val q = query.trim().lowercase()
        val m = muscle?.lowercase()
        val eq = equipment?.lowercase()
        val cat = category?.lowercase()

        return all.filter { ex ->
            (q.isEmpty() || ex.name.lowercase().contains(q) ||
                ex.primaryMuscles.any { it.lowercase().contains(q) } ||
                (ex.equipment?.lowercase()?.contains(q) == true)) &&
                (m == null || ex.primaryMuscles.any { it.equals(m, ignoreCase = true) } ||
                    ex.secondaryMuscles.any { it.equals(m, ignoreCase = true) }) &&
                (eq == null || ex.equipment.equals(eq, ignoreCase = true)) &&
                (cat == null || ex.category.equals(cat, ignoreCase = true))
        }
    }

    fun allMuscleGroups(): List<String> =
        loadAll().flatMap { it.primaryMuscles }.distinct().sorted()

    fun allEquipment(): List<String> =
        loadAll().mapNotNull { it.equipment }.distinct().sorted()

    fun allCategories(): List<String> =
        loadAll().map { it.category }.distinct().sorted()
}
