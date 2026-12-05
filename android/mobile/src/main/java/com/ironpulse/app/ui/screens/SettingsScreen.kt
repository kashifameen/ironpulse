package com.ironpulse.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironpulse.app.IronPulseViewModel
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary

@Composable
fun SettingsScreen(vm: IronPulseViewModel) {
    val settings by vm.settings.collectAsState()
    val connectedWatch by vm.connectedWatch.collectAsState()
    val syncMessage by vm.syncMessage.collectAsState()

    var serverUrl by remember(settings.serverUrl) { mutableStateOf(settings.serverUrl) }
    var email by remember(settings.userEmail) { mutableStateOf(settings.userEmail) }
    var username by remember(settings.username) { mutableStateOf(settings.username) }
    var password by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Settings & Sync", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)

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
                            ?: "No paired watch detected (install wear APK on watch)",
                        color = if (connectedWatch != null) EmeraldPr else TextMuted,
                        fontSize = 12.sp,
                    )
                }
                OutlinedButton(onClick = { vm.refreshConnectedWatch() }) {
                    Text("Refresh")
                }
            }
        }

        // Units & Rest Alerts
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Workout Preferences", color = TextPrimary, fontWeight = FontWeight.Bold)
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Rest-Up Sound Alert", color = TextPrimary)
                    Switch(
                        checked = settings.soundAlertsEnabled,
                        onCheckedChange = { on -> vm.updateSettings { it.copy(soundAlertsEnabled = on) } },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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
                    label = { Text("Username (for register)") },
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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
                    Text("Sync Workouts to Server Now", fontWeight = FontWeight.Bold)
                }
                syncMessage?.let {
                    Text(it, color = ElectricBlue, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(80.dp))
    }
}
