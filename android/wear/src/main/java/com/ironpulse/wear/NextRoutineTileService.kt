package com.ironpulse.wear

import android.content.Context
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.ironpulse.shared.WearRoutineSummary
import com.ironpulse.shared.WearRoutines
import com.ironpulse.shared.WearRoutinesPayload
import java.time.LocalDate
import java.time.ZoneId

/**
 * Last routine list received from the phone, kept on the watch so the tile (and the first frame
 * of the app) can show it without waiting for the Data Layer.
 */
internal object WatchRoutineCache {
    private const val PREFS = "ironpulse_routines"
    private const val KEY_PAYLOAD = "payload"

    fun save(context: Context, payload: WearRoutinesPayload) {
        val appContext = context.applicationContext
        runCatching {
            appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_PAYLOAD, WearRoutines.encode(payload)).apply()
            TileService.getUpdater(appContext).requestUpdate(NextRoutineTileService::class.java)
        }
    }

    fun load(context: Context): WearRoutinesPayload? = runCatching {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PAYLOAD, null)?.let { WearRoutines.decode(it) }
    }.getOrNull()
}

internal fun routineSubtitle(routine: WearRoutineSummary, isToday: Boolean): String {
    val day = if (isToday) "TODAY" else routine.dayOfWeek.uppercase()
    val count = "${routine.exerciseCount} " + if (routine.exerciseCount == 1) "exercise" else "exercises"
    return if (day.isBlank()) count else "$day • $count"
}

/** Title and subtitle of the tile for the routine list as it stands on [dayKey]. */
internal fun nextRoutineTileText(
    payload: WearRoutinesPayload?,
    dayKey: String = WearRoutines.dayKeyOf(),
): Pair<String, String> {
    val shown = payload?.let { WearRoutines.forDay(it, dayKey) }
    val next = shown?.routines?.firstOrNull()
        ?: return "No plan yet" to "Open IronPulse on your phone"
    return "Next: ${next.name}" to routineSubtitle(next, isToday = next.routineId == shown.todayRoutineId)
}

/** "Next: <routine>" tile; tapping it opens the watch app, where the routine can be started. */
class NextRoutineTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val payload = WatchRoutineCache.load(this)
        // Two entries, split at midnight, so "today" follows the calendar without the tile being re-asked.
        val today = LocalDate.now()
        val tomorrow = today.plusDays(1)
        val zone = ZoneId.systemDefault()
        val midnight = tomorrow.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayAfter = tomorrow.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val timeline = TimelineBuilders.Timeline.Builder()
            .addTimelineEntry(entry(payload, today, today.atStartOfDay(zone).toInstant().toEpochMilli(), midnight))
            .addTimelineEntry(entry(payload, tomorrow, midnight, dayAfter))
            .build()
        return immediate(
            TileBuilders.Tile.Builder()
                .setResourcesVersion(RESOURCES_VERSION)
                .setFreshnessIntervalMillis(FRESHNESS_MS)
                .setTileTimeline(timeline)
                .build()
        )
    }

    private fun entry(
        payload: WearRoutinesPayload?,
        day: LocalDate,
        startMs: Long,
        endMs: Long,
    ): TimelineBuilders.TimelineEntry {
        val (title, subtitle) = nextRoutineTileText(payload, WearRoutines.dayKeyOf(day))
        return TimelineBuilders.TimelineEntry.Builder()
            .setLayout(LayoutElementBuilders.Layout.Builder().setRoot(layout(title, subtitle)).build())
            .setValidity(
                TimelineBuilders.TimeInterval.Builder().setStartMillis(startMs).setEndMillis(endMs).build()
            )
            .build()
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> =
        immediate(ResourceBuilders.Resources.Builder().setVersion(RESOURCES_VERSION).build())

    private fun layout(title: String, subtitle: String): LayoutElementBuilders.LayoutElement {
        val openApp = ModifiersBuilders.Clickable.Builder()
            .setId("open_app")
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(packageName)
                            .setClassName(MainActivity::class.java.name)
                            .build()
                    )
                    .build()
            )
            .build()
        return LayoutElementBuilders.Box.Builder()
            .setWidth(DimensionBuilders.expand())
            .setHeight(DimensionBuilders.expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(openApp)
                    .setPadding(ModifiersBuilders.Padding.Builder().setAll(DimensionBuilders.dp(22f)).build())
                    .build()
            )
            .addContent(
                LayoutElementBuilders.Column.Builder()
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .addContent(text("IRONPULSE", 12f, 0xFF3B82F6.toInt(), bold = true, maxLines = 1))
                    .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(DimensionBuilders.dp(6f)).build())
                    .addContent(text(title, 18f, 0xFFFFFFFF.toInt(), bold = true, maxLines = 2))
                    .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(DimensionBuilders.dp(4f)).build())
                    .addContent(text(subtitle, 12f, 0xFFD1D5DB.toInt(), bold = false, maxLines = 2))
                    .build()
            )
            .build()
    }

    private fun text(value: String, sizeSp: Float, color: Int, bold: Boolean, maxLines: Int) =
        LayoutElementBuilders.Text.Builder()
            .setText(value)
            .setMaxLines(maxLines)
            .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END)
            .setMultilineAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
            .setFontStyle(
                LayoutElementBuilders.FontStyle.Builder()
                    .setSize(DimensionBuilders.sp(sizeSp))
                    .setWeight(
                        if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL
                    )
                    .setColor(ColorBuilders.argb(color))
                    .build()
            )
            .build()

    private fun <T> immediate(value: T): ListenableFuture<T> =
        CallbackToFutureAdapter.getFuture { completer ->
            completer.set(value)
            "immediate"
        }

    private companion object {
        const val RESOURCES_VERSION = "1"
        const val FRESHNESS_MS = 4 * 60 * 60 * 1000L
    }
}
