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

    fun exerciseHistoryPoints(exerciseId: String, history: List<CompletedWorkout>): List<ExerciseSessionPoint> {
        val points = mutableListOf<ExerciseSessionPoint>()
        for (wk in history) {
            val ex = wk.exercises.firstOrNull { it.exerciseId == exerciseId } ?: continue
            val working = ex.sets.filter { it.completed && it.setType != SetType.WARMUP && it.reps > 0 }
            if (working.isEmpty()) continue
            val bestSet = working.maxBy { estimate1Rm(it.weight, it.reps) }
            val best1Rm = estimate1Rm(bestSet.weight, bestSet.reps)
            val maxW = working.maxOf { it.weight }
            val vol = working.sumOf { it.weight * it.reps }
            val wLabel = if (bestSet.weight % 1.0 == 0.0) bestSet.weight.toInt().toString() else "%.1f".format(bestSet.weight)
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
        val lastSets = lastSessionWorkingSets(exerciseId, history)
        val points = exerciseHistoryPoints(exerciseId, history)
        val best1Rm = points.maxOfOrNull { it.bestE1Rm } ?: 0.0

        val isBodyweight = exercise?.equipment.equals("body only", ignoreCase = true)
        val isBarbellOrMachine = exercise?.equipment.equals("barbell", ignoreCase = true) ||
            exercise?.equipment.equals("machine", ignoreCase = true) ||
            exercise?.mechanic.equals("compound", ignoreCase = true)

        if (lastSets.isEmpty()) {
            val starterWeight = when {
                isBodyweight -> 0.0
                weightUnit == "lb" -> if (isBarbellOrMachine) 95.0 else 25.0
                else -> if (isBarbellOrMachine) 40.0 else 12.0
            }
            return OverloadRecommendation(
                exerciseId = exerciseId,
                hasHistory = false,
                lastSetSummary = "First time logging",
                recommendedWeight = starterWeight,
                recommendedReps = minRep,
                targetRepRange = targetRepRange,
                badge = "Set Baseline",
                reason = "Pick a weight where $minRep–$maxRep reps feels like RPE 8. IronPulse will track and auto-progress from here.",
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

        // Stall detection: last 3+ sessions flat or declining e1RM
        val isStalled = if (points.size >= 3) {
            val lastThree = points.takeLast(3).map { it.bestE1Rm }
            lastThree[2] <= lastThree[1] && lastThree[1] <= lastThree[0] && lastThree[0] > 0.0
        } else false

        val increment = when {
            isBodyweight && topWeight == 0.0 -> 0.0
            weightUnit == "lb" -> if (isBarbellOrMachine) 5.0 else 2.5
            else -> if (isBarbellOrMachine) 2.5 else 2.0
        }

        if (isStalled && topWeight > 0.0) {
            val deloadWeight = roundToHalf(topWeight * 0.9)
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
                val nextReps = maxRep + 2
                OverloadRecommendation(
                    exerciseId = exerciseId,
                    hasHistory = true,
                    lastWeight = topWeight,
                    lastReps = avgReps,
                    lastSetSummary = lastSummary,
                    recommendedWeight = topWeight,
                    recommendedReps = nextReps,
                    targetRepRange = targetRepRange,
                    badge = "↑ Push +2 Reps",
                    reason = "You mastered all sets last time! Push to $nextReps reps or add weight.",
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

    /** Generates 3 ramped warm-up sets (50% × 8, 70% × 5, 85% × 2) before working sets. */
    fun generateWarmupSets(workingWeight: Double, barWeight: Double = 20.0): List<LoggedSet> {
        val w = workingWeight.coerceAtLeast(barWeight)
        val ramp = listOf(
            roundTo2Point5((w * 0.50).coerceAtLeast(barWeight)) to 8,
            roundTo2Point5((w * 0.70).coerceAtLeast(barWeight)) to 5,
            roundTo2Point5((w * 0.85).coerceAtLeast(barWeight)) to 2,
        )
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
                val workingSets = exLog.sets.count { it.completed && it.setType != SetType.WARMUP }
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

    fun formatWeight(w: Double): String =
        if (w % 1.0 == 0.0) w.toInt().toString() else "%.1f".format(w)

    private fun roundToHalf(value: Double): Double = (value * 2.0).roundToInt() / 2.0
    private fun roundTo2Point5(value: Double): Double = (value / 2.5).roundToInt() * 2.5
}
