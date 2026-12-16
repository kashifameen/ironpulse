package com.ironpulse.app.data

import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.SetType
import com.ironpulse.shared.WorkoutPlan
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Hard sets one muscle got in the window, judged against a 10-20 sets/week guide. */
data class MuscleVolume(val muscle: String, val sets: Int) {
    val status: String
        get() = when {
            sets < LOW_SETS -> "low"
            sets > HIGH_SETS -> "high"
            else -> "good"
        }

    companion object {
        const val LOW_SETS = 10
        const val HIGH_SETS = 20
    }
}

data class LiftGain(val exerciseName: String, val fromE1Rm: Double, val toE1Rm: Double) {
    val gain: Double get() = toE1Rm - fromE1Rm
}

data class WeeklyReview(
    val weekEnding: String,
    val workoutsDone: Int,
    val workoutsPlanned: Int,
    val totalVolume: Double,
    val prCount: Int,
    val weightChange: Double?, // trend weight change over the week, user's unit
    val avgCalories: Int,
    val avgProteinGrams: Int,
    val daysFoodLogged: Int,
    val targetCalories: Int,
    val targetProteinGrams: Int,
    val topLift: LiftGain?,
    val lowMuscles: List<String>,
    val suggestion: String,
)

object TrainingInsights {

    private fun dayOf(epochMs: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

    private fun inWindow(w: CompletedWorkout, end: LocalDate, days: Int, zone: ZoneId): Boolean {
        val d = dayOf(w.finishedAtEpochMs, zone)
        return !d.isAfter(end) && d.isAfter(end.minusDays(days.toLong()))
    }

    /**
     * Completed working sets (not warm-ups) per primary muscle over the [days] days ending [end].
     * A set counts once for each of the exercise's primary muscles. Sorted lowest first.
     */
    fun setsPerMuscle(
        history: List<CompletedWorkout>,
        end: LocalDate = LocalDate.now(),
        days: Int = 7,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<MuscleVolume> {
        val counts = linkedMapOf<String, Int>()
        for (w in history) {
            if (!inWindow(w, end, days, zone)) continue
            for (ex in w.exercises) {
                val hard = ex.sets.count { it.completed && it.setType != SetType.WARMUP }
                if (hard == 0) continue
                for (m in ex.primaryMuscles.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()) {
                    counts[m] = (counts[m] ?: 0) + hard
                }
            }
        }
        return counts.map { (m, n) -> MuscleVolume(m, n) }.sortedBy { it.sets }
    }

    /** Muscles the plan trains that got fewer than 10 hard sets in the last week. */
    fun lowMuscles(volumes: List<MuscleVolume>): List<String> =
        volumes.filter { it.status == "low" }.map { it.muscle }

    /** Biggest best-e1RM rise between the week before and this week, for lifts done in both. */
    fun topLiftGain(
        history: List<CompletedWorkout>,
        end: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
    ): LiftGain? {
        fun bestByExercise(from: LocalDate, to: LocalDate): Map<String, Pair<String, Double>> {
            val map = mutableMapOf<String, Pair<String, Double>>()
            for (w in history) {
                val d = dayOf(w.finishedAtEpochMs, zone)
                if (d.isBefore(from) || d.isAfter(to)) continue
                for (ex in w.exercises) for (s in ex.sets) {
                    if (!s.completed || s.setType == SetType.WARMUP) continue
                    val e = ProgressiveOverloadEngine.estimate1Rm(s.weight, s.reps)
                    if (e <= 0.0) continue
                    if (e > (map[ex.exerciseId]?.second ?: 0.0)) map[ex.exerciseId] = ex.exerciseName to e
                }
            }
            return map
        }
        val thisWeek = bestByExercise(end.minusDays(6), end)
        val lastWeek = bestByExercise(end.minusDays(13), end.minusDays(7))
        return thisWeek.mapNotNull { (id, now) ->
            val before = lastWeek[id] ?: return@mapNotNull null
            LiftGain(now.first, before.second, now.second)
        }.filter { it.gain > 0.0 }.maxByOrNull { it.gain / it.fromE1Rm }
    }

    fun weeklyReview(
        history: List<CompletedWorkout>,
        measurements: List<BodyMeasurement>,
        nutritionLogs: List<NutritionLogEntry>,
        plan: WorkoutPlan?,
        targetCalories: Int,
        targetProteinGrams: Int,
        fitnessGoal: String,
        end: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): WeeklyReview {
        val week = history.filter { inWindow(it, end, 7, zone) }
        val food = NutritionEngine.weeklyStats(nutritionLogs, end.toString(), targetCalories, targetProteinGrams)
        val volumes = setsPerMuscle(history, end, 7, zone)
        val planned = plan?.trainingDays?.size ?: 0
        val low = lowMuscles(volumes)

        val trend = RedditAllStarAnalytics.computeWeightTrend(measurements)
        val endMs = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val startMs = end.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()
        val inWeek = trend.filter { it.dateEpochMs in startMs until endMs }
        val weightChange = if (inWeek.size >= 2) {
            ((inWeek.last().trendWeight - inWeek.first().trendWeight) * 100).roundToInt() / 100.0
        } else {
            null
        }

        val suggestion = suggest(
            goal = fitnessGoal,
            weightChange = weightChange,
            daysLogged = food.daysLogged,
            avgProtein = food.avgProteinGrams,
            targetProtein = targetProteinGrams,
            workoutsDone = week.size,
            planned = planned,
            low = low,
        )

        return WeeklyReview(
            weekEnding = end.toString(),
            workoutsDone = week.size,
            workoutsPlanned = planned,
            totalVolume = week.sumOf { it.totalVolume },
            prCount = week.sumOf { it.prCount },
            weightChange = weightChange,
            avgCalories = food.avgCalories,
            avgProteinGrams = food.avgProteinGrams,
            daysFoodLogged = food.daysLogged,
            targetCalories = targetCalories,
            targetProteinGrams = targetProteinGrams,
            topLift = topLiftGain(history, end, zone),
            lowMuscles = low,
            suggestion = suggestion,
        )
    }

    /** One plain next step, most important first. */
    internal fun suggest(
        goal: String,
        weightChange: Double?,
        daysLogged: Int,
        avgProtein: Int,
        targetProtein: Int,
        workoutsDone: Int,
        planned: Int,
        low: List<String>,
    ): String = when {
        daysLogged < 4 ->
            "Log food on at least 5 days next week so the calorie advice can be trusted."
        planned > 0 && workoutsDone < planned ->
            "You trained $workoutsDone of $planned planned days. Aim to hit every session next week."
        targetProtein > 0 && avgProtein < targetProtein * 0.9 ->
            "Protein averaged ${avgProtein}g against ${targetProtein}g. Add a protein-rich snack each day."
        weightChange != null && goal == "fat_loss" && weightChange >= 0.0 ->
            "Weight didn't drop this week. Trim about 150 kcal a day, or turn on the adaptive target."
        weightChange != null && goal in setOf("muscle_building", "strength") && weightChange <= 0.0 ->
            "Weight didn't rise this week. Add about 150 kcal a day, mostly carbs around training."
        low.isNotEmpty() ->
            "${low.first().replaceFirstChar { it.uppercase() }} got under ${MuscleVolume.LOW_SETS} hard sets. Add 2-3 sets for it next week."
        else -> "Solid week. Keep the plan as it is."
    }
}
