package com.ironpulse.wear

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.ironpulse.shared.WatchBiometricsSnapshot
import com.ironpulse.shared.WearCompleteSetCommand
import com.ironpulse.shared.WearProtocol
import com.ironpulse.shared.WearRoutineSummary
import com.ironpulse.shared.WearRoutines
import com.ironpulse.shared.WearRoutinesPayload
import com.ironpulse.shared.WearWorkoutSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

/** Progress of a "start this routine on the phone" tap. */
internal sealed interface RoutineStartState {
    data object Idle : RoutineStartState
    data class Starting(val routineId: String, val name: String) : RoutineStartState
    data class Failed(val message: String) : RoutineStartState
}

class MainActivity : ComponentActivity(), DataClient.OnDataChangedListener, SensorEventListener {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val snapshotFlow = MutableStateFlow(WearWorkoutSnapshot())
    private val routinesFlow = MutableStateFlow(WearRoutinesPayload())
    private val routineStartFlow = MutableStateFlow<RoutineStartState>(RoutineStartState.Idle)

    @Volatile
    private var inFront = false
    private val heartRateFlow = MutableStateFlow<Int?>(null)
    private val stepsTodayFlow = MutableStateFlow<Int?>(null)
    val liveHrFlow: StateFlow<Int?> get() = heartRateFlow
    private var lastRestAlertTrigger = 0L

    private var sensorManager: SensorManager? = null
    private var heartRateSensor: Sensor? = null
    private var stepCounterSensor: Sensor? = null
    private var stepDetectorSensor: Sensor? = null
    private lateinit var stepTracker: WatchStepTracker

    // Telemetry push throttle state
    private var lastPushMs = 0L
    private var lastPushSteps = -1
    private var lastPushHr = -1

    private val sensorPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        // Gracefully degrade: register whichever sensors we are now permitted to read.
        registerSensors()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        stepTracker = WatchStepTracker(applicationContext)
        heartRateSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_HEART_RATE)
        stepCounterSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        stepDetectorSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        stepsTodayFlow.value = stepTracker.lastStepsToday
        heartRateFlow.value = stepTracker.lastHeartRateBpm
        WatchRoutineCache.load(this)?.let { routinesFlow.value = it }
        runCatching {
            sensorPermissions.launch(
                arrayOf(
                    Manifest.permission.BODY_SENSORS,
                    Manifest.permission.ACTIVITY_RECOGNITION,
                )
            )
        }

        setContent {
            val snap by snapshotFlow.collectAsState()
            val hr by liveHrFlow.collectAsState()
            val steps by stepsTodayFlow.collectAsState()
            val routines by routinesFlow.collectAsState()
            val routineStart by routineStartFlow.collectAsState()

            DisposableEffect(snap.isActive) {
                if (snap.isActive) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }

            MaterialTheme {
                WearWorkoutApp(
                    snapshot = snap,
                    heartRate = hr,
                    stepsToday = steps,
                    routines = routines,
                    routineStart = routineStart,
                    onStartRoutine = { routine -> startRoutineOnPhone(routine) },
                    onDismissStartError = {
                        if (routineStartFlow.value is RoutineStartState.Failed) {
                            routineStartFlow.value = RoutineStartState.Idle
                        }
                    },
                    onSyncMetrics = {
                        pushTelemetry(force = true)
                        vibrateShort()
                    },
                    onCompleteSet = { weight, reps, setId ->
                        sendToPhone(
                            WearProtocol.MSG_COMPLETE_SET,
                            json.encodeToString(WearCompleteSetCommand(weight, reps, setId)),
                        )
                        vibrateShort()
                    },
                    onAdjustRest = { delta ->
                        sendToPhone(WearProtocol.MSG_ADJUST_REST, delta.toString())
                    },
                    onSkipRest = {
                        sendToPhone(WearProtocol.MSG_SKIP_REST, "1")
                    },
                    onNextExercise = {
                        sendToPhone(WearProtocol.MSG_NEXT_EXERCISE, "1")
                        vibrateShort()
                    },
                    onFinishWorkout = {
                        sendToPhone(WearProtocol.MSG_FINISH_WORKOUT, "1")
                        vibrateRestDone()
                    },
                    onStandaloneRestDone = { vibrateRestDone() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        inFront = true
        runCatching { Wearable.getDataClient(this).addListener(this) }
        loadRoutines()
        registerSensors()
    }

    override fun onPause() {
        super.onPause()
        inFront = false
        runCatching { Wearable.getDataClient(this).removeListener(this) }
        sensorManager?.unregisterListener(this)
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun registerSensors() {
        val sm = sensorManager ?: return
        if (hasPermission(Manifest.permission.BODY_SENSORS)) {
            heartRateSensor?.let { sensor ->
                runCatching { sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL) }
            }
        }
        if (hasPermission(Manifest.permission.ACTIVITY_RECOGNITION)) {
            val counter = stepCounterSensor
            if (counter != null) {
                runCatching { sm.registerListener(this, counter, SensorManager.SENSOR_DELAY_NORMAL) }
            } else {
                stepDetectorSensor?.let { sensor ->
                    runCatching { sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL) }
                }
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val e = event ?: return
        runCatching {
            when (e.sensor?.type) {
                Sensor.TYPE_HEART_RATE -> {
                    val bpm = e.values.firstOrNull()?.toInt() ?: return
                    if (bpm in 40..220) {
                        heartRateFlow.value = bpm
                        stepTracker.saveHeartRate(bpm)
                        if (snapshotFlow.value.isActive) {
                            sendToPhone(WearProtocol.MSG_HEART_RATE, bpm.toString())
                        }
                        pushTelemetry(force = false)
                    }
                }
                Sensor.TYPE_STEP_COUNTER -> {
                    val raw = e.values.firstOrNull() ?: return
                    stepsTodayFlow.value = stepTracker.onStepCounter(raw)
                    pushTelemetry(force = false)
                }
                Sensor.TYPE_STEP_DETECTOR -> {
                    stepsTodayFlow.value = stepTracker.onStepDetected(1)
                    pushTelemetry(force = false)
                }
            }
        }
    }

    /**
     * Pushes HR + steps to the phone (MessageClient + DataClient). Throttled to ~10s, >=25 steps
     * or >=3 bpm change unless [force]d (manual "Sync Metrics" chip).
     */
    private fun pushTelemetry(force: Boolean) {
        val hr = heartRateFlow.value
        val steps = stepsTodayFlow.value
        val now = System.currentTimeMillis()
        if (!force) {
            if (hr == null && steps == null) return
            val timeDue = now - lastPushMs >= 10_000L
            val stepsDue = steps != null && (lastPushSteps < 0 || steps - lastPushSteps >= 25)
            val hrDue = hr != null && (lastPushHr < 0 || kotlin.math.abs(hr - lastPushHr) >= 3)
            if (!(timeDue || stepsDue || hrDue)) return
        }
        lastPushMs = now
        if (steps != null) lastPushSteps = steps
        if (hr != null) lastPushHr = hr

        val snapshot = WatchBiometricsSnapshot(
            dateStr = LocalDate.now().toString(),
            deviceName = Build.MODEL,
            heartRateBpm = hr,
            stepsToday = steps,
            activeCaloriesEst = WatchStepTracker.estimateActiveCalories(steps),
            syncedAtEpochMs = now,
        )
        val appContext = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { pushWatchSnapshot(appContext, snapshot) }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED &&
                event.dataItem.uri.path == WearProtocol.PATH_ROUTINES
            ) {
                runCatching {
                    DataMapItem.fromDataItem(event.dataItem).dataMap.getString(WearProtocol.KEY_PAYLOAD)
                        ?.let { WearRoutines.decode(it) }
                        ?.let { showRoutines(it) }
                }
                continue
            }
            if (event.type == DataEvent.TYPE_CHANGED &&
                event.dataItem.uri.path == WearProtocol.PATH_WORKOUT_SNAPSHOT
            ) {
                val payload = DataMapItem.fromDataItem(event.dataItem)
                    .dataMap.getString(WearProtocol.KEY_PAYLOAD) ?: continue
                runCatching {
                    val snap = json.decodeFromString<WearWorkoutSnapshot>(payload)
                    snapshotFlow.value = snap
                    if (snap.isActive) routineStartFlow.value = RoutineStartState.Idle
                    if (snap.restFinishedTrigger > lastRestAlertTrigger && snap.restFinishedTrigger > 0L) {
                        lastRestAlertTrigger = snap.restFinishedTrigger
                        vibrateRestDone()
                    }
                }
            }
        }
    }

    private fun showRoutines(payload: WearRoutinesPayload) {
        if (payload == routinesFlow.value) return
        routinesFlow.value = payload
        WatchRoutineCache.save(applicationContext, payload)
    }

    /**
     * The routine list is a DataItem the phone wrote earlier; change events only fire while this
     * screen is open, so the stored copy is read every time the app comes to the front.
     */
    private fun loadRoutines() {
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                val uri = Uri.Builder()
                    .scheme(PutDataRequest.WEAR_URI_SCHEME)
                    .path(WearProtocol.PATH_ROUTINES)
                    .build()
                val buffer = Wearable.getDataClient(this@MainActivity).getDataItems(uri).await()
                try {
                    buffer.firstNotNullOfOrNull { item ->
                        DataMapItem.fromDataItem(item).dataMap.getString(WearProtocol.KEY_PAYLOAD)
                            ?.let { WearRoutines.decode(it) }
                    }?.let { showRoutines(it) }
                } finally {
                    buffer.release()
                }
            }
        }
    }

    /**
     * Asks the phone to start [routine]. The phone answers by publishing the live workout, which
     * switches this screen over; no reachable phone or no answer ends in a short error instead.
     */
    private fun startRoutineOnPhone(routine: WearRoutineSummary) {
        if (routineStartFlow.value is RoutineStartState.Starting) return
        val attempt = RoutineStartState.Starting(routine.routineId, routine.name)
        routineStartFlow.value = attempt
        vibrateShort()
        lifecycleScope.launch(Dispatchers.IO) {
            val delivered = withTimeoutOrNull(START_SEND_TIMEOUT_MS) {
                runCatching {
                    val nodes = Wearable.getNodeClient(this@MainActivity).connectedNodes.await()
                    val bytes = routine.routineId.encodeToByteArray()
                    nodes.count { node ->
                        runCatching {
                            Wearable.getMessageClient(this@MainActivity)
                                .sendMessage(node.id, WearProtocol.MSG_START_ROUTINE, bytes).await()
                        }.isSuccess
                    } > 0
                }.getOrDefault(false)
            } ?: false
            if (!delivered) {
                routineStartFlow.compareAndSet(attempt, RoutineStartState.Failed("Phone not reachable"))
                return@launch
            }
            delay(START_REPLY_TIMEOUT_MS)
            // Replies are only seen while this screen is in front, so silence proves nothing otherwise.
            val result = if (inFront && !snapshotFlow.value.isActive) {
                RoutineStartState.Failed("No reply from phone")
            } else {
                RoutineStartState.Idle
            }
            routineStartFlow.compareAndSet(attempt, result)
        }
    }

    private fun sendToPhone(path: String, message: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                val nodes = Wearable.getNodeClient(this@MainActivity).connectedNodes.await()
                val bytes = message.encodeToByteArray()
                nodes.forEach { node ->
                    Wearable.getMessageClient(this@MainActivity).sendMessage(node.id, path, bytes).await()
                }
            }
        }
    }

    private fun vibrateShort() = vibratePattern(longArrayOf(0, 70))
    private fun vibrateRestDone() = vibratePattern(longArrayOf(0, 300, 120, 300, 120, 450))

    private fun vibratePattern(pattern: LongArray) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            }
        }
    }

    private companion object {
        const val START_SEND_TIMEOUT_MS = 4_000L
        const val START_REPLY_TIMEOUT_MS = 10_000L
    }
}

@Composable
private fun WearWorkoutApp(
    snapshot: WearWorkoutSnapshot,
    heartRate: Int?,
    stepsToday: Int?,
    routines: WearRoutinesPayload,
    routineStart: RoutineStartState,
    onStartRoutine: (WearRoutineSummary) -> Unit,
    onDismissStartError: () -> Unit,
    onSyncMetrics: () -> Unit,
    onCompleteSet: (Double, Int, String) -> Unit,
    onAdjustRest: (Int) -> Unit,
    onSkipRest: () -> Unit,
    onNextExercise: () -> Unit,
    onFinishWorkout: () -> Unit,
    onStandaloneRestDone: () -> Unit,
) {
    val bg = Color(0xFF0B0F17)
    val blue = Color(0xFF3B82F6)
    val cyan = Color(0xFF06B6D4)
    val green = Color(0xFF10B981)
    val amber = Color(0xFFF59E0B)
    val coral = Color(0xFFEF4444)

    // Standalone quick rest timer when phone isn't in an active workout
    var soloRestRem by remember { mutableIntStateOf(0) }
    var soloRestTotal by remember { mutableIntStateOf(0) }
    var showStatsView by remember { mutableStateOf(false) }

    LaunchedEffect(soloRestRem) {
        if (soloRestRem > 0) {
            delay(1000)
            val next = soloRestRem - 1
            soloRestRem = next
            if (next == 0) onStandaloneRestDone()
        }
    }

    val todayKey = WearRoutines.dayKeyOf()
    val shownRoutines = remember(routines, todayKey) { WearRoutines.forDay(routines, todayKey) }
    val routineListState = rememberScalingLazyListState()
    val showRoutineList = !snapshot.isActive && soloRestRem == 0 &&
        routineStart !is RoutineStartState.Starting && shownRoutines.routines.isNotEmpty()

    Scaffold(
        timeText = { TimeText() },
        positionIndicator = {
            if (showRoutineList) PositionIndicator(scalingLazyListState = routineListState)
        },
        modifier = Modifier.fillMaxSize().background(bg),
    ) {
        // Standalone watch rest countdown
        if (!snapshot.isActive && soloRestRem > 0) {
            val progress = if (soloRestTotal > 0) soloRestRem.toFloat() / soloRestTotal else 0f
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = progress,
                    modifier = Modifier.fillMaxSize().padding(6.dp),
                    indicatorColor = cyan,
                    trackColor = Color(0xFF1E293B),
                    strokeWidth = 6.dp,
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("SOLO REST", color = cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "%d:%02d".format(soloRestRem / 60, soloRestRem % 60),
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { soloRestRem += 15; soloRestTotal = maxOf(soloRestTotal, soloRestRem) },
                            modifier = Modifier.size(40.dp),
                            colors = ButtonDefaults.secondaryButtonColors(),
                        ) { Text("+15", fontSize = 10.sp) }
                        Button(
                            onClick = { soloRestRem = 0 },
                            modifier = Modifier.size(40.dp),
                            colors = ButtonDefaults.primaryButtonColors(backgroundColor = coral),
                        ) { Text("Stop", fontSize = 10.sp) }
                    }
                }
            }
            return@Scaffold
        }

        // Idle: routines to start on the phone (when a plan is synced) + Standalone Quick Rest Launcher
        if (!snapshot.isActive) {
            if (routineStart is RoutineStartState.Starting) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        indicatorColor = blue,
                        trackColor = Color(0xFF1E293B),
                        strokeWidth = 3.dp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Starting on phone…", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(
                        routineStart.name,
                        color = cyan,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                return@Scaffold
            }

            val startError = (routineStart as? RoutineStartState.Failed)?.message
            LaunchedEffect(startError) {
                if (startError != null) {
                    delay(5_000)
                    onDismissStartError()
                }
            }

            if (showRoutineList) {
                ScalingLazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = routineListState,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item { IdleHeader(snapshot, heartRate, stepsToday) }
                    item {
                        Text(
                            text = startError ?: "START ON PHONE",
                            color = if (startError != null) coral else Color.LightGray,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    items(shownRoutines.routines) { routine ->
                        val isToday = routine.routineId == shownRoutines.todayRoutineId
                        Chip(
                            onClick = { onStartRoutine(routine) },
                            label = {
                                Text(
                                    routine.name,
                                    color = if (isToday) Color.Black else Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            secondaryLabel = {
                                Text(
                                    routineSubtitle(routine, isToday),
                                    color = if (isToday) Color(0xFF0B0F17) else Color.LightGray,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            colors = if (isToday) {
                                ChipDefaults.primaryChipColors(backgroundColor = green)
                            } else {
                                ChipDefaults.secondaryChipColors()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item { SyncMetricsChip(onSyncMetrics) }
                    item {
                        QuickRestButtons { sec -> soloRestRem = sec; soloRestTotal = sec }
                    }
                }
                return@Scaffold
            }

            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IdleHeader(snapshot, heartRate, stepsToday)
                SyncMetricsChip(onSyncMetrics)
                QuickRestButtons { sec -> soloRestRem = sec; soloRestTotal = sec }
            }
            return@Scaffold
        }

        // Synced Rest Timer Screen
        if (snapshot.restRemainingSeconds > 0) {
            val progress = if (snapshot.restTotalSeconds > 0) {
                snapshot.restRemainingSeconds.toFloat() / snapshot.restTotalSeconds.toFloat()
            } else 0f
            val mins = snapshot.restRemainingSeconds / 60
            val secs = snapshot.restRemainingSeconds % 60

            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = progress,
                    modifier = Modifier.fillMaxSize().padding(6.dp),
                    indicatorColor = blue,
                    trackColor = Color(0xFF1E293B),
                    strokeWidth = 6.dp,
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(18.dp),
                ) {
                    Text("REST", color = cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "%d:%02d".format(mins, secs),
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        snapshot.currentExerciseName,
                        color = Color.LightGray,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = { onAdjustRest(-15) },
                            modifier = Modifier.size(38.dp),
                            colors = ButtonDefaults.secondaryButtonColors(),
                        ) { Text("-15", fontSize = 10.sp) }
                        Button(
                            onClick = { onAdjustRest(15) },
                            modifier = Modifier.size(38.dp),
                            colors = ButtonDefaults.secondaryButtonColors(),
                        ) { Text("+15", fontSize = 10.sp) }
                        Button(
                            onClick = onSkipRest,
                            modifier = Modifier.size(38.dp),
                            colors = ButtonDefaults.primaryButtonColors(backgroundColor = blue),
                        ) { Text("Skip", fontSize = 10.sp) }
                    }
                }
            }
            return@Scaffold
        }

        // Workout Stats & Controls View (tap header to toggle!)
        if (showStatsView) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    snapshot.workoutName,
                    color = blue,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val m = snapshot.elapsedSeconds / 60
                    val s = snapshot.elapsedSeconds % 60
                    Text("%d:%02d • %d sets".format(m, s, snapshot.completedSetsCount), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("${snapshot.totalVolume.toInt()} ${snapshot.weightUnit}" + (heartRate?.let { " • ♥ $it" } ?: ""), color = cyan, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { showStatsView = false },
                        colors = ButtonDefaults.secondaryButtonColors(),
                        modifier = Modifier.height(34.dp),
                    ) { Text("Back", fontSize = 11.sp) }
                    Button(
                        onClick = {
                            onNextExercise()
                            showStatsView = false
                        },
                        colors = ButtonDefaults.primaryButtonColors(backgroundColor = blue),
                        modifier = Modifier.height(34.dp),
                    ) { Text("Next Ex", fontSize = 11.sp) }
                }
                // Two-tap confirm: a stray wrist tap must not end the session.
                var armFinish by remember { mutableStateOf(false) }
                LaunchedEffect(armFinish) {
                    if (armFinish) {
                        kotlinx.coroutines.delay(3_000)
                        armFinish = false
                    }
                }
                Chip(
                    onClick = {
                        if (!armFinish) {
                            armFinish = true
                        } else {
                            armFinish = false
                            onFinishWorkout()
                            showStatsView = false
                        }
                    },
                    label = { Text(if (armFinish) "Tap again to finish" else "Finish Workout", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                    colors = ChipDefaults.primaryChipColors(backgroundColor = coral),
                    modifier = Modifier.fillMaxWidth().height(34.dp),
                )
            }
            return@Scaffold
        }

        // Live Set Logging Screen with Prev & Overload Target Hint
        var weight by remember(snapshot.currentExerciseName, snapshot.currentSetNumber, snapshot.targetWeight) {
            mutableDoubleStateOf(snapshot.targetWeight)
        }
        var reps by remember(snapshot.currentExerciseName, snapshot.currentSetNumber, snapshot.targetReps) {
            mutableIntStateOf(snapshot.targetReps)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clickable { showStatsView = true },
            ) {
                Text(
                    text = snapshot.currentExerciseName,
                    color = blue,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Set ${snapshot.currentSetNumber}/${snapshot.totalSetsForExercise}" +
                        (heartRate?.let { " • ♥ $it" } ?: "") + " ▸",
                    color = Color.LightGray,
                    fontSize = 10.sp,
                )
                val hintLine = listOfNotNull(
                    snapshot.prevHint.takeIf { it.isNotBlank() },
                    snapshot.overloadBadge.takeIf { it.isNotBlank() },
                ).joinToString(" • ")
                if (hintLine.isNotBlank()) {
                    Text(
                        text = hintLine,
                        color = amber,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Weight & Reps steppers
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val wDisp = if (weight % 1.0 == 0.0) weight.toInt().toString() else "%.1f".format(java.util.Locale.ROOT, weight)
                val weightStep = if (snapshot.weightUnit.equals("lb", ignoreCase = true)) 5.0 else 2.5
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$wDisp ${snapshot.weightUnit}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(
                            onClick = { weight = (weight - weightStep).coerceAtLeast(0.0) },
                            modifier = Modifier.size(28.dp),
                            colors = ButtonDefaults.secondaryButtonColors(),
                        ) { Text("-", fontSize = 12.sp) }
                        Button(
                            onClick = { weight += weightStep },
                            modifier = Modifier.size(28.dp),
                            colors = ButtonDefaults.secondaryButtonColors(),
                        ) { Text("+", fontSize = 12.sp) }
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$reps reps", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(
                            onClick = { reps = (reps - 1).coerceAtLeast(1) },
                            modifier = Modifier.size(28.dp),
                            colors = ButtonDefaults.secondaryButtonColors(),
                        ) { Text("-", fontSize = 12.sp) }
                        Button(
                            onClick = { reps += 1 },
                            modifier = Modifier.size(28.dp),
                            colors = ButtonDefaults.secondaryButtonColors(),
                        ) { Text("+", fontSize = 12.sp) }
                    }
                }
            }

            Chip(
                onClick = { onCompleteSet(weight, reps, snapshot.currentSetId) },
                label = {
                    Text(
                        "Complete Set",
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                },
                colors = ChipDefaults.primaryChipColors(backgroundColor = green),
                modifier = Modifier.fillMaxWidth().height(36.dp),
            )
        }
    }
}

@Composable
private fun IdleHeader(snapshot: WearWorkoutSnapshot, heartRate: Int?, stepsToday: Int?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("IRONPULSE", color = Color(0xFF3B82F6), fontSize = 14.sp, fontWeight = FontWeight.Black)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MetricPill(
                text = "👟 " + (stepsToday?.toString() ?: "--"),
                color = Color(0xFF10B981),
            )
            MetricPill(
                text = "♥ " + (heartRate?.let { "$it" } ?: "--"),
                color = Color(0xFFEF4444),
            )
        }
        val fbReady = snapshot.fitbitReadinessScore
        val fbRhr = snapshot.fitbitRestingHr
        if (fbReady != null) {
            Text(
                text = "Fitbit Ready $fbReady/100" + (fbRhr?.let { " • RHR $it" } ?: ""),
                color = Color(0xFF10B981),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun SyncMetricsChip(onSyncMetrics: () -> Unit) {
    Chip(
        onClick = onSyncMetrics,
        label = {
            Text(
                "Sync Metrics → Phone",
                color = Color.Black,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        colors = ChipDefaults.primaryChipColors(backgroundColor = Color(0xFF06B6D4)),
        modifier = Modifier.fillMaxWidth().height(32.dp),
    )
}

@Composable
private fun QuickRestButtons(onStartRest: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(60, 90, 120).forEach { sec ->
            Button(
                onClick = { onStartRest(sec) },
                modifier = Modifier.size(42.dp),
                colors = ButtonDefaults.secondaryButtonColors(),
            ) { Text("${sec}s", fontSize = 10.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun MetricPill(text: String, color: Color) {
    Text(
        text = text,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF1E293B))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}
