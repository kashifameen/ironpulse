package com.ironpulse.app.data

import com.ironpulse.shared.NutritionLogEntry

/**
 * Mirrors the food diary of an external app (MyFitnessPal via Health Connect) into the local log.
 *
 * Semantics: for every day inside the sync window, the set of imported entries becomes *exactly*
 * what Health Connect returned for that day. That way edits (MFP rewrites the record), deletes and
 * meals moved to another day in MyFitnessPal are reflected, and nothing is ever counted twice.
 * Entries logged inside IronPulse and imported entries outside the window are never touched.
 */
object NutritionImportMerger {

    data class Result(
        val entries: List<NutritionLogEntry>,
        val added: Int,
        val updated: Int,
        val removed: Int,
    ) {
        val changed: Boolean get() = added + updated + removed > 0
    }

    fun merge(
        existing: List<NutritionLogEntry>,
        fresh: List<NutritionLogEntry>,
        windowDates: Set<String>,
    ): Result {
        val freshInWindow = fresh.filter { it.dateKey in windowDates }.distinctBy { it.id }
        val freshIds = freshInWindow.associateBy { it.id }

        val previousImported = existing.filter { it.isImported && it.dateKey in windowDates }
        val previousById = previousImported.associateBy { it.id }

        val removed = previousImported.count { it.id !in freshIds }
        val added = freshInWindow.count { it.id !in previousById }
        val updated = freshInWindow.count { f -> previousById[f.id]?.let { it != f } == true }

        // An imported id can also exist outside the window (record moved to an older day): drop it.
        val kept = existing.filterNot { e ->
            e.isImported && (e.dateKey in windowDates || e.id in freshIds)
        }
        val merged = (kept + freshInWindow).sortedByDescending { it.loggedAtEpochMs }
        return Result(merged, added, updated, removed)
    }

}
