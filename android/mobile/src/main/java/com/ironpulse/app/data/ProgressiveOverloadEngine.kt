package com.ironpulse.app.data

import com.ironpulse.shared.BodyMeasurement
import com.ironpulse.shared.CompletedWorkout
import com.ironpulse.shared.Exercise
import com.ironpulse.shared.LoggedSet
import com.ironpulse.shared.OverloadRecommendation
import com.ironpulse.shared.SetType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.roundToInt

enum class RecoveryState { FATIGUED, RECOVERING, FRESH }

data class ExerciseSessionPoint(
    val dateEpochMs: Long,
    val bestE1Rm: Double,
    val maxWeight: Double,
    val bestSetLabel: String,
    val totalVolume: Double,
)

data class AchievementBadge(
    val id: String,
    val title: String,
    val subtitle: String,
    val unlocked: Boolean,
    val progressText: String,
)

data class StreakStats(
    val currentWeekCount: Int,
    val weeklyGoal: Int,
    val weekStreak: Int,
    val totalWorkouts: Int,
    val daysSinceLastWorkout: Int?,
    val completedDayKeysThisWeek: Set<String>, // MON..SUN
)

object ProgressiveOverloadEngine {

    fun estimate1Rm(weight: Double, reps: Int): Double {
        if (weight <= 0.0 || reps <= 0) return 0.0
        if (reps == 1) return weight
        return weight * (1.0 + reps / 30.0)
    }

    fun parseRepRange(repRange: String): Pair<Int, Int> {
        val cleaned = repRange.replace("+", "").trim()
        val parts = cleaned.split("-", "–")
        val min = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: 8
        val max = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: min
        return min to max.coerceAtLeast(min)
    }

    /** Returns working sets from the most recent completed session for this exercise. */
    fun lastSessionWorkingSets(exerciseId: String, history: List<CompletedWorkout>): List<LoggedSet> {
        for (wk in history) {
            val ex = wk.exercises.firstOrNull { it.exerciseId == exerciseId } ?: continue
            val working = ex.sets.filter { it.completed && it.setType != SetType.WARMUP && it.reps > 0 }
            if (working.isNotEmpty()) return working
        }
        return emptyList()
    }

    /**
     * Sets that drive progression: straight working sets only. Warm-ups, drop sets and to-failure
     * back-off sets would otherwise drag the average down and block weight increases.
     * Falls back to all non-warm-up sets if a session has no straight sets at all.
     */
    fun progressionSets(sets: List<LoggedSet>): List<LoggedSet> {
        val done = sets.filter { it.completed && it.reps > 0 && it.setType != SetType.WARMUP }
        val straight = done.filter { it.setType == SetType.NORMAL }
        return straight.ifEmpty { done.filter { it.setType != SetType.DROPSET }.ifEmpty { done } }
    }

    /** Most recent session's progression sets for this exercise (see [progressionSets]). */
    fun lastSessionProgressionSets(exerciseId: String, history: List<CompletedWorkout>): List<LoggedSet> {
        for (wk in history) {
            val ex = wk.exercises.firstOrNull { it.exerciseId == exerciseId } ?: continue
            val sets = progressionSets(ex.sets)
            if (sets.isNotEmpty()) return sets
        }
        return emptyList()
    }

    fun exerciseHistoryPoints(exerciseId: String, history: List<CompletedWorkout>): List<ExerciseSessionPoint> {
        val points = mutableListOf<ExerciseSessionPoint>()
        for (wk in history) {
            val ex = wk.exercises.firstOrNull { it.exerciseId == exerciseId } ?: continue
            val working = progressionSets(ex.sets)
            if (working.isEmpty()) continue
            val bestSet = working.maxBy { estimate1Rm(it.weight, it.reps) }
            val best1Rm = estimate1Rm(bestSet.weight, bestSet.reps)
            val maxW = working.maxOf { it.weight }
            val vol = working.sumOf { it.weight * it.reps }
            val wLabel = formatWeight(bestSet.weight)
            points.add(
                ExerciseSessionPoint(
                    dateEpochMs = wk.startedAtEpochMs,
                    bestE1Rm = (best1Rm * 10.0).roundToInt() / 10.0,
                    maxWeight = maxW,
                    bestSetLabel = "${wLabel}×${bestSet.reps}",
                    totalVolume = vol,
                )
            )
        }
        return points.reversed() // chronological
    }

    /**
     * Core double-progression + RPE-aware + stall/deload recommendation engine.
     * Examines what the user did last time and prescribes exact next weight & reps.
     */
    fun recommend(
        exerciseId: String,
        exercise: Exercise?,
        targetRepRange: String,
        history: List<CompletedWorkout>,
        weightUnit: String,
    ): OverloadRecommendation {
        val (minRep, maxRep) = parseRepRange(targetRepRange)
        val lastSets = lastSessionProgressionSets(exerciseId, history)
        val points = exerciseHistoryPoints(exerciseId, history)
        val best1Rm = points.maxOfOrNull { it.bestE1Rm } ?: 0.0

        val isBodyweight = isBodyweightExercise(exercise)

        if (lastSets.isEmpty()) {
            // No made-up starting load (a "40 kg" dumbbell default is dangerous for beginners):
            // the lifter picks the first working weight and progression starts from there.
            return OverloadRecommendation(
                exerciseId = exerciseId,
                hasHistory = false,
                lastSetSummary = "First time logging",
                recommendedWeight = 0.0,
                recommendedReps = minRep,
                targetRepRange = targetRepRange,
                badge = "Set Baseline",
                reason = if (isBodyweight) {
                    "Do $minRep–$maxRep clean reps. IronPulse will track and auto-progress from here."
                } else {
                    "Enter a weight where $minRep–$maxRep reps feels like RPE 8 (2–3 reps left). IronPulse will track and auto-progress from here."
                },
                bestEstimated1Rm = 0.0,
                sessionsCount = 0,
            )
        }

        val topWeight = lastSets.maxOf { it.weight }
        val avgReps = lastSets.map { it.reps }.average().roundToInt().coerceAtLeast(1)
        val allHitTop = lastSets.all { it.reps >= maxRep }
        val allHitMin = lastSets.all { it.reps >= minRep }
        val rpeValues = lastSets.mapNotNull { it.rpe }
        val avgRpe = if (rpeValues.isNotEmpty()) rpeValues.average() else null
        val tooHard = avgRpe != null && avgRpe >= 9.5

        val lastSummary = lastSets.joinToString(", ") { s ->
            val w = formatWeight(s.weight)
            if (s.weight > 0) "$w×${s.reps}" else "${s.reps}r"
        }

        val increment = if (isBodyweight && topWeight == 0.0) 0.0 else loadIncrement(exercise, weightUnit)

        // A session lifted ~10% lighter than the one before it is a deload. Deloads must not count
        // toward stall detection (otherwise one deload triggers the next: X → 0.9X → 0.81X …).
        val deloadFlags = points.mapIndexed { i, p -> i > 0 && isDeloadSession(points[i - 1], p) }
        val lastWasDeload = deloadFlags.lastOrNull() == true

        if (lastWasDeload && topWeight > 0.0) {
            val preDeload = points[points.size - 2].maxWeight
            if (preDeload > topWeight) {
                return OverloadRecommendation(
                    exerciseId = exerciseId,
                    hasHistory = true,
                    lastWeight = topWeight,
                    lastReps = avgReps,
                    lastSetSummary = lastSummary,
                    recommendedWeight = preDeload,
                    recommendedReps = minRep,
                    targetRepRange = targetRepRange,
                    badge = "Back to ${formatWeight(preDeload)} $weightUnit",
                    reason = "Deload done. Return to your pre-deload ${formatWeight(preDeload)} $weightUnit for $minRep–$maxRep reps — it should move faster now.",
                    bestEstimated1Rm = best1Rm,
                    sessionsCount = points.size,
                )
            }
        }

        // Stall detection: last 3 sessions flat or declining e1RM, with no deload among them.
        // Volume must be flat too: in double progression the first set often stays the same while
        // the later sets gain reps, which is progress, not a plateau.
        val isStalled = if (points.size >= 3 && deloadFlags.takeLast(3).none { it } && !allHitTop) {
            val lastThree = points.takeLast(3)
            val e1 = lastThree.map { it.bestE1Rm }
            val vol = lastThree.map { it.totalVolume }
            e1[2] <= e1[1] && e1[1] <= e1[0] && e1[0] > 0.0 && vol[2] <= vol[1] && vol[1] <= vol[0]
        } else false

        if (isStalled && topWeight > 0.0) {
            val deloadWeight = roundToIncrement(topWeight * 0.9, increment.takeIf { it > 0.0 } ?: 0.5)
            return OverloadRecommendation(
                exerciseId = exerciseId,
                hasHistory = true,
                lastWeight = topWeight,
                lastReps = avgReps,
                lastSetSummary = lastSummary,
                recommendedWeight = deloadWeight,
                recommendedReps = minRep,
                targetRepRange = targetRepRange,
                badge = "Deload -10%",
                reason = "Strength plateaued over your last 3 sessions. Drop to ${formatWeight(deloadWeight)} $weightUnit today to shed fatigue and break through next week.",
                isDeload = true,
                bestEstimated1Rm = best1Rm,
                sessionsCount = points.size,
            )
        }

        if (allHitTop && !tooHard) {
            return if (increment > 0.0) {
                val nextWeight = topWeight + increment
                OverloadRecommendation(
                    exerciseId = exerciseId,
                    hasHistory = true,
                    lastWeight = topWeight,
                    lastReps = avgReps,
                    lastSetSummary = lastSummary,
                    recommendedWeight = nextWeight,
                    recommendedReps = minRep,
                    targetRepRange = targetRepRange,
                    badge = "↑ Add +${formatWeight(increment)} $weightUnit",
                    reason = "You nailed $maxRep+ reps on every set last session! Level up to ${formatWeight(nextWeight)} $weightUnit × $minRep reps.",
                    bestEstimated1Rm = best1Rm,
                    sessionsCount = points.size,
                )
            } else {
                // No load to add: keep adding reps beyond the range rather than repeating its top + 2.
                val bestReps = lastSets.maxOf { it.reps }
                val nextReps = maxOf(maxRep + 1, bestReps + 1)
                OverloadRecommendation(
                    exerciseId = exerciseId,
                    hasHistory = true,
                    lastWeight = topWeight,
                    lastReps = avgReps,
                    lastSetSummary = lastSummary,
                    recommendedWeight = topWeight,
                    recommendedReps = nextReps,
                    targetRepRange = targetRepRange,
                    badge = "↑ Aim for $nextReps reps",
                    reason = "You mastered all sets last time! Push to $nextReps reps, or add weight once that gets easy.",
                    bestEstimated1Rm = best1Rm,
                    sessionsCount = points.size,
                )
            }
        }

        if (allHitMin && !tooHard) {
            val nextReps = (avgReps + 1).coerceAtMost(maxRep)
            return OverloadRecommendation(
                exerciseId = exerciseId,
                hasHistory = true,
                lastWeight = topWeight,
                lastReps = avgReps,
                lastSetSummary = lastSummary,
                recommendedWeight = topWeight,
                recommendedReps = nextReps,
                targetRepRange = targetRepRange,
                badge = "↑ Beat +1 Rep",
                reason = "Hold ${formatWeight(topWeight)} $weightUnit and aim for $nextReps reps per set to earn your next weight jump.",
                bestEstimated1Rm = best1Rm,
                sessionsCount = points.size,
            )
        }

        return OverloadRecommendation(
            exerciseId = exerciseId,
            hasHistory = true,
            lastWeight = topWeight,
            lastReps = avgReps,
            lastSetSummary = lastSummary,
            recommendedWeight = topWeight,
            recommendedReps = minRep.coerceAtLeast(avgReps),
            targetRepRange = targetRepRange,
            badge = "Consolidate",
            reason = if (tooHard) {
                "Last session averaged RPE ${"%.1f".format(avgRpe)} — repeat ${formatWeight(topWeight)} $weightUnit with sharper technique."
            } else {
                "Build up cleanly to $minRep–$maxRep reps at ${formatWeight(topWeight)} $weightUnit before increasing load."
            },
            bestEstimated1Rm = best1Rm,
            sessionsCount = points.size,
        )
    }

    /**
     * Generates 3 ramped warm-up sets (50% × 8, 70% × 5, 85% × 2) before working sets. [barWeight]
     * is the lightest a warm-up can be (the empty bar for barbell lifts, 0 for anything else).
     * Warm-ups never come out heavier than the working weight; with no load there are none.
     */
    fun generateWarmupSets(workingWeight: Double, barWeight: Double = 20.0, step: Double = 2.5): List<LoggedSet> {
        if (workingWeight <= 0.0) return emptyList()
        val w = workingWeight.coerceAtLeast(barWeight)
        val ramp = listOf(0.50 to 8, 0.70 to 5, 0.85 to 2)
            .map { (pct, reps) -> roundToIncrement((w * pct).coerceAtLeast(barWeight), step).coerceAtMost(w) to reps }
            .filter { (weight, _) -> weight > 0.0 }
        return ramp.mapIndexed { idx, (weight, reps) ->
            LoggedSet(
                id = UUID.randomUUID().toString(),
                setNumber = idx + 1,
                setType = SetType.WARMUP,
                weight = weight,
                reps = reps,
                restSeconds = 60,
            )
        }
    }

    /** Calculates per-muscle recovery state based on hours since last worked. */
    fun muscleRecoveryMap(
        history: List<CompletedWorkout>,
        exerciseById: Map<String, Exercise>,
        nowMs: Long = System.currentTimeMillis(),
    ): Map<String, RecoveryState> {
        val lastWorkedMs = mutableMapOf<String, Long>()
        for (wk in history) {
            for (exLog in wk.exercises) {
                if (exLog.sets.none { it.completed }) continue
                val muscles = exLog.primaryMuscles.ifEmpty {
                    exerciseById[exLog.exerciseId]?.primaryMuscles.orEmpty()
                }
                for (m in muscles) {
                    val key = m.lowercase()
                    val prev = lastWorkedMs[key] ?: 0L
                    if (wk.finishedAtEpochMs > prev) lastWorkedMs[key] = wk.finishedAtEpochMs
                }
            }
        }
        val result = mutableMapOf<String, RecoveryState>()
        for ((muscle, ts) in lastWorkedMs) {
            val hours = (nowMs - ts) / (1000.0 * 3600.0)
            result[muscle] = when {
                hours < 24.0 -> RecoveryState.FATIGUED
                hours < 48.0 -> RecoveryState.RECOVERING
                else -> RecoveryState.FRESH
            }
        }
        return result
    }

    /** Counts completed working sets per primary muscle over the last 7 days. */
    fun weeklyWorkingSetsByMuscle(
        history: List<CompletedWorkout>,
        exerciseById: Map<String, Exercise>,
        nowMs: Long = System.currentTimeMillis(),
    ): Map<String, Int> {
        val sevenDaysAgo = nowMs - 7L * 24L * 3600L * 1000L
        val counts = mutableMapOf<String, Int>()
        for (wk in history) {
            if (wk.startedAtEpochMs < sevenDaysAgo) continue
            for (exLog in wk.exercises) {
                // Cardio intervals (time and distance, no reps) are not working sets.
                val workingSets = exLog.sets.count {
                    it.completed && it.setType != SetType.WARMUP && it.reps > 0 && it.durationSeconds == 0 && it.distanceMeters == 0.0
                }
                if (workingSets == 0) continue
                val muscles = exLog.primaryMuscles.ifEmpty {
                    exerciseById[exLog.exerciseId]?.primaryMuscles.orEmpty()
                }
                for (m in muscles) {
                    val key = m.lowercase()
                    counts[key] = (counts[key] ?: 0) + workingSets
                }
            }
        }
        return counts.toList().sortedByDescending { it.second }.toMap()
    }

    fun calculateStreaks(history: List<CompletedWorkout>, weeklyGoal: Int): StreakStats {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val startOfWeek = today.minusDays((today.dayOfWeek.value - 1).toLong()) // Monday

        val workoutDates = history.map {
            Instant.ofEpochMilli(it.startedAtEpochMs).atZone(zone).toLocalDate()
        }.distinct().sortedDescending()

        val thisWeekDates = workoutDates.filter { !it.isBefore(startOfWeek) }
        val completedDayKeys = thisWeekDates.map { dayKeyOf(it) }.toSet()

        val daysSinceLast = workoutDates.firstOrNull()?.let {
            ChronoUnit.DAYS.between(it, today).toInt().coerceAtLeast(0)
        }

        // Consecutive active weeks (at least 1 workout/week)
        var weekStreak = 0
        var checkWeekStart = startOfWeek
        // If user hasn't trained yet this week, check starting from last week so streak isn't prematurely 0 on Monday morning
        val trainedThisWeek = workoutDates.any { !it.isBefore(startOfWeek) }
        if (!trainedThisWeek) checkWeekStart = startOfWeek.minusWeeks(1)

        while (true) {
            val weekEnd = checkWeekStart.plusDays(6)
            val hasWorkoutInWeek = workoutDates.any { !it.isBefore(checkWeekStart) && !it.isAfter(weekEnd) }
            if (hasWorkoutInWeek) {
                weekStreak++
                checkWeekStart = checkWeekStart.minusWeeks(1)
            } else {
                break
            }
        }

        return StreakStats(
            currentWeekCount = thisWeekDates.size,
            weeklyGoal = weeklyGoal.coerceAtLeast(1),
            weekStreak = weekStreak,
            totalWorkouts = history.size,
            daysSinceLastWorkout = daysSinceLast,
            completedDayKeysThisWeek = completedDayKeys,
        )
    }

    fun evaluateBadges(
        history: List<CompletedWorkout>,
        measurements: List<BodyMeasurement>,
        weeklyGoal: Int,
    ): List<AchievementBadge> {
        val totalWorkouts = history.size
        val totalVolume = history.sumOf { it.totalVolume }
        val totalPrs = history.sumOf { it.prCount }
        val streaks = calculateStreaks(history, weeklyGoal)

        return listOf(
            AchievementBadge(
                id = "first_workout",
                title = "First Rep Logged",
                subtitle = "Complete your very first workout",
                unlocked = totalWorkouts >= 1,
                progressText = "${totalWorkouts.coerceAtMost(1)}/1",
            ),
            AchievementBadge(
                id = "weekly_goal",
                title = "Weekly Warrior",
                subtitle = "Hit your weekly workout goal",
                unlocked = streaks.currentWeekCount >= streaks.weeklyGoal,
                progressText = "${streaks.currentWeekCount}/${streaks.weeklyGoal}",
            ),
            AchievementBadge(
                id = "iron_10k",
                title = "10-Ton Club",
                subtitle = "Lift 10,000+ total volume",
                unlocked = totalVolume >= 10_000.0,
                progressText = "${totalVolume.toInt()}/10000",
            ),
            AchievementBadge(
                id = "pr_hunter",
                title = "PR Hunter",
                subtitle = "Smash 5 Personal Records",
                unlocked = totalPrs >= 5,
                progressText = "${totalPrs.coerceAtMost(5)}/5",
            ),
            AchievementBadge(
                id = "consistent_4w",
                title = "Unstoppable Habit",
                subtitle = "Maintain a 4-week training streak",
                unlocked = streaks.weekStreak >= 4,
                progressText = "${streaks.weekStreak.coerceAtMost(4)}/4 wks",
            ),
            AchievementBadge(
                id = "body_tracker",
                title = "Dialed In",
                subtitle = "Log 3 body weight check-ins",
                unlocked = measurements.size >= 3,
                progressText = "${measurements.size.coerceAtMost(3)}/3",
            ),
        )
    }

    fun dayKeyOf(date: LocalDate = LocalDate.now()): String = when (date.dayOfWeek.value) {
        1 -> "MON"
        2 -> "TUE"
        3 -> "WED"
        4 -> "THU"
        5 -> "FRI"
        6 -> "SAT"
        else -> "SUN"
    }

    /**
     * Locale-independent ("102.5", never "102,5") so the value round-trips through input fields
     * on devices set to comma-decimal languages.
     */
    fun formatWeight(w: Double): String {
        if (!w.isFinite()) return "0"
        val rounded = (w * 100.0).roundToInt() / 100.0
        return if (rounded % 1.0 == 0.0) rounded.toInt().toString()
        else String.format(java.util.Locale.ROOT, "%.2f", rounded).trimEnd('0').trimEnd('.')
    }

    /**
     * Re-derives PR flags for one exercise's sets in the current session.
     * - [historicalBestE1Rm] null means the lift was never logged before: the first session is a
     *   baseline, not a wall of PRs.
     * - Only the single best completed working set can be a PR, and only if it beats history, so
     *   one heavy day counts as one PR instead of one per set.
     * - Uses the weight exactly as logged (per dumbbell when doubled), matching how history is scored.
     */
    fun markPrs(sets: List<LoggedSet>, historicalBestE1Rm: Double?): List<LoggedSet> {
        val best = sets
            .filter { it.completed && it.setType != SetType.WARMUP && it.weight > 0.0 && it.reps > 0 }
            .maxByOrNull { estimate1Rm(it.weight, it.reps) }
        val bestE1Rm = best?.let { estimate1Rm(it.weight, it.reps) } ?: 0.0
        val prId = if (best != null && historicalBestE1Rm != null && bestE1Rm > historicalBestE1Rm + 1e-6) best.id else null
        return sets.map { s -> if (s.isPr == (s.id == prId)) s else s.copy(isPr = s.id == prId) }
    }

    /** All-time best e1RM per exercise from completed working sets (warm-ups excluded). */
    fun bestE1RmByExercise(history: List<CompletedWorkout>): Map<String, Double> {
        val map = mutableMapOf<String, Double>()
        for (wk in history) for (ex in wk.exercises) for (s in ex.sets) {
            if (!s.completed || s.setType == SetType.WARMUP || s.weight <= 0.0 || s.reps <= 0) continue
            val e = estimate1Rm(s.weight, s.reps)
            if (e > (map[ex.exerciseId] ?: 0.0)) map[ex.exerciseId] = e
        }
        return map
    }

    fun isBodyweightExercise(exercise: Exercise?): Boolean =
        exercise?.equipment.equals("body only", ignoreCase = true)

    /**
     * Smallest sensible load jump for this equipment: barbell 2.5 kg / 5 lb (two smallest plates),
     * dumbbells & kettlebells 2 kg / 5 lb (rack steps), machines & cables 2.5 kg / 5 lb (stack pin),
     * anything else 1 kg / 2.5 lb.
     */
    fun loadIncrement(exercise: Exercise?, weightUnit: String): Double {
        val eq = exercise?.equipment?.lowercase().orEmpty()
        val lb = weightUnit.equals("lb", ignoreCase = true)
        return when {
            eq == "barbell" || eq == "e-z curl bar" -> if (lb) 5.0 else 2.5
            eq == "dumbbell" || eq == "kettlebells" -> if (lb) 5.0 else 2.0
            eq == "machine" || eq == "cable" -> if (lb) 5.0 else 2.5
            exercise?.mechanic.equals("compound", ignoreCase = true) -> if (lb) 5.0 else 2.5
            else -> if (lb) 2.5 else 1.0
        }
    }

    /** True when [cur] was lifted at least ~8% lighter than [prev] — i.e. a deliberate deload. */
    fun isDeloadSession(prev: ExerciseSessionPoint, cur: ExerciseSessionPoint): Boolean =
        prev.maxWeight > 0.0 && cur.maxWeight > 0.0 && cur.maxWeight <= prev.maxWeight * 0.92

    fun roundToIncrement(value: Double, step: Double): Double {
        if (!value.isFinite() || step <= 0.0) return value
        return (value / step).roundToInt() * step
    }
}
