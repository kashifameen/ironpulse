package com.ironpulse.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.ironpulse.app.R
import com.ironpulse.app.data.HealthConnectSyncManager
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.app.data.QuickLog
import com.ironpulse.app.data.StoreChange
import com.ironpulse.app.data.StoreSyncBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Quick Log widget: favourite foods and usual meals, each logged with one tap. The last tap can
 * be undone from the widget for a few minutes, because home-screen taps are easy to make by accident.
 */
class QuickLogWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext ?: context
        val views = buildRemoteViews(appContext)
        for (id in appWidgetIds) runCatching { appWidgetManager.updateAppWidget(id, views) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val appContext = context.applicationContext ?: context
        when (intent.action) {
            ACTION_QUICK_LOG -> {
                val kind = intent.getStringExtra(EXTRA_KIND).orEmpty()
                val key = intent.getStringExtra(EXTRA_KEY).orEmpty()
                logItem(appContext, kind, key)
            }
            ACTION_UNDO -> undoLast(appContext)
        }
    }

    companion object {
        const val ACTION_QUICK_LOG = "com.ironpulse.widget.ACTION_QUICK_LOG"
        const val ACTION_UNDO = "com.ironpulse.widget.ACTION_QUICK_LOG_UNDO"
        const val EXTRA_KIND = "com.ironpulse.widget.EXTRA_QUICK_KIND"
        const val EXTRA_KEY = "com.ironpulse.widget.EXTRA_QUICK_KEY"

        private const val PREFS = "ironpulse_quick_log"
        private const val KEY_LAST_IDS = "last_ids"
        private const val KEY_LAST_NAME = "last_name"
        private const val KEY_LAST_AT = "last_at"
        internal const val UNDO_WINDOW_MS = 10 * 60 * 1000L

        private const val RC_OPEN = 1400
        private const val RC_UNDO = 1401
        private const val RC_ROW_BASE = 1410

        private val ROW_IDS = intArrayOf(R.id.quick_row_1, R.id.quick_row_2, R.id.quick_row_3, R.id.quick_row_4)
        private val TITLE_IDS = intArrayOf(R.id.quick_title_1, R.id.quick_title_2, R.id.quick_title_3, R.id.quick_title_4)
        private val DETAIL_IDS = intArrayOf(R.id.quick_detail_1, R.id.quick_detail_2, R.id.quick_detail_3, R.id.quick_detail_4)

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Logs the tapped item to today. Returns how many diary entries were added. */
        fun logItem(context: Context, kind: String, key: String, nowMs: Long = System.currentTimeMillis()): Int {
            val store = LocalStore(context)
            val entries = QuickLog.entriesFor(kind, key, store.loadFavoriteFoods(), store.loadCustomMeals())
            if (entries.isEmpty()) {
                updateAllWidgets(context)
                return 0
            }
            store.updateNutritionLogs { current -> entries + current }
            val name = if (entries.size == 1) entries.first().name else "${entries.size} foods"
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_LAST_IDS, entries.joinToString(",") { it.id })
                .putString(KEY_LAST_NAME, name)
                .putLong(KEY_LAST_AT, nowMs)
                .apply()
            StoreSyncBus.emit(StoreChange.NUTRITION)
            IronPulseWidgetUpdater.refreshMacrosWidgets(context)
            updateAllWidgets(context)
            if (store.loadSettings().writeFoodToHealthConnect) {
                scope.launch { HealthConnectSyncManager.writeNutritionEntries(context, entries) }
            }
            return entries.size
        }

        /** Removes what the last tap logged, if it was recent. Returns how many entries were removed. */
        fun undoLast(context: Context, nowMs: Long = System.currentTimeMillis()): Int {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val ids = prefs.getString(KEY_LAST_IDS, "").orEmpty().split(',').filter { it.isNotBlank() }.toSet()
            val recent = nowMs - prefs.getLong(KEY_LAST_AT, 0L) in 0..UNDO_WINDOW_MS
            prefs.edit().clear().apply()
            if (ids.isEmpty() || !recent) {
                updateAllWidgets(context)
                return 0
            }
            val store = LocalStore(context)
            var removed = 0
            store.updateNutritionLogs { current ->
                current.filterNot { it.id in ids }.also { removed = current.size - it.size }
            }
            StoreSyncBus.emit(StoreChange.NUTRITION)
            IronPulseWidgetUpdater.refreshMacrosWidgets(context)
            updateAllWidgets(context)
            if (removed > 0 && store.loadSettings().writeFoodToHealthConnect) {
                scope.launch { HealthConnectSyncManager.deleteNutritionEntries(context, ids.toList()) }
            }
            return removed
        }

        fun updateAllWidgets(context: Context) {
            val appContext = context.applicationContext ?: context
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(ComponentName(appContext, QuickLogWidgetProvider::class.java))
            if (ids == null || ids.isEmpty()) return
            val views = buildRemoteViews(appContext)
            for (id in ids) runCatching { manager.updateAppWidget(id, views) }
        }

        fun buildRemoteViews(context: Context, nowMs: Long = System.currentTimeMillis()): RemoteViews {
            val store = LocalStore(context)
            val items = QuickLog.items(store.loadFavoriteFoods(), store.loadCustomMeals(), limit = ROW_IDS.size)
            val today = NutritionEngine.summarizeDay(store.loadNutritionLogs(), LocalDate.now().toString())
            val views = RemoteViews(context.packageName, R.layout.widget_quick_log)

            views.setTextViewText(R.id.quick_today_text, "${today.calories} kcal · ${today.proteinGrams.toInt()}g P today")
            val openPi = IronPulseDeepLinks.createActivityPendingIntent(context, IronPulseDeepLinks.DEST_MEALS, RC_OPEN)
            views.setOnClickPendingIntent(R.id.quick_header, openPi)

            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val lastName = prefs.getString(KEY_LAST_NAME, "").orEmpty()
            val canUndo = lastName.isNotBlank() && nowMs - prefs.getLong(KEY_LAST_AT, 0L) in 0..UNDO_WINDOW_MS
            views.setViewVisibility(R.id.quick_undo, if (canUndo) View.VISIBLE else View.GONE)
            if (canUndo) {
                views.setTextViewText(R.id.quick_undo, "✓ Logged $lastName · tap to undo")
                val undo = Intent(context, QuickLogWidgetProvider::class.java).apply { action = ACTION_UNDO }
                views.setOnClickPendingIntent(
                    R.id.quick_undo,
                    PendingIntent.getBroadcast(
                        context, RC_UNDO, undo,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }

            views.setViewVisibility(R.id.quick_empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
            if (items.isEmpty()) views.setOnClickPendingIntent(R.id.quick_empty, openPi)

            for (i in ROW_IDS.indices) {
                val item = items.getOrNull(i)
                views.setViewVisibility(ROW_IDS[i], if (item == null) View.GONE else View.VISIBLE)
                if (item == null) continue
                views.setTextViewText(TITLE_IDS[i], item.title)
                views.setTextViewText(DETAIL_IDS[i], item.detail)
                val tap = Intent(context, QuickLogWidgetProvider::class.java).apply {
                    action = ACTION_QUICK_LOG
                    // A distinct data URI per row keeps the four PendingIntents from collapsing into one.
                    data = android.net.Uri.parse("ironpulse://quicklog/$i")
                    putExtra(EXTRA_KIND, item.kind)
                    putExtra(EXTRA_KEY, item.key)
                }
                views.setOnClickPendingIntent(
                    ROW_IDS[i],
                    PendingIntent.getBroadcast(
                        context, RC_ROW_BASE + i, tap,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
            return views
        }
    }
}
