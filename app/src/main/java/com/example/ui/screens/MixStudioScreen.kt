package com.example.ui.screens

import android.net.Uri
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.audio.MixParameters
import com.example.audio.MixReviewPlayer
import com.example.audio.SchroederReverb
import com.example.ui.components.formatDurationMs
import com.example.ui.components.formatTimecodeMs
import com.example.ui.components.shareExportedPerformance
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SpotlightAmber
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.TallyCrimson
import com.example.ui.viewmodel.StudioViewModel
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MixStudioScreen(
    recordingId: String,
    studioViewModel: StudioViewModel,
    onBack: () -> Unit,
    onDiscarded: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val recordingFlow = remember(recordingId) { studioViewModel.repository.observeRecording(recordingId) }
    val recording by recordingFlow.collectAsStateWithLifecycle(initialValue = null)

    val mixPlayer = remember { MixReviewPlayer() }
    val mixPlayback by mixPlayer.state.collectAsStateWithLifecycle()

    // Muted ExoPlayer solely for visual video preview synced with real-time MixReviewPlayer DSP audio
    val videoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
        }
    }

    var voiceGain by remember { mutableFloatStateOf(1.0f) }
    var musicGain by remember { mutableFloatStateOf(0.85f) }
    var vocalOffsetMs by remember { mutableIntStateOf(0) }
    var reverbEnabled by remember { mutableStateOf(true) }
    var reverbWet by remember { mutableFloatStateOf(0.24f) }
    var initializedParams by remember { mutableStateOf(false) }

    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableFloatStateOf(0f) }
    var exportMessage by remember { mutableStateOf("") }
    var exportError by remember { mutableStateOf<String?>(null) }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val rec = recording
    LaunchedEffect(rec?.id) {
        if (rec != null && !initializedParams) {
            voiceGain = rec.voiceGain
            musicGain = rec.musicGain
            vocalOffsetMs = rec.vocalOffsetMs
            reverbEnabled = rec.reverbEnabled
            reverbWet = rec.reverbWet
            initializedParams = true

            val backingFile = File(rec.backingTrackPath)
            val vocalFile = File(rec.rawVocalPath)
            if (backingFile.exists()) {
                mixPlayer.load(
                    backingWav = backingFile,
                    rawVocalWav = vocalFile.takeIf { it.exists() },
                    initialParams = MixParameters(
                        voiceGain = voiceGain,
                        musicGain = musicGain,
                        vocalOffsetMs = vocalOffsetMs,
                        reverbEnabled = reverbEnabled,
                        reverbWet = reverbWet
                    )
                )
            }
            if (rec.isVideoMode && rec.rawVideoPath.isNotBlank() && File(rec.rawVideoPath).exists()) {
                videoPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(rec.rawVideoPath))))
                videoPlayer.prepare()
            }
        }
    }

    // Push slider edits immediately to live DSP mixer
    LaunchedEffect(voiceGain, musicGain, vocalOffsetMs, reverbEnabled, reverbWet) {
        mixPlayer.updateMix(
            MixParameters(
                voiceGain = voiceGain,
                musicGain = musicGain,
                vocalOffsetMs = vocalOffsetMs,
                reverbEnabled = reverbEnabled,
                reverbWet = reverbWet
            )
        )
    }

    // Sync muted video play/pause state with MixReviewPlayer
    LaunchedEffect(mixPlayback.isPlaying) {
        if (rec?.isVideoMode == true) {
            if (mixPlayback.isPlaying) {
                videoPlayer.seekTo(mixPlayback.positionMs)
                videoPlayer.play()
            } else {
                videoPlayer.pause()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mixPlayer.stop()
            videoPlayer.release()
        }
    }

    fun persistMixParams() {
        val current = rec ?: return
        scope.launch {
            studioViewModel.repository.saveRecording(
                current.copy(
                    voiceGain = voiceGain,
                    musicGain = musicGain,
                    vocalOffsetMs = vocalOffsetMs,
                    reverbEnabled = reverbEnabled,
                    reverbWet = reverbWet
                )
            )
        }
    }

    fun runExport() {
        val current = rec ?: return
        if (isExporting) return
        mixPlayer.pause()
        persistMixParams()

        scope.launch {
            isExporting = true
            exportProgress = 0.02f
            exportMessage = "Starting watermark-free export…"
            exportError = null

            val ext = if (current.isVideoMode && current.rawVideoPath.isNotBlank()) "mp4" else "m4a"
            val outFile = File(studioViewModel.repository.exportsDir, "${current.id}.$ext")
            val displayName = "${current.songTitle}_${System.currentTimeMillis() / 1000}"

            runCatching {
                studioViewModel.exportEngine.exportPerformance(
                    backingWavFile = File(current.backingTrackPath),
                    rawVocalWavFile = File(current.rawVocalPath),
                    rawVideoFile = current.rawVideoPath.takeIf { it.isNotBlank() }?.let { File(it) },
                    mixParams = MixParameters(
                        voiceGain = voiceGain,
                        musicGain = musicGain,
                        vocalOffsetMs = vocalOffsetMs,
                        reverbEnabled = reverbEnabled,
                        reverbWet = reverbWet
                    ),
                    outputLocalFile = outFile,
                    galleryDisplayName = displayName
                ) { frac, msg ->
                    exportProgress = frac
                    exportMessage = msg
                }
            }.onSuccess { result ->
                studioViewModel.repository.saveRecording(
                    current.copy(
                        voiceGain = voiceGain,
                        musicGain = musicGain,
                        vocalOffsetMs = vocalOffsetMs,
                        reverbEnabled = reverbEnabled,
                        reverbWet = reverbWet,
                        exportedFilePath = result.localFile.absolutePath,
                        exportedMediaStoreUri = result.mediaStoreUri?.toString().orEmpty()
                    )
                )
                studioViewModel.refreshStorageUsage()
                isExporting = false
                exportMessage = "Saved to Gallery without watermark!"
            }.onFailure { err ->
                isExporting = false
                exportError = err.localizedMessage ?: "Export failed."
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Mix & Export Studio", maxLines = 1)
                        rec?.let {
                            Text(
                                text = "${it.songTitle} • Raw Vocal Preserved",
                                style = MaterialTheme.typography.bodySmall,
                                color = SignalEmerald
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            mixPlayer.stop()
                            persistMixParams()
                            onBack()
                        },
                        modifier = Modifier.testTag("mix_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showDiscardConfirm = true },
                        modifier = Modifier.testTag("mix_discard_button")
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Discard recording", tint = TallyCrimson)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        if (rec == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = SpotlightAmber)
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Video / Audio stage preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (rec.isVideoMode) 4f / 3f else 16f / 7f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(StudioObsidian)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (rec.isVideoMode && rec.rawVideoPath.isNotBlank() && File(rec.rawVideoPath).exists()) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = videoPlayer
                                useController = false
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = SpotlightAmber,
                            modifier = Modifier.size(42.dp)
                        )
                        Text("Audio-Only Studio Take", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = rec.audioRouteSummary.ifBlank { "44.1 kHz Studio PCM" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Playback transport bar
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (mixPlayback.isPlaying) {
                                mixPlayer.pause()
                            } else {
                                mixPlayer.play()
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(SpotlightAmber)
                            .testTag("mix_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (mixPlayback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (mixPlayback.isPlaying) "Pause mix" else "Play mix",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        val dur = mixPlayback.durationMs.coerceAtLeast(1L)
                        val prog = (mixPlayback.positionMs.toFloat() / dur).coerceIn(0f, 1f)
                        Slider(
                            value = prog,
                            onValueChange = { frac ->
                                val target = (frac * dur).toLong()
                                mixPlayer.seekTo(target)
                                if (rec.isVideoMode) videoPlayer.seekTo(target)
                            }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatTimecodeMs(mixPlayback.positionMs),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = SpotlightAmber
                            )
                            Text(
                                text = formatDurationMs(mixPlayback.durationMs),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Console DSP controls
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Studio Console Mix", style = MaterialTheme.typography.titleMedium)
                        TextButton(
                            onClick = {
                                voiceGain = 1.0f
                                musicGain = 0.85f
                                vocalOffsetMs = 0
                                reverbEnabled = true
                                reverbWet = 0.24f
                            },
                            modifier = Modifier.testTag("reset_mix_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }

                    // Voice Gain
                    MixSliderRow(
                        label = "Voice Level",
                        valueLabel = "${(voiceGain * 100).roundToInt()}% (${SchroederReverb.gainToDbString(voiceGain)})",
                        value = voiceGain,
                        range = 0f..2.0f,
                        onValueChange = { voiceGain = it },
                        testTag = "voice_gain_slider"
                    )

                    // Backing Music Gain
                    MixSliderRow(
                        label = "Backing Music",
                        valueLabel = "${(musicGain * 100).roundToInt()}% (${SchroederReverb.gainToDbString(musicGain)})",
                        value = musicGain,
                        range = 0f..1.5f,
                        onValueChange = { musicGain = it },
                        testTag = "music_gain_slider"
                    )

                    // Vocal Timing Offset with fine nudges
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Vocal Timing Sync", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${if (vocalOffsetMs > 0) "+" else ""}$vocalOffsetMs ms",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = SpotlightAmber
                            )
                        }
                        Slider(
                            value = vocalOffsetMs.toFloat(),
                            onValueChange = { vocalOffsetMs = (it / 5f).roundToInt() * 5 },
                            valueRange = -500f..500f,
                            modifier = Modifier.testTag("vocal_offset_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            OutlinedButton(
                                onClick = { vocalOffsetMs = (vocalOffsetMs - 10).coerceAtLeast(-500) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text("-10 ms Earlier", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { vocalOffsetMs = (vocalOffsetMs + 10).coerceAtMost(500) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text("+10 ms Later", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    // Bypassable Schroeder Vocal Reverb
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Vocal Studio Reverb", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (reverbEnabled) "Stereo Schroeder reverb active (matches export)" else "Bypassed (100% dry raw vocal)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = reverbEnabled,
                            onCheckedChange = { reverbEnabled = it },
                            modifier = Modifier.testTag("reverb_toggle_switch")
                        )
                    }

                    if (reverbEnabled) {
                        MixSliderRow(
                            label = "Reverb Wet Mix",
                            valueLabel = "${(reverbWet * 100).roundToInt()}%",
                            value = reverbWet,
                            range = 0.05f..0.60f,
                            onValueChange = { reverbWet = it },
                            testTag = "reverb_wet_slider"
                        )
                    }

                    // Honest sync diagnostics strip
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Sync Telemetry • Start Δ: ${rec.measuredStartSyncMs} ms • End Drift: ${rec.measuredEndDriftMs} ms • ${rec.sampleRateHz} Hz",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            // Export progress / error / success banner
            if (isExporting) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(exportMessage, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${(exportProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = SpotlightAmber
                            )
                        }
                        LinearProgressIndicator(
                            progress = { exportProgress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = SpotlightAmber
                        )
                    }
                }
            }

            exportError?.let { err ->
                Text(err, style = MaterialTheme.typography.bodySmall, color = TallyCrimson)
            }

            val hasExportedFile = rec.exportedFilePath.isNotBlank() && File(rec.exportedFilePath).exists()
            if (hasExportedFile && !isExporting) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SignalEmerald)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Watermark-free ${if (rec.isVideoMode) "MP4 video" else "M4A audio"} saved to your device Gallery.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Primary Export & Share actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { runExport() },
                    enabled = !isExporting,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SpotlightAmber),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(54.dp)
                        .testTag("export_performance_button")
                ) {
                    Icon(Icons.Default.SaveAlt, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (hasExportedFile) "Re-Export Mix" else if (rec.isVideoMode) "Save MP4 (No Watermark)" else "Save M4A Audio",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (hasExportedFile) {
                    OutlinedButton(
                        onClick = {
                            shareExportedPerformance(
                                context = context,
                                localFilePath = rec.exportedFilePath,
                                mediaStoreUriString = rec.exportedMediaStoreUri,
                                isVideo = rec.isVideoMode,
                                title = rec.songTitle
                            )
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .testTag("share_performance_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share")
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showDiscardConfirm && rec != null) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Discard Performance?") },
            text = { Text("This permanently deletes the raw vocal, camera recording, and exported file for this take.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        mixPlayer.stop()
                        studioViewModel.deleteRecording(rec)
                        showDiscardConfirm = false
                        onDiscarded()
                    }
                ) {
                    Text("Discard", color = TallyCrimson)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text("Keep")
                }
            }
        )
    }
}

@Composable
private fun MixSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                color = SpotlightAmber
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.testTag(testTag)
        )
    }
}
