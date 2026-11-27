package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.AudioRouteState
import com.example.audio.MicLevelMonitor
import com.example.ui.components.AudioRouteBanner
import com.example.ui.components.StudioVuMeter
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SpotlightAmber
import kotlin.math.roundToInt

@Composable
fun StudioSettingsScreen(
    routeState: AudioRouteState,
    defaultOffsetMs: Int,
    customEndpointUrl: String,
    storageBytes: Long,
    onSelectInput: (Int) -> Unit,
    onRefreshRoutes: () -> Unit,
    onDefaultOffsetChange: (Int) -> Unit,
    onSaveCustomEndpoint: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val micMonitor = remember { MicLevelMonitor() }
    val micState by micMonitor.state.collectAsStateWithLifecycle()

    var testingMic by remember { mutableStateOf(false) }
    var endpointDraft by remember(customEndpointUrl) { mutableStateOf(customEndpointUrl) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            testingMic = true
            micMonitor.start(scope, routeState.selectedInput?.deviceInfo)
        }
    }

    DisposableEffect(Unit) {
        onDispose { micMonitor.stop() }
    }

    val storageMb = remember(storageBytes) { storageBytes / (1024.0 * 1024.0) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "rig_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Audio Rig & Diagnostics", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "Verify wired headphones, external microphone routing, and latency calibration.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefreshRoutes,
                    modifier = Modifier.testTag("refresh_audio_routes_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh audio hardware")
                }
            }
        }

        item(key = "route_banner") {
            AudioRouteBanner(routeState = routeState)
        }

        // Input microphone picker + live test meter
        item(key = "mic_selection_card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Preferred Microphone Input", style = MaterialTheme.typography.titleMedium)

                    if (routeState.availableInputs.isEmpty()) {
                        Text(
                            text = "No audio input devices reported yet. Connect your wired headset or USB microphone and tap Refresh.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        routeState.availableInputs.forEach { opt ->
                            val selected = opt.id == routeState.selectedInput?.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectInput(opt.id)
                                        if (testingMic) {
                                            micMonitor.start(scope, opt.deviceInfo)
                                        }
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (selected) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(opt.label, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = if (opt.isExternal) "External microphone (recommended)" else "Phone internal mic",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    StudioVuMeter(
                        levelNormalized = micState.levelNormalized,
                        dbFs = micState.levelDbFs,
                        isClipping = micState.isClipping
                    )

                    OutlinedButton(
                        onClick = {
                            if (testingMic) {
                                testingMic = false
                                micMonitor.stop()
                            } else if (hasMicPermission) {
                                testingMic = true
                                micMonitor.start(scope, routeState.selectedInput?.deviceInfo)
                            } else {
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("test_mic_level_button")
                    ) {
                        Icon(Icons.Default.Mic, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (testingMic) "Stop Mic Check" else "Run Live Mic Check")
                    }
                }
            }
        }

        // Default vocal latency offset calibration
        item(key = "latency_calibration") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Default Vocal Sync Offset", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${if (defaultOffsetMs > 0) "+" else ""}$defaultOffsetMs ms",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = SpotlightAmber
                        )
                    }
                    Text(
                        text = "Applied automatically to new recordings so your wired headphones or Bluetooth route stays aligned from the start. Always adjustable per take in Mix Studio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = defaultOffsetMs.toFloat(),
                        onValueChange = { onDefaultOffsetChange((it / 5f).roundToInt() * 5) },
                        valueRange = -500f..500f,
                        modifier = Modifier.testTag("default_offset_slider")
                    )
                }
            }
        }

        // Extraction engine & feasibility disclosure
        item(key = "separation_architecture") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = SpotlightAmber)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Backing Track Engine", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "• On-Device Default (Free & Offline): Bass-preserving Mid-Side stereo vocal suppression (<165 Hz bass kept intact, center vocals attenuated). Works offline on stereo mixes; mono files cannot be phase-separated.\n• Lyrics: LRCLIB open synced-lyrics API (Hindi/English) + energy-aware timing alignment + manual tap-sync editor.\n• Neural Stem Separation (Demucs): Requires an explicit user-provided self-hosted endpoint or approved quantized model decision — no paid cloud API is enabled.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = endpointDraft,
                        onValueChange = { endpointDraft = it },
                        label = { Text("Optional Self-Hosted Demucs URL (Leave blank for on-device)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onSaveCustomEndpoint(endpointDraft) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("save_endpoint_button")
                    ) {
                        Text("Save Endpoint Preference")
                    }
                }
            }
        }

        // Device & Storage info
        item(key = "device_storage_info") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Storage, contentDescription = null, tint = SignalEmerald)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Device & Offline Storage", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Model: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Offline Library & Raw Takes: %.1f MB".format(storageMb),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = SpotlightAmber
                    )
                }
            }
        }
    }
}
