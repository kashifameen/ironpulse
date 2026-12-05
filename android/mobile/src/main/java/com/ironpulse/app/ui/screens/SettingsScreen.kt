package com.ironpulse.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.PurpleAccent
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    vm: IronPulseViewModel,
    onClose: (() -> Unit)? = null,
) {
    val settings by vm.settings.collectAsState()
    val connectedWatch by vm.connectedWatch.collectAsState()
    val syncMessage by vm.syncMessage.collectAsState()
    val fitbitStatus by vm.fitbitStatus.collectAsState()
    val fitbitSnapshot by vm.fitbitSnapshot.collectAsState()

    var serverUrl by remember(settings.serverUrl) { mutableStateOf(settings.serverUrl) }
    var fitbitMcpUrl by remember(settings.fitbitMcpUrl) { mutableStateOf(settings.fitbitMcpUrl) }
    var fitbitMcpToken by remember(settings.fitbitMcpToken) { mutableStateOf(settings.fitbitMcpToken) }
    var email by remember(settings.userEmail) { mutableStateOf(settings.userEmail) }
    var username by remember(settings.username) { mutableStateOf(settings.username) }
    var ageText by remember(settings.userAge) { mutableStateOf(settings.userAge?.toString().orEmpty()) }
    var heightText by remember(settings.userHeightCm) { mutableStateOf(settings.userHeightCm?.toString().orEmpty()) }
    var password by remember { mutableStateOf("") }
    var goalWeightText by remember(settings.goalBodyWeight) {
        mutableStateOf(settings.goalBodyWeight?.let { ProgressiveOverloadEngine.formatWeight(it) } ?: "")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Settings & Sync", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            if (onClose != null) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextPrimary)
                }
            }
        }

        // Athlete Profile Card (Name, Age, Height, Goal & Re-run Setup)
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, CyanAccent.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Athlete Profile & Macro Baseline", color = CyanAccent, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                OutlinedTextField(
                    value = username,
                    onValueChange = {
                        username = it
                        vm.updateSettings { s -> s.copy(username = it) }
                    },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = ageText,
                        onValueChange = { txt ->
                            val clean = txt.filter { it.isDigit() }.take(3)
                            ageText = clean
                            vm.updateSettings { s -> s.copy(userAge = clean.toIntOrNull()) }
                        },
                        label = { Text("Age") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { txt ->
                            val clean = txt.filter { it.isDigit() }.take(3)
                            heightText = clean
                            vm.updateSettings { s -> s.copy(userHeightCm = clean.toIntOrNull()) }
                        },
                        label = { Text("Height (cm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                Text("Primary Fitness Goal", color = TextMuted, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "muscle_building" to "💪 Build Muscle",
                        "strength" to "🏋️ Strength",
                        "fat_loss" to "🔥 Fat Loss",
                        "athletic" to "⚡ Athletic",
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = settings.fitnessGoal == key,
                            onClick = { vm.updateSettings { it.copy(fitnessGoal = key) } },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        onClose?.invoke()
                        vm.resetOnboarding()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Re-run Welcome Profile & Goal Setup", color = PurpleAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Daily Motivation Notification Scheduler
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Daily Gym Motivation Reminder", color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            "Smart daily notification tailored to today's split & your streak",
                            color = TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                    Switch(
                        checked = settings.dailyMotivationEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(dailyMotivationEnabled = on) } },
                    )
                }

                if (settings.dailyMotivationEnabled) {
                    val formattedTime = "%02d:%02d".format(settings.motivationHour, settings.motivationMinute)
                    Text("Reminder Time: $formattedTime", color = CyanAccent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "06:30" to (6 to 30),
                            "07:30" to (7 to 30),
                            "12:00" to (12 to 0),
                            "17:30" to (17 to 30),
                            "19:00" to (19 to 0),
                        ).forEach { (label, hm) ->
                            FilterChip(
                                selected = settings.motivationHour == hm.first && settings.motivationMinute == hm.second,
                                onClick = {
                                    vm.updateSettings { it.copy(motivationHour = hm.first, motivationMinute = hm.second) }
                                },
                                label = { Text(label, fontSize = 11.sp) },
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val nextH = (settings.motivationHour + 23) % 24
                                vm.updateSettings { it.copy(motivationHour = nextH) }
                            },
                        ) { Text("-1 Hr") }
                        OutlinedButton(
                            onClick = {
                                val nextH = (settings.motivationHour + 1) % 24
                                vm.updateSettings { it.copy(motivationHour = nextH) }
                            },
                        ) { Text("+1 Hr") }
                        OutlinedButton(
                            onClick = { vm.sendTestMotivationNow() },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.NotificationsActive, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Test Now", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Wear OS Companion Status
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Wear OS Companion", color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text(
                        text = connectedWatch?.let { "Connected: $it" }
                            ?: "No paired watch detected (install IronPulse Watch APK)",
                        color = if (connectedWatch != null) EmeraldPr else TextMuted,
                        fontSize = 12.sp,
                    )
                }
                OutlinedButton(onClick = { vm.refreshConnectedWatch() }) {
                    Text("Refresh")
                }
            }
        }

        // Fitbit Air via MCP (Google Health Fitbit MCP)
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Fitbit Air (via MCP)", color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (fitbitSnapshot != null) {
                                "Synced: ${fitbitSnapshot?.deviceName} • Readiness ${fitbitSnapshot?.readinessScore ?: "—"}/100"
                            } else "Connect google-health-fitbit-mcp for Sleep, HRV, RHR, Steps & Weight",
                            color = if (fitbitSnapshot != null) EmeraldPr else TextMuted,
                            fontSize = 12.sp,
                        )
                    }
                    Switch(
                        checked = settings.fitbitMcpEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(fitbitMcpEnabled = on) } },
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "Docker Sidecar" to "http://fitbit-mcp:3000/mcp",
                        "VPS MCP" to "http://192.255.232.91:3005/mcp",
                        "Proxmox MCP" to "http://192.168.1.111:3005/mcp",
                    ).forEach { (label, url) ->
                        FilterChip(
                            selected = fitbitMcpUrl == url,
                            onClick = {
                                fitbitMcpUrl = url
                                vm.updateSettings { it.copy(fitbitMcpUrl = url) }
                            },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }

                OutlinedTextField(
                    value = fitbitMcpUrl,
                    onValueChange = {
                        fitbitMcpUrl = it
                        vm.updateSettings { s -> s.copy(fitbitMcpUrl = it) }
                    },
                    label = { Text("Fitbit Air MCP Server URL (/mcp)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = fitbitMcpToken,
                    onValueChange = {
                        fitbitMcpToken = it
                        vm.updateSettings { s -> s.copy(fitbitMcpToken = it) }
                    },
                    label = { Text("MCP Bearer Token (optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { vm.testFitbitMcpConnection() },
                        modifier = Modifier.weight(1f),
                    ) { Text("Test MCP") }
                    Button(
                        onClick = { vm.syncFitbitAirNow() },
                        modifier = Modifier.weight(1f),
                    ) { Text("Sync Fitbit Air", fontWeight = FontWeight.Bold) }
                }

                fitbitStatus?.let {
                    Text(it, color = CyanAccent, fontSize = 12.sp)
                }

                Text(
                    "IronPulse also exposes its own MCP server at ${settings.serverUrl.trimEnd('/')}/mcp for Claude, Cursor & Antigravity.",
                    color = TextMuted,
                    fontSize = 11.sp,
                )
            }
        }

        // Workout & Goal Preferences
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Workout & Goal Preferences", color = TextPrimary, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.weightUnit == "kg",
                        onClick = { vm.updateSettings { it.copy(weightUnit = "kg") } },
                        label = { Text("Kilograms (kg)") },
                    )
                    FilterChip(
                        selected = settings.weightUnit == "lb",
                        onClick = { vm.updateSettings { it.copy(weightUnit = "lb") } },
                        label = { Text("Pounds (lb)") },
                    )
                }

                Text("Weekly Workout Goal (${settings.weeklyWorkoutGoal} days/week)", color = TextMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 3, 4, 5, 6).forEach { d ->
                        FilterChip(
                            selected = settings.weeklyWorkoutGoal == d,
                            onClick = { vm.updateSettings { it.copy(weeklyWorkoutGoal = d) } },
                            label = { Text("${d}d") },
                        )
                    }
                }

                Text("Default Rest Timer", color = TextMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(60, 90, 120, 180).forEach { sec ->
                        FilterChip(
                            selected = settings.defaultRestSeconds == sec,
                            onClick = { vm.updateSettings { it.copy(defaultRestSeconds = sec) } },
                            label = { Text("${sec}s") },
                        )
                    }
                }

                OutlinedTextField(
                    value = goalWeightText,
                    onValueChange = { txt ->
                        goalWeightText = txt
                        vm.updateSettings { it.copy(goalBodyWeight = txt.toDoubleOrNull()) }
                    },
                    label = { Text("Goal Bodyweight (${settings.weightUnit}, drawn on chart)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Keep Screen Awake in Workout", color = TextPrimary)
                    Switch(
                        checked = settings.keepScreenAwake,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(keepScreenAwake = on) } },
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Rest-Up Sound Alert", color = TextPrimary)
                    Switch(
                        checked = settings.soundAlertsEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(soundAlertsEnabled = on) } },
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Rest-Up Vibration Alert", color = TextPrimary)
                    Switch(
                        checked = settings.vibrationAlertsEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(vibrationAlertsEnabled = on) } },
                    )
                }
            }
        }

        // Self-Hosted Server Sync (VPS / Proxmox)
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Self-Hosted Server (VPS / Proxmox)", color = TextPrimary, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "VPS HTTPS" to "https://ironpulse.kashjelly.vip",
                        "VPS IP" to "http://192.255.232.91:8000",
                        "Proxmox" to "http://192.168.1.111:8000",
                    ).forEach { (label, url) ->
                        FilterChip(
                            selected = serverUrl == url,
                            onClick = {
                                serverUrl = url
                                vm.updateSettings { s -> s.copy(serverUrl = url) }
                            },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = {
                        serverUrl = it
                        vm.updateSettings { s -> s.copy(serverUrl = it) }
                    },
                    label = { Text("Server URL") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-Sync After Workouts", color = TextPrimary)
                    Switch(
                        checked = settings.autoSyncEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(autoSyncEnabled = on) } },
                    )
                }
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username (shown on Home greeting)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { vm.authenticateServer(email, password, username, isRegister = true) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Register") }
                    Button(
                        onClick = { vm.authenticateServer(email, password, username, isRegister = false) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Sign In") }
                }
                Button(
                    onClick = { vm.syncNow() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Sync Workouts & Body Metrics Now", fontWeight = FontWeight.Bold)
                }
                syncMessage?.let {
                    Text(it, color = ElectricBlue, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}
