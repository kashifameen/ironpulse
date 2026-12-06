package com.ironpulse.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ironpulse.app.data.AppUpdateInfo
import com.ironpulse.app.data.AppUpdateState
import com.ironpulse.app.data.AppUpdater
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.BgDark
import com.ironpulse.app.ui.theme.BorderSubtle
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.HeroBlueGradient
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary

@Composable
fun AppUpdateDialog(
    state: AppUpdateState,
    installedVersion: String,
    installedCode: Long,
    certPrefix: String,
    onCheckAgain: () -> Unit,
    onDownloadAndInstall: (AppUpdateInfo) -> Unit,
    onInstallNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isPermanentKey = certPrefix.equals(AppUpdater.EXPECTED_PERMANENT_CERT_PREFIX, ignoreCase = true)

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(SurfaceDark)
                .border(1.dp, CyanAccent.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(22.dp))
                    Text("In-App Updater", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextMuted)
                }
            }

            // Installed Version & Signing Key Badge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(BgDark)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                    .padding(10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Installed: v$installedVersion (Build $installedCode)",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isPermanentKey) {
                            "Signing Key: $certPrefix… ✓ Permanent (seamless in-place updates)"
                        } else {
                            "Signing Key: $certPrefix… (debug/local build)"
                        },
                        color = if (isPermanentKey) EmeraldPr else AmberSecondary,
                        fontSize = 11.sp,
                    )
                }
            }

            when (state) {
                is AppUpdateState.Idle, is AppUpdateState.Checking -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = CyanAccent)
                        Text("Checking GitHub Releases for a newer version...", color = TextPrimary, fontSize = 13.sp)
                    }
                }

                is AppUpdateState.UpToDate -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(EmeraldPr.copy(alpha = 0.14f))
                            .border(1.dp, EmeraldPr.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldPr, modifier = Modifier.size(24.dp))
                        Column {
                            Text("You're on the latest version!", color = EmeraldPr, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            Text("IronPulse v${state.currentVersion} is up to date.", color = TextPrimary, fontSize = 12.sp)
                        }
                    }
                    OutlinedButton(onClick = onCheckAgain, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Check Again")
                    }
                }

                is AppUpdateState.Available -> {
                    val info = state.info
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(HeroBlueGradient)
                            .padding(12.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("NEW RELEASE READY", color = CyanAccent, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            Text(info.releaseTitle, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                            if (info.apkSizeBytes > 0L) {
                                Text(
                                    "Size: ${AppUpdater.formatBytesMb(info.apkSizeBytes)} • Installs directly in-place",
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                    if (info.releaseNotes.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 170.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(BgDark)
                                .verticalScroll(rememberScrollState())
                                .padding(10.dp),
                        ) {
                            Text(
                                text = info.releaseNotes.replace("**", ""),
                                color = TextMuted,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                    Button(
                        onClick = { onDownloadAndInstall(info) },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, tint = Color.Black)
                        Spacer(Modifier.width(6.dp))
                        Text("Download & Install ${info.tagName}", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                    }
                }

                is AppUpdateState.Downloading -> {
                    val pct = (state.progressFraction * 100f).toInt()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Downloading ${state.info.tagName}… $pct%",
                            color = CyanAccent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        LinearProgressIndicator(
                            progress = { state.progressFraction },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = EmeraldPr,
                            trackColor = SurfaceElevated,
                        )
                        val sizeLine = if (state.totalBytes > 0L) {
                            "${AppUpdater.formatBytesMb(state.bytesDownloaded)} / ${AppUpdater.formatBytesMb(state.totalBytes)}"
                        } else {
                            "${AppUpdater.formatBytesMb(state.bytesDownloaded)} downloaded"
                        }
                        Text(sizeLine, color = TextMuted, fontSize = 11.sp)
                    }
                }

                is AppUpdateState.ReadyToInstall -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "${state.info.tagName} Downloaded & Verified!",
                            color = EmeraldPr,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        if (state.needsUnknownSourcesPermission) {
                            Text(
                                text = "One-time setup: Toggle \"Allow from this source\" for IronPulse in Android Settings, then come back and tap Install Update Now.",
                                color = AmberSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        } else {
                            Text(
                                text = "Tap below to open Android's 1-tap Update prompt — your workouts, PRs, barcode vault & settings stay untouched.",
                                color = TextMuted,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        }
                        Button(
                            onClick = onInstallNow,
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = Color.Black)
                            Spacer(Modifier.width(6.dp))
                            Text("Install Update Now", color = Color.Black, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }

                is AppUpdateState.Error -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(state.message, color = CoralPrimary, fontSize = 12.sp, lineHeight = 17.sp)
                        OutlinedButton(onClick = onCheckAgain, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry Check")
                        }
                    }
                }
            }
        }
    }
}
