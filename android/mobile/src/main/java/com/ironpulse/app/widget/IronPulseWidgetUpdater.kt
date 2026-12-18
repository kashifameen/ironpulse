package com.ironpulse.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context

sealed class PinWidgetResult {
    data object Requested : PinWidgetResult()
    data object UnsupportedLauncher : PinWidgetResult()
    data class Error(val message: String) : PinWidgetResult()
}

/**
 * Central coordinator for refreshing IronPulse home-screen AppWidgets and requesting
 * 1-tap pinning from the in-app Widgets & Reminders Studio.
 */
object IronPulseWidgetUpdater {

    fun refreshAll(context: Context) {
        val appContext = context.applicationContext ?: context
        refreshWaterWidgets(appContext)
        refreshMacrosWidgets(appContext)
        refreshHabitsWidgets(appContext)
        refreshBiometricsWidgets(appContext)
        refreshQuickLogWidgets(appContext)
        refreshTrainingWidgets(appContext)
    }

    fun refreshTrainingWidgets(context: Context) {
        val appContext = context.applicationContext ?: context
        runCatching { TrainingWidgetProvider.updateAllWidgets(appContext) }
    }

    fun refreshQuickLogWidgets(context: Context) {
        val appContext = context.applicationContext ?: context
        runCatching { QuickLogWidgetProvider.updateAllWidgets(appContext) }
    }

    fun refreshWaterWidgets(context: Context) {
        val appContext = context.applicationContext ?: context
        runCatching { WaterWidgetProvider.updateAllWidgets(appContext) }
    }

    fun refreshMacrosWidgets(context: Context) {
        val appContext = context.applicationContext ?: context
        runCatching { MacrosWorkoutWidgetProvider.updateAllWidgets(appContext) }
    }

    fun refreshHabitsWidgets(context: Context) {
        val appContext = context.applicationContext ?: context
        runCatching { HabitsWidgetProvider.updateAllWidgets(appContext) }
    }

    fun refreshBiometricsWidgets(context: Context) {
        val appContext = context.applicationContext ?: context
        runCatching { BiometricsWidgetProvider.updateAllWidgets(appContext) }
    }

    fun isPinSupported(context: Context): Boolean = runCatching {
        val appContext = context.applicationContext ?: context
        AppWidgetManager.getInstance(appContext).isRequestPinAppWidgetSupported
    }.getOrDefault(false)

    fun requestPinWidget(
        context: Context,
        providerClass: Class<out AppWidgetProvider>,
    ): PinWidgetResult = runCatching {
        val appContext = context.applicationContext ?: context
        val manager = AppWidgetManager.getInstance(appContext)
        if (!manager.isRequestPinAppWidgetSupported) {
            return@runCatching PinWidgetResult.UnsupportedLauncher
        }
        val component = ComponentName(appContext, providerClass)
        val accepted = manager.requestPinAppWidget(component, null, null)
        if (accepted) PinWidgetResult.Requested else PinWidgetResult.UnsupportedLauncher
    }.getOrElse { err ->
        PinWidgetResult.Error(err.message ?: "Unable to pin widget")
    }

    fun pinnedCount(
        context: Context,
        providerClass: Class<out AppWidgetProvider>,
    ): Int = runCatching {
        val appContext = context.applicationContext ?: context
        val manager = AppWidgetManager.getInstance(appContext)
        manager.getAppWidgetIds(ComponentName(appContext, providerClass))?.size ?: 0
    }.getOrDefault(0)
}
