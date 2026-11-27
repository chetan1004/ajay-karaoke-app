package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.audio.KaraokeRecordingEngine
import com.example.audio.MicLevelMonitor
import com.example.data.model.LrcParser
import com.example.data.model.RecordingEntity
import com.example.ui.components.AudioRouteBanner
import com.example.ui.components.StudioVuMeter
import com.example.ui.components.formatDurationMs
import com.example.ui.components.formatTimecodeMs
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SpotlightAmber
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.TallyCrimson
import com.example.ui.viewmodel.StudioViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID

@SuppressLint("MissingPermission")
@Composable
fun SingStageScreen(
    songId: String,
    studioViewModel: StudioViewModel,
    onBack: () -> Unit,
    onRecordingFinished: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val songFlow = remember(songId) { studioViewModel.repository.observeSong(songId) }
    val song by songFlow.collectAsStateWithLifecycle(initialValue = null)
    val routeState by studioViewModel.audioRouteState.collectAsStateWithLifecycle()
    val defaultOffsetMs by studioViewModel.defaultOffsetMs.collectAsStateWithLifecycle()

    val recordingEngine = remember { KaraokeRecordingEngine() }
    val recTelemetry by recordingEngine.telemetry.collectAsStateWithLifecycle()

    val micMonitor = remember { MicLevelMonitor() }
    val micMeter by micMonitor.state.collectAsStateWithLifecycle()

    var isVideoMode by remember { mutableStateOf(true) }
    var useFrontCamera by remember { mutableStateOf(true) }
    var use1080p by remember { mutableStateOf(false) }
    var countdownSeconds by remember { mutableIntStateOf(0) }
    var isRecordingActive by remember { mutableStateOf(false) }
    var isFinalizing by remember { mutableStateOf(false) }
    var stageError by remember { mutableStateOf<String?>(null) }
    var showMicMenu by remember { mutableStateOf(false) }
    var disconnectAlertDuringTake by remember { mutableStateOf(false) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasMicPermission = results[Manifest.permission.RECORD_AUDIO] == true || hasMicPermission
        hasCameraPermission = results[Manifest.permission.CAMERA] == true || hasCameraPermission
    }

    // CameraX handles (video ONLY — microphone is owned exclusively by KaraokeRecordingEngine)
    val previewView = remember {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeVideoRecording by remember { mutableStateOf<Recording?>(null) }
    var videoFinalizeSignal by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }
    var currentRecordingId by remember { mutableStateOf("") }
    var currentVideoFile by remember { mutableStateOf<File?>(null) }

    // Bind CameraX when in Video mode & permission granted
    LaunchedEffect(isVideoMode, useFrontCamera, use1080p, hasCameraPermission) {
        if (!isVideoMode || !hasCameraPermission) {
            videoCapture = null
            return@LaunchedEffect
        }
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            runCatching {
                val cameraProvider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val quality = if (use1080p) Quality.FHD else Quality.HD
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(quality))
                    .build()
                val capture = VideoCapture.withOutput(recorder)
                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                videoCapture = capture
            }.onFailure { err ->
                stageError = "Camera initialization failed: ${err.localizedMessage}. You can switch to Audio-Only mode."
            }
        }, ContextCompat.getMainExecutor(context))
    }

    // Pre-take live mic level monitor (automatically pauses before recording starts)
    LaunchedEffect(hasMicPermission, routeState.selectedInputId, isRecordingActive, countdownSeconds) {
        if (hasMicPermission && !isRecordingActive && countdownSeconds == 0) {
            micMonitor.start(scope, routeState.selectedInput?.deviceInfo)
        } else {
            micMonitor.stop()
        }
    }

    // Detect headphone disconnect during an active take
    var hadHeadphonesAtStart by remember { mutableStateOf(false) }
    LaunchedEffect(routeState.headphonesConnected, isRecordingActive) {
        if (isRecordingActive && hadHeadphonesAtStart && !routeState.headphonesConnected) {
            disconnectAlertDuringTake = true
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            micMonitor.stop()
            runCatching { activeVideoRecording?.stop() }
            recordingEngine.stopSession()
        }
    }

    fun finishAndSaveTake(discard: Boolean) {
        if (!isRecordingActive || isFinalizing) return
        isFinalizing = true
        isRecordingActive = false
        val loadedSong = song

        scope.launch {
            val audioResult = recordingEngine.stopSession()
            val pendingVideo = activeVideoRecording
            activeVideoRecording = null
            if (pendingVideo != null) {
                runCatching { pendingVideo.stop() }
                withTimeoutOrNull(3500L) { videoFinalizeSignal?.await() }
            }

            if (discard || audioResult == null || loadedSong == null) {
                File(studioViewModel.repository.recordingsDir, currentRecordingId).deleteRecursively()
                isFinalizing = false
                return@launch
            }

            val videoFile = currentVideoFile?.takeIf { it.exists() && it.length() > 1024L }
            val recording = RecordingEntity(
                id = currentRecordingId,
                songId = loadedSong.id,
                songTitle = loadedSong.title,
                songArtist = loadedSong.artist,
                durationMs = audioResult.durationMs.coerceAtLeast(1000L),
                isVideoMode = isVideoMode && videoFile != null,
                rawVocalPath = audioResult.rawVocalWavFile.absolutePath,
                rawVideoPath = videoFile?.absolutePath.orEmpty(),
                backingTrackPath = loadedSong.backingTrackPath,
                voiceGain = 1.0f,
                musicGain = 0.85f,
                vocalOffsetMs = defaultOffsetMs,
                reverbEnabled = true,
                reverbWet = 0.24f,
                audioRouteSummary = routeState.routeSummary,
                measuredStartSyncMs = audioResult.measuredStartSyncMs,
                measuredEndDriftMs = audioResult.measuredEndDriftMs,
                sampleRateHz = audioResult.sampleRateHz
            )
            studioViewModel.repository.saveRecording(recording)
            studioViewModel.repository.markSongSung(loadedSong.id)
            studioViewModel.refreshStorageUsage()
            isFinalizing = false
            onRecordingFinished(recording.id)
        }
    }

    fun beginCountdownAndRecord() {
        val loadedSong = song ?: return
        if (!hasMicPermission || (isVideoMode && !hasCameraPermission)) {
            val perms = buildList {
                add(Manifest.permission.RECORD_AUDIO)
                if (isVideoMode) add(Manifest.permission.CAMERA)
            }.toTypedArray()
            permissionLauncher.launch(perms)
            return
        }

        val backingFile = File(loadedSong.backingTrackPath)
        if (!backingFile.exists()) {
            stageError = "Prepared backing track file is missing. Re-prepare this song from the library."
            return
        }

        stageError = null
        disconnectAlertDuringTake = false
        hadHeadphonesAtStart = routeState.headphonesConnected
        micMonitor.stop()

        scope.launch {
            for (sec in 3 downTo 1) {
                countdownSeconds = sec
                delay(850L)
            }
            countdownSeconds = 0

            val recId = UUID.randomUUID().toString()
            val recDir = File(studioViewModel.repository.recordingsDir, recId).apply { mkdirs() }
            val rawVocalWav = File(recDir, "raw_vocal.wav")
            val rawVideoMp4 = File(recDir, "raw_video.mp4")
            currentRecordingId = recId
            currentVideoFile = if (isVideoMode) rawVideoMp4 else null

            // Start silent CameraX video capture (NO audio — exclusive mic belongs to AudioRecord)
            if (isVideoMode && videoCapture != null) {
                val finalizeDeferred = CompletableDeferred<Unit>()
                videoFinalizeSignal = finalizeDeferred
                val outputOpts = FileOutputOptions.Builder(rawVideoMp4).build()
                activeVideoRecording = videoCapture!!.output
                    .prepareRecording(context, outputOpts)
                    .start(ContextCompat.getMainExecutor(context)) { event ->
                        if (event is VideoRecordEvent.Finalize) {
                            finalizeDeferred.complete(Unit)
                        }
                    }
            }

            val startRes = recordingEngine.startSession(
                backingWavFile = backingFile,
                rawVocalWavFile = rawVocalWav,
                preferredInputDevice = routeState.selectedInput?.deviceInfo,
                onNaturalTrackEnd = {
                    scope.launch { finishAndSaveTake(discard = false) }
                }
            )

            startRes.onSuccess {
                isRecordingActive = true
            }.onFailure { err ->
                runCatching { activeVideoRecording?.stop() }
                activeVideoRecording = null
                stageError = err.localizedMessage ?: "Failed to start audio recording."
            }
        }
    }

    val loadedSong = song
    val lyrics = remember(loadedSong?.lyricsJson) { loadedSong?.parsedLyrics.orEmpty() }
    val activeLineIndex = remember(lyrics, recTelemetry.playbackPositionMs) {
        LrcParser.findActiveLineIndex(lyrics, recTelemetry.playbackPositionMs)
    }
    val lyricsListState = rememberLazyListState()

    LaunchedEffect(activeLineIndex) {
        if (activeLineIndex >= 0 && lyrics.isNotEmpty()) {
            val target = (activeLineIndex - 1).coerceAtLeast(0)
            lyricsListState.animateScrollToItem(target)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioObsidian)
    ) {
        // Background layer: CameraX live video OR atmospheric audio-only stage
        if (isVideoMode && hasCameraPermission) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                StudioObsidian.copy(alpha = 0.85f),
                                StudioObsidian.copy(alpha = 0.25f),
                                StudioObsidian.copy(alpha = 0.55f),
                                StudioObsidian.copy(alpha = 0.94f)
                            )
                        )
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                SpotlightAmber.copy(alpha = 0.16f),
                                StudioObsidian
                            )
                        )
                    )
            )
        }

        // Foreground HUD
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar: Back + Song title + Live Timer + Camera controls
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = {
                            if (isRecordingActive) {
                                finishAndSaveTake(discard = true)
                            } else {
                                onBack()
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(StudioObsidian.copy(alpha = 0.65f))
                            .testTag("stage_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Leave vocal booth",
                            tint = Color.White
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = loadedSong?.title ?: "Vocal Booth",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (isRecordingActive) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(TallyCrimson)
                                )
                            }
                            Text(
                                text = "${formatTimecodeMs(recTelemetry.playbackPositionMs)} / ${formatDurationMs(loadedSong?.durationMs ?: 0L)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = if (isRecordingActive) SpotlightAmber else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (isVideoMode && !isRecordingActive) {
                        IconButton(
                            onClick = { useFrontCamera = !useFrontCamera },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(StudioObsidian.copy(alpha = 0.65f))
                                .testTag("flip_camera_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cameraswitch,
                                contentDescription = "Switch front or rear camera",
                                tint = Color.White
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.size(48.dp))
                    }
                }

                // Headphone safety warning / Bluetooth latency warning
                if (!routeState.headphonesConnected) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = TallyCrimson.copy(alpha = 0.25f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, TallyCrimson.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = TallyCrimson, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.warning_no_headphones),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White
                            )
                        }
                    }
                } else if (routeState.isBluetoothOutput && !isRecordingActive) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SpotlightAmber.copy(alpha = 0.2f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, SpotlightAmber.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            text = stringResource(R.string.warning_bluetooth_latency),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                AnimatedVisibility(visible = disconnectAlertDuringTake) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = TallyCrimson.copy(alpha = 0.85f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Headphones disconnected during recording! Reconnect headphones or stop to review.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            // Center synchronized scrolling lyrics teleprompter
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (countdownSeconds > 0) {
                    Text(
                        text = "$countdownSeconds",
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 96.sp,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = SpotlightAmber
                    )
                } else if (isFinalizing) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = SpotlightAmber)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Saving raw vocal & video take…", color = Color.White)
                    }
                } else if (lyrics.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = StudioObsidian.copy(alpha = 0.72f),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = SpotlightAmber,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = stringResource(R.string.lyrics_missing_notice),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isRecordingActive && activeLineIndex == -1) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = SpotlightAmber.copy(alpha = 0.22f)
                            ) {
                                Text(
                                    text = "♪ Instrumental Intro — Get Ready ♪",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = SpotlightAmber,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        LazyColumn(
                            state = lyricsListState,
                            contentPadding = PaddingValues(vertical = 48.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("scrolling_lyrics_list")
                        ) {
                            itemsIndexed(lyrics, key = { _, line -> line.id }) { index, line ->
                                val isActive = index == activeLineIndex
                                val isPast = index < activeLineIndex
                                Text(
                                    text = line.text,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = if (isActive) 25.sp else 18.sp,
                                    lineHeight = if (isActive) 33.sp else 24.sp,
                                    color = when {
                                        isActive -> SpotlightAmber
                                        isPast -> Color.White.copy(alpha = 0.38f)
                                        else -> Color.White.copy(alpha = 0.78f)
                                    },
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom studio control deck
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = StudioObsidian.copy(alpha = 0.88f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    stageError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = TallyCrimson
                        )
                    }

                    // Live VU meter (pre-take monitor or live capture)
                    val meterLevel = if (isRecordingActive) recTelemetry.vocalLevelNormalized else micMeter.levelNormalized
                    val meterDb = if (isRecordingActive) recTelemetry.vocalDbFs else micMeter.levelDbFs
                    val meterClip = if (isRecordingActive) recTelemetry.isClipping else micMeter.isClipping

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Microphone input level",
                            tint = if (meterClip) TallyCrimson else SignalEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        StudioVuMeter(
                            levelNormalized = meterLevel,
                            dbFs = meterDb,
                            isClipping = meterClip,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Pre-recording rig selectors (Video/Audio, 720p/1080p, External Mic)
                    if (!isRecordingActive && countdownSeconds == 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = isVideoMode,
                                onClick = { isVideoMode = !isVideoMode },
                                label = { Text(if (isVideoMode) "Video" else "Audio Only") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isVideoMode) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("toggle_video_mode_chip")
                            )
                            if (isVideoMode) {
                                FilterChip(
                                    selected = use1080p,
                                    onClick = { use1080p = !use1080p },
                                    label = { Text(if (use1080p) "1080p" else "720p") }
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                OutlinedButton(
                                    onClick = { showMicMenu = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("select_mic_button")
                                ) {
                                    Text(
                                        text = routeState.selectedInput?.typeLabel ?: "Default Mic",
                                        maxLines = 1,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                DropdownMenu(
                                    expanded = showMicMenu,
                                    onDismissRequest = { showMicMenu = false }
                                ) {
                                    routeState.availableInputs.forEach { input ->
                                        DropdownMenuItem(
                                            text = { Text(input.label) },
                                            onClick = {
                                                studioViewModel.selectInputDevice(input.id)
                                                showMicMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (!hasMicPermission || (isVideoMode && !hasCameraPermission)) {
                            Button(
                                onClick = {
                                    val req = buildList {
                                        add(Manifest.permission.RECORD_AUDIO)
                                        if (isVideoMode) add(Manifest.permission.CAMERA)
                                    }.toTypedArray()
                                    permissionLauncher.launch(req)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("grant_permissions_button")
                            ) {
                                Text("Grant Mic & Camera Access")
                            }
                        } else {
                            Button(
                                onClick = { beginCountdownAndRecord() },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = TallyCrimson),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("start_recording_button")
                            ) {
                                Icon(Icons.Default.FiberManualRecord, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isVideoMode) "Record Video Performance" else "Record Audio Performance",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else if (isRecordingActive) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { finishAndSaveTake(discard = true) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("discard_active_take_button")
                            ) {
                                Text("Cancel Take")
                            }
                            Button(
                                onClick = { finishAndSaveTake(discard = false) },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SpotlightAmber),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .height(52.dp)
                                    .testTag("stop_and_review_button")
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Finish & Mix", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
