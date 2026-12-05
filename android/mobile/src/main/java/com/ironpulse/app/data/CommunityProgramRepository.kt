package com.ironpulse.app.data

import android.content.Context
import com.ironpulse.shared.CommunityProgram
import com.ironpulse.shared.WorkoutPlan
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class CommunityProgramRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private var cached: List<CommunityProgram>? = null

    fun loadBundled(): List<CommunityProgram> {
        cached?.let { return it }
        val raw = context.assets.open("community_programs.json").bufferedReader().use { it.readText() }
        val parsed = json.decodeFromString<List<CommunityProgram>>(raw)
        cached = parsed
        return parsed
    }

    fun adoptProgram(
        program: CommunityProgram,
        customTrainingDays: List<String>? = null,
    ): WorkoutPlan {
        val days = (customTrainingDays?.takeIf { it.isNotEmpty() } ?: program.trainingDays)
            .ifEmpty { listOf("MON", "TUE", "WED", "THU", "FRI", "SAT") }
        val mappedRoutines = program.routines.mapIndexed { idx, routine ->
            routine.copy(
                id = UUID.randomUUID().toString(),
                dayOfWeek = days.getOrElse(idx) { routine.dayOfWeek },
            )
        }
        return WorkoutPlan(
            id = UUID.randomUUID().toString(),
            name = program.name,
            goal = program.goal,
            splitType = program.splitType,
            daysPerWeek = mappedRoutines.size,
            trainingDays = mappedRoutines.map { it.dayOfWeek }.distinct(),
            routines = mappedRoutines,
            source = "${program.author} (${program.source})",
            progressionNote = program.progressionNote,
        )
    }

    fun exportPlanJson(plan: WorkoutPlan): String = json.encodeToString(plan)

    fun importPlanJson(rawJson: String): Result<WorkoutPlan> = runCatching {
        runCatching { json.decodeFromString<WorkoutPlan>(rawJson) }.getOrElse {
            val prog = json.decodeFromString<CommunityProgram>(rawJson)
            adoptProgram(prog)
        }
    }
}
