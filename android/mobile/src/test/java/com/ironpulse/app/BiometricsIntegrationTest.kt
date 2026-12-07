package com.ironpulse.app

import android.app.Application
import com.ironpulse.app.data.BiometricsMergeEngine
import com.ironpulse.app.data.BiometricsSyncCoordinator
import com.ironpulse.app.data.HealthConnectAvailability
import com.ironpulse.app.data.HealthConnectSyncManager
import com.ironpulse.app.data.LocalStore
import com.ironpulse.app.data.StoreChange
import com.ironpulse.app.data.StoreSyncBus
import com.ironpulse.shared.AppSettings
import com.ironpulse.shared.FitbitAirSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BiometricsIntegrationTest {

    private lateinit var app: Application
    private var mockWebServer: MockWebServer? = null

    @Before
    fun setUp() {
        resetAndroidViewModelFactorySingleton()
        app = RuntimeEnvironment.getApplication()
        clearAppFiles()
    }

    @After
    fun tearDown() {
        runCatching { mockWebServer?.shutdown() }
        mockWebServer = null
        clearAppFiles()
        resetAndroidViewModelFactorySingleton()
    }

    private fun resetAndroidViewModelFactorySingleton() {
        runCatching {
            val field = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory::class.java
                .getDeclaredField("_instance")
            field.isAccessible = true
            field.set(null, null)
        }
    }

    private fun clearAppFiles() {
        app.filesDir?.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun startServer(dispatcher: Dispatcher): MockWebServer {
        val server = MockWebServer()
        server.dispatcher = dispatcher
        server.start()
        mockWebServer = server
        return server
    }

    @Test
    fun localStore_directFitbitMcpSync_parsesPlainJson_andWorksWithoutBackendAuth() = runBlocking {
        val today = LocalDate.now().toString()
        val seenMethods = CopyOnWriteArrayList<String>()
        val toolCallSessionHeader = AtomicReference<String?>()
        val toolCallAuthHeader = AtomicReference<String?>()

        val server = startServer(object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                return when {
                    body.contains("\"method\":\"initialize\"") -> {
                        seenMethods.add("initialize")
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setHeader("Mcp-Session-Id", "mcp-session-42")
                            .setBody(
                                """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-03-26","serverInfo":{"name":"fitbit-mcp"}}}"""
                            )
                    }
                    body.contains("\"method\":\"notifications/initialized\"") -> {
                        seenMethods.add("notifications/initialized")
                        MockResponse().setResponseCode(202)
                    }
                    body.contains("\"method\":\"tools/call\"") && body.contains("google_health_daily_summary") -> {
                        seenMethods.add("tools/call")
                        toolCallSessionHeader.set(request.getHeader("Mcp-Session-Id"))
                        toolCallAuthHeader.set(request.getHeader("Authorization"))
                        val payloadText = """{"date":"$today","device_name":"Fitbit Air","steps":11420,"active_zone_minutes":42,"calories_burned":2480,"resting_heart_rate":56,"hrv_ms":68.5,"sleep_hours":7.8,"sleep_score":86,"spo2_pct":97.4,"weight_kg":79.6,"readiness_score":88}"""
                        val escaped = payloadText.replace("\"", "\\\"")
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """{"jsonrpc":"2.0","id":2,"result":{"content":[{"type":"text","text":"$escaped"}]}}"""
                            )
                    }
                    else -> MockResponse().setResponseCode(404).setBody("Unexpected request: $body")
                }
            }
        })

        val store = LocalStore(app)
        val settings = AppSettings(
            authToken = "",
            serverUrl = "",
            fitbitMcpEnabled = true,
            fitbitMcpUrl = server.url("/mcp").toString(),
            fitbitMcpToken = "mcp-secret-token",
            fitbitPairedDevice = "Fitbit Air",
        )

        val result = withTimeout(10_000L) { store.syncFitbitAirViaMcp(settings) }
        assertTrue("Expected direct MCP sync success, got: ${result.exceptionOrNull()}", result.isSuccess)

        val snap = result.getOrThrow()
        assertEquals(today, snap.dateStr)
        assertEquals("Fitbit Air", snap.deviceName)
        assertEquals(11_420, snap.steps)
        assertEquals(42, snap.activeZoneMinutes)
        assertEquals(2_480, snap.caloriesBurned)
        assertEquals(56, snap.restingHeartRate)
        assertEquals(68.5, snap.hrvMs!!, 0.01)
        assertEquals(7.8, snap.sleepHours!!, 0.01)
        assertEquals(86, snap.sleepScore)
        assertEquals(97.4, snap.spo2Pct!!, 0.01)
        assertEquals(79.6, snap.weightKg!!, 0.01)
        assertNotNull(snap.readinessScore)
        assertTrue(snap.readinessScore!! in 80..100)
        assertTrue(snap.mcpSyncedAtEpochMs > 0L)

        // Verify MCP handshake order and headers
        assertEquals(listOf("initialize", "notifications/initialized", "tools/call"), seenMethods)
        assertEquals("mcp-session-42", toolCallSessionHeader.get())
        assertEquals("Bearer mcp-secret-token", toolCallAuthHeader.get())

        // Verify persistence to fitbit_air_latest.json and biometric_history.json
        assertTrue(File(app.filesDir, "fitbit_air_latest.json").exists())
        assertTrue(File(app.filesDir, "biometric_history.json").exists())
        assertEquals(snap, store.loadFitbitSnapshot())
        val history = store.loadBiometricHistory()
        assertEquals(1, history.size)
        assertEquals(snap, history[0])

        // Also confirm testFitbitMcpConnection works directly without backend auth
        val testConn = withTimeout(10_000L) { store.testFitbitMcpConnection(settings) }
        assertTrue(testConn.isSuccess)
    }

    @Test
    fun localStore_directFitbitMcpSync_parsesSseDataEvent_andHandlesJsonNullAndHttp500() = runBlocking {
        val today = LocalDate.now().toString()
        val mode = AtomicReference("sse")

        val server = startServer(object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                return when (mode.get()) {
                    "sse" -> when {
                        body.contains("\"method\":\"initialize\"") -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "text/event-stream")
                            .setHeader("Mcp-Session-Id", "sse-sess-1")
                            .setBody(
                                "event: message\n" +
                                    """data: {"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-03-26"}}""" +
                                    "\n\n"
                            )
                        body.contains("\"method\":\"notifications/initialized\"") ->
                            MockResponse().setResponseCode(202)
                        body.contains("\"method\":\"tools/call\"") -> {
                            val ssePayload = buildString {
                                append("event: message\n")
                                append("""data: {"jsonrpc":"2.0","method":"notifications/progress","params":{"progress":1}}""")
                                append("\n\n")
                                append("event: message\n")
                                append(
                                    """data: {"jsonrpc":"2.0","id":2,"result":{"structuredContent":{"date":"$today","device_name":null,"source_label":null,"steps":8750,"resting_heart_rate":60,"hrv_ms":null,"sleep_hours":7.2,"sleep_score":null,"spo2_pct":null,"weight_kg":null,"calories_burned":2100}}}"""
                                )
                                append("\n\n")
                            }
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "text/event-stream")
                                .setBody(ssePayload)
                        }
                        else -> MockResponse().setResponseCode(404)
                    }
                    "http500_tool" -> when {
                        body.contains("\"method\":\"initialize\"") -> MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody("""{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-03-26"}}""")
                        body.contains("\"method\":\"notifications/initialized\"") ->
                            MockResponse().setResponseCode(202)
                        else -> MockResponse().setResponseCode(500).setBody("Internal Server Error")
                    }
                    "http500_init" -> MockResponse().setResponseCode(500).setBody("MCP Down")
                    else -> MockResponse().setResponseCode(500)
                }
            }
        })

        val store = LocalStore(app)
        val settings = AppSettings(
            authToken = "",
            serverUrl = "",
            fitbitMcpEnabled = true,
            fitbitMcpUrl = server.url("/mcp").toString(),
            fitbitPairedDevice = "Fitbit Air",
        )

        // 1. SSE event stream with JSON null fields parses cleanly with zero literal "null" strings
        val sseResult = withTimeout(10_000L) { store.syncFitbitAirViaMcp(settings) }
        assertTrue("Expected SSE sync success, got: ${sseResult.exceptionOrNull()}", sseResult.isSuccess)
        val snap = sseResult.getOrThrow()
        assertEquals(today, snap.dateStr)
        assertEquals("Fitbit Air", snap.deviceName)
        assertEquals("Fitbit Air (MCP)", snap.sourceLabel)
        assertFalse(snap.deviceName.equals("null", ignoreCase = true))
        assertFalse(snap.sourceLabel.equals("null", ignoreCase = true))
        assertEquals(8_750, snap.steps)
        assertEquals(60, snap.restingHeartRate)
        assertEquals(7.2, snap.sleepHours!!, 0.01)
        assertEquals(2_100, snap.caloriesBurned)
        assertNull(snap.hrvMs)
        assertNull(snap.sleepScore)
        assertNull(snap.spo2Pct)
        assertNull(snap.weightKg)
        assertNotNull(snap.readinessScore)

        // 2. HTTP 500 on tools/call returns Result.failure cleanly without throwing
        mode.set("http500_tool")
        val failTool = withTimeout(10_000L) { store.syncFitbitAirViaMcp(settings) }
        assertTrue(failTool.isFailure)
        assertTrue(failTool.exceptionOrNull()?.message?.contains("500") == true)

        // 3. HTTP 500 on initialize also returns Result.failure cleanly without throwing
        mode.set("http500_init")
        val failInit = withTimeout(10_000L) { store.syncFitbitAirViaMcp(settings) }
        assertTrue(failInit.isFailure)
        assertTrue(failInit.exceptionOrNull()?.message?.contains("500") == true)
    }

    @Test
    fun localStore_saveBiometricSnapshotAtomic_mergesSameDay_andCaps30DayHistory() {
        val store = LocalStore(app)
        val today = LocalDate.now()
        val todayStr = today.toString()

        // 1. Same-day Watch snapshot followed by Health Connect snapshot merges into one entry
        val watchSnap = FitbitAirSnapshot(
            dateStr = todayStr,
            deviceName = "Pixel Watch 3",
            steps = 6_400,
            liveHeartRate = 78,
            activeCaloriesBurned = 310,
            watchDeviceName = "Pixel Watch 3",
            watchSteps = 6_400,
            watchHeartRate = 78,
            sourceLabel = BiometricsMergeEngine.SOURCE_WATCH,
            syncedAtEpochMs = 1_000L,
            watchSyncedAtEpochMs = 1_000L,
        )
        val (savedWatch, history1) = store.saveBiometricSnapshotAtomic(watchSnap)
        assertEquals(1, history1.size)
        assertEquals(6_400, savedWatch.steps)

        val hcSnap = FitbitAirSnapshot(
            dateStr = todayStr,
            deviceName = BiometricsMergeEngine.SOURCE_HEALTH_CONNECT,
            steps = 7_200,
            caloriesBurned = 2_250,
            activeCaloriesBurned = 290,
            restingHeartRate = 55,
            hrvMs = 64.0,
            sleepHours = 7.6,
            spo2Pct = 98.0,
            weightKg = 78.4,
            sourceLabel = BiometricsMergeEngine.SOURCE_HEALTH_CONNECT,
            syncedAtEpochMs = 2_000L,
            healthConnectSyncedAtEpochMs = 2_000L,
        )
        val (mergedToday, history2) = store.saveBiometricSnapshotAtomic(hcSnap)
        assertEquals(1, history2.size)
        assertEquals(todayStr, mergedToday.dateStr)
        assertEquals(7_200, mergedToday.steps)
        assertEquals(310, mergedToday.activeCaloriesBurned)
        assertEquals(2_250, mergedToday.caloriesBurned)
        assertEquals(78, mergedToday.liveHeartRate)
        assertEquals(55, mergedToday.restingHeartRate)
        assertEquals(64.0, mergedToday.hrvMs!!, 0.01)
        assertEquals(7.6, mergedToday.sleepHours!!, 0.01)
        assertEquals(98.0, mergedToday.spo2Pct!!, 0.01)
        assertEquals(78.4, mergedToday.weightKg!!, 0.01)
        assertEquals("Wear OS Watch + Health Connect", mergedToday.sourceLabel)
        assertEquals(mergedToday, store.loadFitbitSnapshot())
        assertEquals(listOf(mergedToday), store.loadBiometricHistory())

        // 2. Saving 35 distinct dates caps history at 30 entries sorted newest-first
        for (daysAgo in 1..34) {
            val d = today.minusDays(daysAgo.toLong()).toString()
            store.saveBiometricSnapshotAtomic(
                FitbitAirSnapshot(
                    dateStr = d,
                    steps = 5_000 + daysAgo * 100,
                    sourceLabel = "Fitbit Air (MCP)",
                    syncedAtEpochMs = 500L,
                )
            )
        }

        val capped = store.loadBiometricHistory()
        assertEquals(30, capped.size)
        val expectedDates = (0..29).map { today.minusDays(it.toLong()).toString() }
        assertEquals(expectedDates, capped.map { it.dateStr })

        // Backfilling older days must NOT overwrite today's fitbit_air_latest.json
        assertEquals(todayStr, store.loadFitbitSnapshot()?.dateStr)
        assertEquals(7_200, store.loadFitbitSnapshot()?.steps)
    }

    @Test
    fun localStore_atomicWaterAndReminders_roundTrip_andConcurrencySafe() {
        val store = LocalStore(app)
        val today = LocalDate.now()
        val todayStr = today.toString()

        // 1. Water atomic clamping & 30-day key pruning
        assertEquals(250, store.addWaterMlAtomic(250, todayStr).second)
        assertEquals(750, store.addWaterMlAtomic(500, todayStr).second)
        assertEquals(500, store.addWaterMlAtomic(-250, todayStr).second)
        assertEquals(0, store.addWaterMlAtomic(-1_000, todayStr).second)
        assertEquals(10_000, store.addWaterMlAtomic(15_000, todayStr).second)
        assertEquals(0, store.addWaterMlAtomic(-10_000, todayStr).second)

        for (daysAgo in 1..34) {
            store.addWaterMlAtomic(500, today.minusDays(daysAgo.toLong()).toString())
        }
        val prunedWater = store.loadSettings().dailyWaterMlByDate
        assertEquals(30, prunedWater.size)
        assertTrue(todayStr in prunedWater.keys)
        assertFalse(today.minusDays(34).toString() in prunedWater.keys)

        // 2. Multi-threaded concurrency safety across separate LocalStore instances (companion ioLock)
        store.updateSettingsAtomic { it.copy(dailyStepGoal = 10_000, dailyWaterMlByDate = emptyMap()) }
        val threads = 8
        val iterations = 10
        val pool = Executors.newFixedThreadPool(threads)
        val startGate = CountDownLatch(1)
        val doneGate = CountDownLatch(threads)
        val errors = CopyOnWriteArrayList<Throwable>()

        repeat(threads) {
            pool.execute {
                try {
                    startGate.await(5, TimeUnit.SECONDS)
                    val workerStore = LocalStore(app)
                    repeat(iterations) {
                        workerStore.addWaterMlAtomic(100, todayStr)
                        workerStore.updateSettingsAtomic { s -> s.copy(dailyStepGoal = s.dailyStepGoal + 50) }
                    }
                } catch (t: Throwable) {
                    errors.add(t)
                } finally {
                    doneGate.countDown()
                }
            }
        }
        startGate.countDown()
        assertTrue("Concurrent workers timed out", doneGate.await(15, TimeUnit.SECONDS))
        pool.shutdownNow()
        assertTrue("Unexpected concurrency errors: $errors", errors.isEmpty())

        val finalSettings = store.loadSettings()
        assertEquals(threads * iterations * 100, finalSettings.dailyWaterMlByDate[todayStr])
        assertEquals(10_000 + threads * iterations * 50, finalSettings.dailyStepGoal)

        // 3. Daily reminders starter seeding, toggle, idempotent markDone, and empty-list persistence
        val seeded = store.loadDailyReminders()
        assertEquals(5, seeded.size)
        assertTrue(seeded.any { it.id == "preset_water" })
        assertTrue(seeded.any { it.id == "preset_creatine" })

        val toggledOn = store.toggleReminderCompletionAtomic("preset_creatine", todayStr)
        assertTrue(toggledOn.first { it.id == "preset_creatine" }.isCompletedOn(todayStr))
        val toggledOff = store.toggleReminderCompletionAtomic("preset_creatine", todayStr)
        assertFalse(toggledOff.first { it.id == "preset_creatine" }.isCompletedOn(todayStr))

        val markedOnce = store.markReminderDoneAtomic("preset_water", todayStr)
        assertTrue(markedOnce.first { it.id == "preset_water" }.isCompletedOn(todayStr))
        val markedTwice = store.markReminderDoneAtomic("preset_water", todayStr)
        val waterReminder = markedTwice.first { it.id == "preset_water" }
        assertTrue(waterReminder.isCompletedOn(todayStr))
        assertEquals(1, waterReminder.completedDates.count { it == todayStr })

        // Deleting all reminders persists [] and never re-seeds starter defaults on reload
        store.saveDailyReminders(emptyList())
        val reminderFile = File(app.filesDir, "daily_reminders.json")
        assertTrue(reminderFile.exists())
        assertEquals("[]", reminderFile.readText().trim())
        assertTrue(store.loadDailyReminders().isEmpty())
    }

    @Test
    fun healthConnectSyncManager_andBiometricsSyncCoordinator_gracefulUnderRobolectric() = runBlocking {
        val today = LocalDate.now().toString()

        // 1. HealthConnectSyncManager degrades gracefully when Health Connect is absent under Robolectric
        val availability = HealthConnectSyncManager.checkAvailability(app)
        assertTrue(availability in HealthConnectAvailability.entries)
        assertFalse(HealthConnectSyncManager.hasCorePermissions(app))
        assertFalse(HealthConnectSyncManager.hasBackgroundPermission(app))
        val hcRead = withTimeout(10_000L) { HealthConnectSyncManager.readTodaySnapshot(app) }
        assertTrue(hcRead.isFailure)

        // 2. Mock direct Fitbit MCP server with mutable weight + steps for deduplication & update checks
        val mockWeightKg = AtomicReference(81.4)
        val mockSteps = AtomicReference(10_250)

        val server = startServer(object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                return when {
                    body.contains("\"method\":\"initialize\"") -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-03-26"}}""")
                    body.contains("\"method\":\"notifications/initialized\"") ->
                        MockResponse().setResponseCode(202)
                    body.contains("\"method\":\"tools/call\"") -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(
                            """{"jsonrpc":"2.0","id":2,"result":{"structuredContent":{"date":"$today","device_name":"Fitbit Air","steps":${mockSteps.get()},"resting_heart_rate":58,"hrv_ms":65.0,"sleep_hours":7.5,"spo2_pct":98.0,"weight_kg":${mockWeightKg.get()},"calories_burned":2350}}}"""
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        })

        val store = LocalStore(app)
        store.saveSettings(
            AppSettings(
                hasCompletedOnboarding = true,
                authToken = "",
                serverUrl = "",
                fitbitMcpEnabled = true,
                fitbitMcpUrl = server.url("/mcp").toString(),
                healthConnectEnabled = true, // forces graceful partial-failure alongside MCP success
                biometricsAutoSyncEnabled = false,
                weightUnit = "kg",
            )
        )

        val vm = IronPulseViewModel(app)
        ShadowLooper.idleMainLooper()
        assertNull(vm.fitbitSnapshot.value)
        assertTrue(vm.measurements.value.isEmpty())

        val busEvents = CopyOnWriteArrayList<StoreChange>()
        val collectorJob = launch(Dispatchers.Unconfined) {
            StoreSyncBus.changes.collect { busEvents.add(it) }
        }

        try {
            // Sync #1: MCP succeeds despite Health Connect unavailability, logs weight & emits StoreSyncBus
            val result1 = withTimeout(15_000L) {
                BiometricsSyncCoordinator.syncAll(app, triggerWatchPull = false)
            }
            assertTrue(BiometricsSyncCoordinator.SOURCE_MCP in result1.syncedSources)
            assertTrue(result1.errorMessages.any { it.contains("Health Connect") })
            assertNotNull(result1.snapshot)
            assertEquals(10_250, result1.snapshot!!.steps)
            assertEquals(81.4, result1.snapshot!!.weightKg!!, 0.01)
            assertTrue(StoreChange.BIOMETRICS in busEvents)
            assertTrue(StoreChange.MEASUREMENTS in busEvents)
            assertTrue(StoreChange.NUTRITION in busEvents)

            val measurementsAfter1 = store.loadMeasurements()
            assertEquals(1, measurementsAfter1.size)
            assertEquals("${BiometricsMergeEngine.AUTO_WEIGHT_ID_PREFIX}$today", measurementsAfter1[0].id)
            assertEquals(81.4, measurementsAfter1[0].bodyWeight!!, 0.01)

            // StoreSyncBus updates IronPulseViewModel once main looper processes pending dispatches
            ShadowLooper.idleMainLooper()
            assertEquals(10_250, vm.fitbitSnapshot.value?.steps)
            assertEquals(1, vm.measurements.value.size)
            assertEquals(81.4, vm.measurements.value[0].bodyWeight!!, 0.01)

            // Sync #2 with identical weight produces ZERO duplicate measurements
            val result2 = withTimeout(15_000L) {
                BiometricsSyncCoordinator.syncAll(app, triggerWatchPull = false)
            }
            assertTrue(BiometricsSyncCoordinator.SOURCE_MCP in result2.syncedSources)
            assertEquals(1, store.loadMeasurements().size)

            // Sync #3 with updated weight & higher steps updates auto-weight in-place (still 1 entry)
            mockWeightKg.set(81.8)
            mockSteps.set(11_600)
            val result3 = withTimeout(15_000L) {
                BiometricsSyncCoordinator.syncAll(app, triggerWatchPull = false)
            }
            assertEquals(11_600, result3.snapshot?.steps)
            val measurementsAfter3 = store.loadMeasurements()
            assertEquals(1, measurementsAfter3.size)
            assertEquals(81.8, measurementsAfter3[0].bodyWeight!!, 0.01)

            // Direct external disk write (without StoreSyncBus) is picked up synchronously by reloadExternalChanges()
            store.saveBiometricSnapshotAtomic(
                FitbitAirSnapshot(
                    dateStr = today,
                    steps = 12_400,
                    liveHeartRate = 77,
                    sourceLabel = BiometricsMergeEngine.SOURCE_WATCH,
                    syncedAtEpochMs = System.currentTimeMillis(),
                )
            )
            vm.reloadExternalChanges()
            assertEquals(12_400, vm.fitbitSnapshot.value?.steps)
            assertEquals(77, vm.fitbitSnapshot.value?.liveHeartRate)
            assertTrue(vm.biometricHistory.value.any { it.dateStr == today && it.steps == 12_400 })
            assertEquals(1, vm.measurements.value.size)
            assertEquals(81.8, vm.measurements.value[0].bodyWeight!!, 0.01)
        } finally {
            collectorJob.cancel()
        }
    }
}
