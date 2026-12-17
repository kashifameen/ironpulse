package com.ironpulse.app.data

import kotlin.math.roundToInt

/** Short coaching texts for notifications and prompts. Pure functions so they're easy to test. */
object CoachMessages {

    /**
     * Evening protein reminder, or null when there's nothing useful to say: no food logged yet
     * (the diary may not have synced) or protein is already within 90% of target.
     */
    fun proteinNudge(proteinEaten: Double, targetProtein: Int, entriesToday: Int): String? {
        if (entriesToday == 0 || targetProtein <= 0) return null
        val left = (targetProtein - proteinEaten).roundToInt()
        if (proteinEaten >= targetProtein * 0.9 || left <= 0) return null
        val idea = when {
            left >= 60 -> "a chicken breast and a shake"
            left >= 35 -> "a protein shake or Greek yoghurt"
            else -> "a glass of milk or a few eggs"
        }
        return "${left}g protein left today. Try $idea."
    }

    /** Protein to aim for in the meal after training: about a quarter of the day, 25-50 g in 5 g steps. */
    fun postWorkoutProteinGrams(targetProtein: Int): Int {
        val quarter = targetProtein / 4.0
        return ((quarter / 5.0).roundToInt() * 5).coerceIn(25, 50)
    }

    fun postWorkoutFuel(targetProtein: Int, proteinEatenToday: Double): String {
        val meal = postWorkoutProteinGrams(targetProtein)
        val left = (targetProtein - proteinEatenToday).roundToInt()
        val dayLine = if (left > 0) " You have ${left}g left for today." else " You've already hit today's protein."
        return "Refuel: aim for about ${meal}g protein in the next 2 hours.$dayLine"
    }

    fun weeklyReviewTitle(review: WeeklyReview): String {
        val workouts = if (review.workoutsPlanned > 0) "${review.workoutsDone}/${review.workoutsPlanned}" else "${review.workoutsDone}"
        return "Your week: $workouts workouts, ${review.prCount} PRs"
    }

    fun weeklyReviewBody(review: WeeklyReview, weightUnit: String): String {
        val parts = mutableListOf<String>()
        if (review.daysFoodLogged > 0) {
            parts += "Avg ${review.avgCalories} kcal, ${review.avgProteinGrams}g protein"
        }
        review.weightChange?.let { d ->
            val sign = if (d > 0) "+" else ""
            parts += "weight trend $sign$d $weightUnit"
        }
        review.topLift?.let { parts += "best gain: ${it.exerciseName}" }
        if (review.cardioMinutes > 0) parts += "${review.cardioMinutes} min cardio"
        val stats = if (parts.isEmpty()) "" else parts.joinToString(" • ") + ". "
        return stats + review.suggestion
    }
}
