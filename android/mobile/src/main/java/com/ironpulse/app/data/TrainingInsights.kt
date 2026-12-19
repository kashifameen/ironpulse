package com.ironpulse.app.data

import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.RoutineExercise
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
    val cardioMinutes: Int = 0,
    /** Lifts trained this week that haven't improved in five sessions despite a deload. */
    val stalledLifts: List<String> = emptyList(),
)

/** Heaviest weight lifted for at least [reps] reps, and when. */
data class RepMaxRecord(val reps: Int, val weight: Double, val actualReps: Int, val dateEpochMs: Long)

/** One past session of an exercise, newest first in lists. */
data class ExerciseSession(
    val dateEpochMs: Long,
    val workoutName: String,
    val sets: List<LoggedSet>,
    val bestE1Rm: Double,
    val volume: Double,
)

enum class StallFix { ADD_SET, SWAP, REP_RANGE }

data class StallOption(
    val fix: StallFix,
    val title: String,
    val detail: String,
    val swapToId: String? = null,
    val swapToName: String? = null,
    val newRepRange: String? = null,
)

/** Ways past a lift that has stopped improving, best first. */
data class StallAdvice(val sessions: Int, val bestE1Rm: Double, val options: List<StallOption>)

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
                // reps > 0 also drops a cardio interval ticked with no time or distance entered.
                val hard = ex.sets.count { it.completed && it.setType != SetType.WARMUP && !isCardioSet(it) && it.reps > 0 }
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

        val trend = RedditAllStarAnalytics.computeWeightTrend(measurements, zone)
        val endMs = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val startMs = end.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()
        val inWeek = trend.filter { it.dateEpochMs in startMs until endMs }
        val weightChange = if (inWeek.size >= 2) {
            ((inWeek.last().trendWeight - inWeek.first().trendWeight) * 100).roundToInt() / 100.0
        } else {
            null
        }

        val trainedThisWeek = week.flatMap { w -> w.exercises.map { it.exerciseId to it.exerciseName } }.distinctBy { it.first }
        val stalled = trainedThisWeek
            .filter { (id, _) -> isStalled(ProgressiveOverloadEngine.exerciseHistoryPoints(id, history)) }
            .map { it.second }

        val suggestion = suggest(
            goal = fitnessGoal,
            weightChange = weightChange,
            daysLogged = food.daysLogged,
            avgProtein = food.avgProteinGrams,
            targetProtein = targetProteinGrams,
            workoutsDone = week.size,
            planned = planned,
            low = low,
            stalled = stalled,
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
            cardioMinutes = cardioMinutes(week),
            stalledLifts = stalled,
        )
    }

    // ---------------- Tape measurements ----------------

    val MEASUREMENT_METRICS = listOf("Waist", "Chest", "Arms", "Thighs", "Body fat")

    fun measurementUnit(metric: String): String = if (metric == "Body fat") "%" else "cm"

    /** One tape measurement over time, oldest first, as (date, value); logs without it are skipped. */
    fun measurementSeries(measurements: List<BodyMeasurement>, metric: String): List<Pair<Long, Double>> =
        measurements.sortedBy { it.dateEpochMs }.mapNotNull { m ->
            val v = when (metric) {
                "Waist" -> m.waistCm
                "Chest" -> m.chestCm
                "Arms" -> m.armsCm
                "Thighs" -> m.thighsCm
                "Body fat" -> m.bodyFatPct
                else -> null
            }
            v?.takeIf { it > 0.0 && it.isFinite() }?.let { m.dateEpochMs to it }
        }

    // ---------------- Supersets in a routine ----------------

    /** A superset is two or more neighbouring exercises sharing a letter; anything else loses its letter. */
    fun normalizeSupersets(exercises: List<RoutineExercise>): List<RoutineExercise> =
        normalizeGroups(exercises.map { it.supersetGroup }).let { g -> exercises.mapIndexed { i, ex -> ex.copy(supersetGroup = g[i]) } }

    /** [normalizeSupersets] on the letters alone, so a workout's exercises can share the rule. */
    fun normalizeGroups(groups: List<String?>): List<String?> =
        groups.mapIndexed { i, g ->
            if (g == null) null
            else if (groups.getOrNull(i - 1) == g || groups.getOrNull(i + 1) == g) g
            else null
        }

    /** [toggleSupersetWithNext] on the letters alone. */
    fun toggleGroupWithNext(groups: List<String?>, index: Int): List<String?> {
        if (index < 0 || index + 1 >= groups.size) return groups
        val list = groups.toMutableList()
        val used = groups.filterNotNull().toSet()
        fun freshLetter() = ('A'..'Z').map { it.toString() }.firstOrNull { it !in used } ?: "A"
        fun relabelRunFrom(from: Int, letter: String) {
            val old = list[from]
            var i = from
            while (i < list.size && list[i] == old) {
                list[i] = letter
                i++
                if (old == null) break
            }
        }
        val a = groups[index]
        val b = groups[index + 1]
        if (a != null && a == b) {
            relabelRunFrom(index + 1, freshLetter())
        } else {
            val letter = a ?: b ?: freshLetter()
            list[index] = letter
            if (b != letter) relabelRunFrom(index + 1, letter)
        }
        return normalizeGroups(list)
    }

    /**
     * Links exercise [index] with the one after it, or unlinks them if they already are. Linking
     * joins the two chains they belong to; unlinking splits the chain between them, so a superset
     * of three or more keeps its other links.
     */
    fun toggleSupersetWithNext(exercises: List<RoutineExercise>, index: Int): List<RoutineExercise> {
        val a = exercises.getOrNull(index) ?: return exercises
        val b = exercises.getOrNull(index + 1) ?: return exercises
        val list = exercises.toMutableList()
        val used = exercises.mapNotNull { it.supersetGroup }.toSet()
        fun freshLetter() = ('A'..'Z').map { it.toString() }.firstOrNull { it !in used } ?: "A"
        /** Relabels the run of neighbours from [from] onwards that share its letter. */
        fun relabelRunFrom(from: Int, letter: String) {
            val old = list[from].supersetGroup
            var i = from
            while (i < list.size && list[i].supersetGroup == old) {
                list[i] = list[i].copy(supersetGroup = letter)
                i++
                if (old == null) break
            }
        }
        if (a.supersetGroup != null && a.supersetGroup == b.supersetGroup) {
            // Split: what follows keeps its own links under a new letter.
            relabelRunFrom(index + 1, freshLetter())
        } else {
            val letter = a.supersetGroup ?: b.supersetGroup ?: freshLetter()
            list[index] = a.copy(supersetGroup = letter)
            if (b.supersetGroup != letter) relabelRunFrom(index + 1, letter)
        }
        return normalizeSupersets(list)
    }

    // ---------------- Cardio ----------------

    fun isCardio(exercise: Exercise?): Boolean = exercise?.category.equals("cardio", ignoreCase = true)

    /** A set logged as time and/or distance instead of weight × reps. */
    fun isCardioSet(set: LoggedSet): Boolean = set.durationSeconds > 0 || set.distanceMeters > 0.0

    fun cardioMinutes(workouts: List<CompletedWorkout>): Int =
        (workouts.sumOf { w -> w.exercises.sumOf { ex -> ex.sets.filter { it.completed }.sumOf { it.durationSeconds } } } / 60.0).roundToInt()

    /** Kilometres for kg users, miles for lb users. */
    fun distanceUnit(weightUnit: String): String = if (weightUnit.equals("lb", ignoreCase = true)) "mi" else "km"

    fun metersPerDistanceUnit(weightUnit: String): Double = if (weightUnit.equals("lb", ignoreCase = true)) 1609.344 else 1000.0

    fun formatDistance(meters: Double, weightUnit: String): String {
        val v = meters / metersPerDistanceUnit(weightUnit)
        return "${((v * 100).roundToInt() / 100.0).toString().removeSuffix(".0")} ${distanceUnit(weightUnit)}"
    }

    fun formatDuration(seconds: Int): String {
        val m = seconds / 60
        val s = seconds % 60
        return if (s == 0) "$m min" else "%d:%02d".format(m, s)
    }

    /** "25 min · 5 km · 5:00 /km" for a cardio set; pace only when both time and distance are known. */
    fun cardioLabel(set: LoggedSet, weightUnit: String): String {
        val parts = mutableListOf<String>()
        if (set.durationSeconds > 0) parts.add(formatDuration(set.durationSeconds))
        if (set.distanceMeters > 0.0) parts.add(formatDistance(set.distanceMeters, weightUnit))
        if (set.durationSeconds > 0 && set.distanceMeters > 0.0) {
            val secPerUnit = (set.durationSeconds / (set.distanceMeters / metersPerDistanceUnit(weightUnit))).roundToInt()
            if (secPerUnit in 1..5999) parts.add("%d:%02d /%s".format(secPerUnit / 60, secPerUnit % 60, distanceUnit(weightUnit)))
        }
        return parts.joinToString(" · ").ifEmpty { "—" }
    }

    // ---------------- Exercise progress ----------------

    /** Heaviest weight lifted for at least 1, 3, 5, 8 and 10 reps (warm-ups excluded). */
    fun repMaxRecords(
        exerciseId: String,
        history: List<CompletedWorkout>,
        repTargets: List<Int> = listOf(1, 3, 5, 8, 10),
    ): List<RepMaxRecord> {
        val sets = history.sortedBy { it.startedAtEpochMs }.flatMap { w ->
            w.exercises.filter { it.exerciseId == exerciseId }.flatMap { ex ->
                ex.sets.filter { it.completed && it.setType != SetType.WARMUP && it.weight > 0.0 && it.reps > 0 }
                    .map { it to w.startedAtEpochMs }
            }
        }
        return repTargets.mapNotNull { target ->
            // maxByOrNull keeps the first of equal weights, i.e. the day the record was first set.
            val best = sets.filter { it.first.reps >= target }.maxByOrNull { it.first.weight } ?: return@mapNotNull null
            RepMaxRecord(target, best.first.weight, best.first.reps, best.second)
        }
    }

    /** Every session of this exercise, newest first, with what was actually done. */
    fun exerciseSessions(exerciseId: String, history: List<CompletedWorkout>): List<ExerciseSession> =
        history.sortedByDescending { it.startedAtEpochMs }.mapNotNull { w ->
            val sets = w.exercises.filter { it.exerciseId == exerciseId }.flatMap { ex -> ex.sets.filter { it.completed } }
            if (sets.isEmpty()) return@mapNotNull null
            val working = sets.filter { it.setType != SetType.WARMUP }
            ExerciseSession(
                dateEpochMs = w.startedAtEpochMs,
                workoutName = w.name,
                sets = sets,
                bestE1Rm = working.maxOfOrNull { ProgressiveOverloadEngine.estimate1Rm(it.weight, it.reps) } ?: 0.0,
                volume = working.sumOf { it.weight * it.reps },
            )
        }

    // ---------------- Stall helper ----------------

    /**
     * True when the best estimated 1RM of the last [window] sessions is no better than what came
     * before them, and those sessions already include a deload: lighter weeks alone didn't fix it.
     * [points] are chronological (see [ProgressiveOverloadEngine.exerciseHistoryPoints]).
     */
    fun isStalled(points: List<ExerciseSessionPoint>, window: Int = STALL_WINDOW): Boolean {
        if (points.size < window + 1) return false
        val recent = points.takeLast(window)
        val baseline = points.dropLast(window).maxOf { it.bestE1Rm }
        if (baseline <= 0.0 || recent.maxOf { it.bestE1Rm } > baseline * 1.005) return false
        return points.takeLast(window + 1).zipWithNext().any { (a, b) -> ProgressiveOverloadEngine.isDeloadSession(a, b) }
    }

    /**
     * What to try when a lift has stalled, or null when it hasn't. [weeklySetsForMuscle] is the
     * hard sets its main muscle got in the last 7 days (null when unknown); [alternatives] are
     * same-muscle exercises to swap to.
     */
    fun stallAdvice(
        points: List<ExerciseSessionPoint>,
        primaryMuscle: String?,
        weeklySetsForMuscle: Int?,
        alternatives: List<Exercise>,
        targetReps: String,
    ): StallAdvice? {
        if (!isStalled(points)) return null
        val options = mutableListOf<StallOption>()
        if (primaryMuscle != null && weeklySetsForMuscle != null && weeklySetsForMuscle < MuscleVolume.LOW_SETS) {
            options.add(
                StallOption(
                    fix = StallFix.ADD_SET,
                    title = "Add a set",
                    detail = "${primaryMuscle.replaceFirstChar { it.uppercase() }} is getting $weeklySetsForMuscle hard sets a week; " +
                        "${MuscleVolume.LOW_SETS}-${MuscleVolume.HIGH_SETS} is the guide.",
                ),
            )
        }
        alternatives.firstOrNull()?.let { alt ->
            options.add(
                StallOption(
                    fix = StallFix.SWAP,
                    title = "Swap the exercise",
                    detail = "Try ${alt.name}, or another movement for the same muscle, for a few weeks, then come back.",
                    swapToId = alt.id,
                    swapToName = alt.name,
                ),
            )
        }
        val (_, maxReps) = ProgressiveOverloadEngine.parseRepRange(targetReps)
        val newRange = if (maxReps <= 8) "8-12" else "5-8"
        options.add(
            StallOption(
                fix = StallFix.REP_RANGE,
                title = "Switch to $newRange reps",
                detail = if (maxReps <= 8) "Lighter weight for more reps builds the base to lift heavier later."
                else "Heavier weight for fewer reps for a few weeks.",
                newRepRange = newRange,
            ),
        )
        return StallAdvice(sessions = STALL_WINDOW, bestE1Rm = points.maxOf { it.bestE1Rm }, options = options)
    }

    const val STALL_WINDOW = 5

    /** How long a stall card stays hidden after one of its fixes is picked. */
    const val STALL_SNOOZE_DAYS = 21

    private val SWAP_CATEGORIES = setOf("strength", "powerlifting")
    private val SWAP_EQUIPMENT = setOf("barbell", "dumbbell", "cable", "machine", "body only", "e-z curl bar", "kettlebells")

    /**
     * Sensible replacements for a stalled lift: ordinary gym movements for the same main muscle
     * with the same mechanic (compound or isolation) and direction (push or pull). Ones the user
     * has logged before come first, then the closest match on supporting muscles.
     */
    fun stallSwapCandidates(exercise: Exercise?, all: List<Exercise>, loggedIds: Set<String> = emptySet()): List<Exercise> {
        if (exercise == null) return emptyList()
        val primaries = exercise.primaryMuscles.map { it.trim().lowercase() }.toSet()
        val secondaries = exercise.secondaryMuscles.map { it.trim().lowercase() }.toSet()
        return all
            .filter { c ->
                c.id != exercise.id &&
                    c.category.lowercase() in SWAP_CATEGORIES &&
                    c.equipment?.lowercase() in SWAP_EQUIPMENT &&
                    c.mechanic == exercise.mechanic &&
                    (exercise.force == null || c.force == exercise.force) &&
                    c.primaryMuscles.any { it.trim().lowercase() in primaries } &&
                    !c.name.contains("band", ignoreCase = true) && !c.name.contains("chain", ignoreCase = true)
            }
            .sortedWith(
                compareBy<Exercise>(
                    { if (it.id in loggedIds) 0 else 1 },
                    { -it.secondaryMuscles.count { m -> m.trim().lowercase() in secondaries } },
                    { kotlin.math.abs(it.secondaryMuscles.size - secondaries.size) },
                    { if (it.equipment != exercise.equipment) 0 else 1 },
                    { it.name },
                ),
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
        stalled: List<String> = emptyList(),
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
        stalled.isNotEmpty() ->
            "${stalled.first()} hasn't improved in $STALL_WINDOW sessions. Open it in your next workout for ways past the stall."
        low.isNotEmpty() ->
            "${low.first().replaceFirstChar { it.uppercase() }} got under ${MuscleVolume.LOW_SETS} hard sets. Add 2-3 sets for it next week."
        else -> "Solid week. Keep the plan as it is."
    }
}
