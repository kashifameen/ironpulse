package com.ironpulse.app.data

import com.ironpulse.shared.Exercise
import com.ironpulse.shared.RoutineExercise
import com.ironpulse.shared.WorkoutPlan
import com.ironpulse.shared.WorkoutRoutine
import java.util.UUID

object PlanGenerator {

    private data class GoalPreset(
        val compoundSets: Int,
        val compoundReps: String,
        val compoundRest: Int,
        val isoSets: Int,
        val isoReps: String,
        val isoRest: Int,
    )

    private val goalPresets = mapOf(
        "muscle_building" to GoalPreset(4, "8-10", 120, 3, "10-15", 75),
        "strength" to GoalPreset(5, "3-5", 180, 3, "6-10", 120),
        "fat_loss" to GoalPreset(3, "12-15", 60, 3, "15-20", 45),
        "athletic" to GoalPreset(4, "6-8", 120, 3, "10-12", 75),
    )

    private val equipmentSets = mapOf(
        "full_gym" to setOf(
            "barbell", "dumbbell", "cable", "machine", "body only",
            "e-z curl bar", "kettlebells", "bands", "other"
        ),
        "dumbbells_only" to setOf("dumbbell", "body only"),
        "bodyweight" to setOf("body only"),
    )

    fun generate(
        allExercises: List<Exercise>,
        goal: String,
        splitType: String,
        trainingDays: List<String>,
        equipmentProfile: String,
        experienceLevel: String = "intermediate",
    ): WorkoutPlan {
        val preset = goalPresets[goal] ?: goalPresets.getValue("muscle_building")
        val allowedEq = equipmentSets[equipmentProfile] ?: equipmentSets.getValue("full_gym")
        val strengthExercises = allExercises.filter { ex ->
            val eq = ex.equipment
            ex.category.equals("strength", ignoreCase = true) &&
                (eq == null || eq.lowercase() in allowedEq)
        }.ifEmpty { allExercises }

        val days = trainingDays.ifEmpty { listOf("MON", "TUE", "WED", "THU", "FRI") }
            .take(6)
        val effectiveSplit = if (splitType == "auto") {
            when {
                days.size <= 3 -> "full_body"
                days.size == 4 -> "upper_lower"
                days.size == 5 -> "bro_split"
                else -> "ppl"
            }
        } else splitType

        val templates = templatesFor(effectiveSplit, days.size)
        val usedWeek = mutableSetOf<String>()
        val routines = mutableListOf<WorkoutRoutine>()

        templates.forEachIndexed { idx, (dayName, muscles) ->
            val selected = mutableListOf<RoutineExercise>()
            val usedDay = mutableSetOf<String>()
            val targetCount = if (muscles.size >= 3) 6 else 5
            var pass = 0
            while (selected.size < targetCount && pass < 4) {
                var added = false
                muscles.forEachIndexed { mIdx, muscle ->
                    if (selected.size >= targetCount) return@forEachIndexed
                    val candidates = strengthExercises.filter { ex ->
                        ex.primaryMuscles.any { it.equals(muscle, ignoreCase = true) } &&
                            ex.id !in usedDay
                    }.sortedWith(
                        compareBy<Exercise>(
                            { if (it.id !in usedWeek) 0 else 1 },
                            { if (pass == 0 && it.mechanic == "compound") 0 else 1 },
                            { if (it.level == experienceLevel) 0 else 1 },
                            { it.name },
                        )
                    )
                    val quota = if (pass == 0 && mIdx == 0 && muscles.size <= 2) 2 else 1
                    candidates.take(quota).forEach { ex ->
                        if (selected.size >= targetCount) return@forEach
                        val compound = ex.mechanic == "compound"
                        selected.add(
                            RoutineExercise(
                                exerciseId = ex.id,
                                exerciseName = ex.name,
                                targetSets = if (compound) preset.compoundSets else preset.isoSets,
                                targetReps = if (compound) preset.compoundReps else preset.isoReps,
                                restSeconds = if (compound) preset.compoundRest else preset.isoRest,
                                notes = "Controlled tempo (${muscle.replaceFirstChar { it.uppercase() }})",
                            )
                        )
                        usedDay.add(ex.id)
                        usedWeek.add(ex.id)
                        added = true
                    }
                }
                if (!added) break
                pass++
            }

            routines.add(
                WorkoutRoutine(
                    id = UUID.randomUUID().toString(),
                    name = dayName,
                    dayOfWeek = days.getOrElse(idx) { "MON" },
                    targetMuscles = muscles,
                    exercises = selected,
                )
            )
        }

        val prettySplit = effectiveSplit.replace("_", " ")
            .split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
        val prettyGoal = goal.replace("_", " ")
            .split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }

        return WorkoutPlan(
            id = UUID.randomUUID().toString(),
            name = "$prettySplit • $prettyGoal",
            goal = goal,
            splitType = effectiveSplit,
            daysPerWeek = routines.size,
            trainingDays = days,
            routines = routines,
        )
    }

    private fun templatesFor(splitType: String, days: Int): List<Pair<String, List<String>>> {
        return when (splitType) {
            "bro_split" -> if (days == 4) {
                listOf(
                    "Chest & Triceps" to listOf("chest", "triceps"),
                    "Back & Biceps" to listOf("lats", "middle back", "biceps"),
                    "Legs & Calves" to listOf("quadriceps", "hamstrings", "glutes", "calves"),
                    "Shoulders & Abs" to listOf("shoulders", "traps", "abdominals"),
                )
            } else {
                listOf(
                    "Chest Day" to listOf("chest", "triceps"),
                    "Back Day" to listOf("lats", "middle back", "lower back"),
                    "Legs Day" to listOf("quadriceps", "hamstrings", "glutes", "calves"),
                    "Shoulders & Abs" to listOf("shoulders", "traps", "abdominals"),
                    "Arms Day" to listOf("biceps", "triceps", "forearms"),
                    "Weak Points & Core" to listOf("chest", "lats", "abdominals"),
                ).take(days)
            }

            "ppl" -> listOf(
                "Push A (Chest Focus)" to listOf("chest", "shoulders", "triceps"),
                "Pull A (Back Width)" to listOf("lats", "middle back", "biceps"),
                "Legs A (Quad Focus)" to listOf("quadriceps", "hamstrings", "glutes", "calves"),
                "Push B (Shoulder Focus)" to listOf("shoulders", "chest", "triceps"),
                "Pull B (Back Thickness)" to listOf("middle back", "lats", "biceps", "traps"),
                "Legs B (Posterior Chain)" to listOf("hamstrings", "glutes", "quadriceps", "abdominals"),
            ).take(days)

            "upper_lower" -> listOf(
                "Upper Body A" to listOf("chest", "lats", "shoulders", "biceps", "triceps"),
                "Lower Body A" to listOf("quadriceps", "hamstrings", "glutes", "calves", "abdominals"),
                "Upper Body B" to listOf("middle back", "chest", "shoulders", "triceps", "biceps"),
                "Lower Body B" to listOf("hamstrings", "quadriceps", "glutes", "calves", "abdominals"),
                "Upper Hypertrophy" to listOf("chest", "lats", "shoulders", "biceps", "triceps"),
                "Lower & Core" to listOf("quadriceps", "hamstrings", "glutes", "abdominals"),
            ).take(days)

            else -> listOf(
                "Full Body A" to listOf("quadriceps", "chest", "lats", "shoulders", "abdominals"),
                "Full Body B" to listOf("hamstrings", "chest", "middle back", "biceps", "triceps"),
                "Full Body C" to listOf("glutes", "shoulders", "lats", "quadriceps", "calves"),
                "Full Body D" to listOf("chest", "middle back", "hamstrings", "shoulders", "abdominals"),
                "Full Body E" to listOf("quadriceps", "lats", "chest", "biceps", "triceps"),
                "Full Body F" to listOf("glutes", "hamstrings", "shoulders", "middle back", "abdominals"),
            ).take(days)
        }
    }
}
