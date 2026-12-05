package com.ironpulse.wear

import android.Manifest
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.ironpulse.shared.WearCompleteSetCommand
import com.ironpulse.shared.WearProtocol
import com.ironpulse.shared.WearWorkoutSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class MainActivity : ComponentActivity(), DataClient.OnDataChangedListener, SensorEventListener {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val snapshotFlow = MutableStateFlow(WearWorkoutSnapshot())
    private val heartRateFlow = MutableStateFlow<Int?>(null)
    private var lastRestAlertTrigger = 0L

    private var sensorManager: SensorManager? = null
    private var heartRateSensor: Sensor? = null

    private val sensorPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) registerHeartRateSensor()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        heartRateSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_HEART_RATE)
        sensorPermission.launch(Manifest.permission.BODY_SENSORS)

        setContent {
            val snap by snapshotFlow.collectAsState()
            val hr by heartRateFlow.collectAsState()

            MaterialTheme {
                WearWorkoutApp(
                    snapshot = snap,
                    heartRate = hr,
                    onCompleteSet = { weight, reps ->
                        sendToPhone(
                            WearProtocol.MSG_COMPLETE_SET,
                            json.encodeToString(WearCompleteSetCommand(weight, reps)),
                        )
                        vibrateShort()
                    },
                    onAdjustRest = { delta ->
                        sendToPhone(WearProtocol.MSG_ADJUST_REST, delta.toString())
                    },
                    onSkipRest = {
                        sendToPhone(WearProtocol.MSG_SKIP_REST, "1")
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Wearable.getDataClient(this).addListener(this)
        registerHeartRateSensor()
    }

    override fun onPause() {
        super.onPause()
        Wearable.getDataClient(this).removeListener(this)
        sensorManager?.unregisterListener(this)
    }

    private fun registerHeartRateSensor() {
        heartRateSensor?.let { sensor ->
            runCatching {
                sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_HEART_RATE) {
            val bpm = event.values.firstOrNull()?.toInt() ?: return
            if (bpm in 40..220) {
                heartRateFlow.value = bpm
                if (snapshotFlow.value.isActive) {
                    sendToPhone(WearProtocol.MSG_HEART_RATE, bpm.toString())
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED &&
                event.dataItem.uri.path == WearProtocol.PATH_WORKOUT_SNAPSHOT
            ) {
                val payload = DataMapItem.fromDataItem(event.dataItem)
                    .dataMap.getString(WearProtocol.KEY_PAYLOAD) ?: continue
                runCatching {
                    val snap = json.decodeFromString<WearWorkoutSnapshot>(payload)
                    snapshotFlow.value = snap
                    if (snap.restFinishedTrigger > lastRestAlertTrigger && snap.restFinishedTrigger > 0L) {
                        lastRestAlertTrigger = snap.restFinishedTrigger
                        vibrateRestDone()
                    }
                }
            }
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

    private fun vibrateShort() {
        vibratePattern(longArrayOf(0, 80))
    }

    private fun vibrateRestDone() {
        vibratePattern(longArrayOf(0, 300, 120, 300, 120, 450))
    }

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
}

@Composable
private fun WearWorkoutApp(
    snapshot: WearWorkoutSnapshot,
    heartRate: Int?,
    onCompleteSet: (Double, Int) -> Unit,
    onAdjustRest: (Int) -> Unit,
    onSkipRest: () -> Unit,
) {
    val bg = Color(0xFF0E1117)
    val blue = Color(0xFF3B82F6)
    val green = Color(0xFF10B981)
    val coral = Color(0xFFEF4444)

    Scaffold(
        timeText = { TimeText() },
        modifier = Modifier.fillMaxSize().background(bg),
    ) {
        if (!snapshot.isActive) {
            Column(
                modifier = Modifier.fillMaxSize().padding(18.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("IronPulse", color = blue, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Start a workout on your phone to sync live sets, rest timer & HR.",
                    color = Color.LightGray,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
                heartRate?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("♥ $it bpm", color = coral, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            return@Scaffold
        }

        // Rest Timer Screen when resting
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
                    trackColor = Color(0xFF21262D),
                    strokeWidth = 6.dp,
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(16.dp),
                ) {
                    Text("REST", color = Color.Gray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "%d:%02d".format(mins, secs),
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onAdjustRest(15) },
                            modifier = Modifier.size(44.dp),
                            colors = ButtonDefaults.secondaryButtonColors(),
                        ) { Text("+15", fontSize = 11.sp) }
                        Button(
                            onClick = onSkipRest,
                            modifier = Modifier.size(44.dp),
                            colors = ButtonDefaults.primaryButtonColors(backgroundColor = blue),
                        ) { Text("Skip", fontSize = 11.sp) }
                    }
                }
            }
            return@Scaffold
        }

        // Live Set Logging Screen
        var weight by remember(snapshot.currentExerciseName, snapshot.currentSetNumber) {
            mutableDoubleStateOf(snapshot.targetWeight)
        }
        var reps by remember(snapshot.currentExerciseName, snapshot.currentSetNumber) {
            mutableIntStateOf(snapshot.targetReps)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
                        (heartRate?.let { " • ♥ $it" } ?: ""),
                    color = Color.LightGray,
                    fontSize = 11.sp,
                )
            }

            // Weight & Reps quick steppers
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${weight.toInt()} ${snapshot.weightUnit}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(
                            onClick = { weight = (weight - 2.5).coerceAtLeast(0.0) },
                            modifier = Modifier.size(28.dp),
                            colors = ButtonDefaults.secondaryButtonColors(),
                        ) { Text("-", fontSize = 12.sp) }
                        Button(
                            onClick = { weight += 2.5 },
                            modifier = Modifier.size(28.dp),
                            colors = ButtonDefaults.secondaryButtonColors(),
                        ) { Text("+", fontSize = 12.sp) }
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$reps reps", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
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
                onClick = { onCompleteSet(weight, reps) },
                label = {
                    Text(
                        "Complete Set",
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                },
                colors = ChipDefaults.primaryChipColors(backgroundColor = green),
                modifier = Modifier.fillMaxWidth().height(40.dp),
            )
        }
    }
}
