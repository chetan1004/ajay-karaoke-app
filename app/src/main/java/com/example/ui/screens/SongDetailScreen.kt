package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.MixParameters
import com.example.audio.MixReviewPlayer
import com.example.audio.WavUtils
import com.example.data.model.LrcParser
import com.example.data.model.LyricLine
import com.example.data.model.LyricsSourceType
import com.example.data.model.SongEntity
import com.example.ui.components.WaveformBarVisualizer
import com.example.ui.components.formatDurationMs
import com.example.ui.components.formatTimecodeMs
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SpotlightAmber
import com.example.ui.viewmodel.StudioViewModel
import kotlinx.serialization.json.Json
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongDetailScreen(
    songId: String,
    studioViewModel: StudioViewModel,
    onBack: () -> Unit,
    onStartSinging: (String) -> Unit
) {
    val context = LocalContext.current
    val songFlow = remember(songId) { studioViewModel.repository.observeSong(songId) }
    val song by songFlow.collectAsStateWithLifecycle(initialValue = null)
    val lrcCandidates by studioViewModel.lrcSearchCandidates.collectAsStateWithLifecycle()
    val lrcLoading by studioViewModel.lrcSearchLoading.collectAsStateWithLifecycle()
    val lrcError by studioViewModel.lrcSearchError.collectAsStateWithLifecycle()

    val previewPlayer = remember { MixReviewPlayer() }
    val playbackState by previewPlayer.state.collectAsStateWithLifecycle()

    val editableLines = remember { mutableStateListOf<LyricLine>() }
    var lyricsDirty by remember { mutableStateOf(false) }
    var tapSyncCursor by remember { mutableIntStateOf(0) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var pasteBuffer by remember { mutableStateOf("") }
    var showLrcSearchDialog by remember { mutableStateOf(false) }
    var lrcSearchInput by remember { mutableStateOf("") }
    var editingLineIndex by remember { mutableStateOf<Int?>(null) }
    var editingLineText by remember { mutableStateOf("") }

    val loadedSong = song
    LaunchedEffect(loadedSong?.id, loadedSong?.backingTrackPath) {
        if (loadedSong != null) {
            val wavFile = File(loadedSong.backingTrackPath)
            if (wavFile.exists()) {
                previewPlayer.load(
                    backingWav = wavFile,
                    rawVocalWav = null,
                    initialParams = MixParameters(voiceGain = 0f, musicGain = 1.0f, reverbEnabled = false)
                )
            }
            if (!lyricsDirty) {
                editableLines.clear()
                editableLines.addAll(loadedSong.parsedLyrics)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { previewPlayer.stop() }
    }

    val lrcFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && loadedSong != null) {
            val content = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull().orEmpty()
            if (content.isNotBlank()) {
                val parsed = LrcParser.parseLrc(content)
                val nextLines = if (parsed.isNotEmpty()) {
                    parsed
                } else {
                    val regions = WavUtils.detectActiveVocalRegionsMs(File(loadedSong.backingTrackPath))
                    LrcParser.estimateTimingForPlainText(content, loadedSong.durationMs, regions)
                }
                editableLines.clear()
                editableLines.addAll(nextLines)
                lyricsDirty = true
                tapSyncCursor = 0
            }
        }
    }

    val peaks = remember(loadedSong?.waveformPeaksJson) {
        runCatching {
            Json.decodeFromString<List<Float>>(loadedSong?.waveformPeaksJson.orEmpty())
        }.getOrDefault(emptyList())
    }

    val activeIdx = remember(editableLines.toList(), playbackState.positionMs) {
        LrcParser.findActiveLineIndex(editableLines, playbackState.positionMs)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(loadedSong?.title ?: "Song Studio", maxLines = 1)
                        loadedSong?.artist?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            previewPlayer.stop()
                            onBack()
                        },
                        modifier = Modifier.testTag("song_detail_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (lyricsDirty && loadedSong != null) {
                        TextButton(
                            onClick = {
                                studioViewModel.saveSongLyrics(
                                    loadedSong.id,
                                    editableLines.toList(),
                                    LyricsSourceType.MANUAL
                                )
                                lyricsDirty = false
                            },
                            modifier = Modifier.testTag("save_lyrics_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Save")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            if (loadedSong != null) {
                Surface(
                    tonalElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (playbackState.isPlaying && editableLines.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = {
                                    val idx = tapSyncCursor.coerceIn(0, editableLines.lastIndex)
                                    val current = editableLines[idx]
                                    editableLines[idx] = current.copy(startTimeMs = playbackState.positionMs)
                                    lyricsDirty = true
                                    tapSyncCursor = (idx + 1).coerceAtMost(editableLines.lastIndex)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("tap_sync_next_line_button")
                            ) {
                                Icon(Icons.Default.TouchApp, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sync Line #${(tapSyncCursor + 1).coerceAtMost(editableLines.size)}")
                            }
                        }
                        Button(
                            onClick = {
                                previewPlayer.stop()
                                if (lyricsDirty) {
                                    studioViewModel.saveSongLyrics(
                                        loadedSong.id,
                                        editableLines.toList(),
                                        LyricsSourceType.MANUAL
                                    )
                                    lyricsDirty = false
                                }
                                onStartSinging(loadedSong.id)
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SpotlightAmber),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("enter_vocal_booth_button")
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sing Now", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (loadedSong == null) {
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

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Backing track preview player card
            item(key = "backing_preview") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Backing Track Preview", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${formatTimecodeMs(playbackState.positionMs)} / ${formatDurationMs(loadedSong.durationMs)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = SpotlightAmber
                            )
                        }

                        val progress = if (loadedSong.durationMs > 0L) {
                            (playbackState.positionMs.toFloat() / loadedSong.durationMs).coerceIn(0f, 1f)
                        } else {
                            0f
                        }

                        WaveformBarVisualizer(
                            peaks = peaks,
                            progressFraction = progress
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    if (playbackState.isPlaying) {
                                        previewPlayer.pause()
                                    } else {
                                        previewPlayer.play()
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(SpotlightAmber)
                                    .testTag("preview_play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (playbackState.isPlaying) "Pause preview" else "Play preview",
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                            Slider(
                                value = progress,
                                onValueChange = { frac ->
                                    previewPlayer.seekTo((frac * loadedSong.durationMs).toLong())
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (loadedSong.preparationNote.isNotBlank()) {
                            Text(
                                text = loadedSong.preparationNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Lyrics toolbar
            item(key = "lyrics_toolbar") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Timed Lyrics (${editableLines.size} lines)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Tap a line to edit or sync",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                lrcSearchInput = "${loadedSong.title} ${loadedSong.artist}".trim()
                                studioViewModel.searchLrcLibCandidates(lrcSearchInput)
                                showLrcSearchDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("search_lrclib_button")
                        ) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("LRCLIB", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                pasteBuffer = LrcParser.toLrcString(editableLines)
                                showPasteDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("paste_lyrics_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Paste", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { lrcFilePicker.launch(arrayOf("text/*", "application/octet-stream")) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("import_lrc_detail_button")
                        ) {
                            Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(".LRC", maxLines = 1)
                        }
                    }
                }
            }

            if (editableLines.isEmpty()) {
                item(key = "no_lyrics_notice") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No lyrics attached yet. Tap LRCLIB to fetch Hindi/English timed lyrics, paste/import an LRC file, or sing directly with the backing track.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(editableLines, key = { _, line -> line.id }) { index, line ->
                    val isCurrent = index == activeIdx
                    val isSyncTarget = index == tapSyncCursor && playbackState.isPlaying

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = when {
                            isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            isSyncTarget -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                            else -> MaterialTheme.colorScheme.surfaceContainer
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (isCurrent || isSyncTarget) 1.dp else 0.5.dp,
                                color = when {
                                    isCurrent -> SpotlightAmber
                                    isSyncTarget -> SignalEmerald
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                tapSyncCursor = index
                                editingLineIndex = index
                                editingLineText = line.text
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = formatTimecodeMs(line.startTimeMs),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = if (isCurrent) SpotlightAmber else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row {
                                    TextButton(
                                        onClick = {
                                            editableLines[index] = line.copy(
                                                startTimeMs = (line.startTimeMs - 100L).coerceAtLeast(0L)
                                            )
                                            lyricsDirty = true
                                        },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                    ) {
                                        Text("-0.1s", style = MaterialTheme.typography.labelSmall)
                                    }
                                    TextButton(
                                        onClick = {
                                            editableLines[index] = line.copy(
                                                startTimeMs = line.startTimeMs + 100L
                                            )
                                            lyricsDirty = true
                                        },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                    ) {
                                        Text("+0.1s", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = line.text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    editableLines.removeAt(index)
                                    lyricsDirty = true
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Delete line",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Line text editor dialog
    editingLineIndex?.let { idx ->
        if (idx in editableLines.indices) {
            AlertDialog(
                onDismissRequest = { editingLineIndex = null },
                title = { Text("Edit Lyric Line #${idx + 1}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = editingLineText,
                            onValueChange = { editingLineText = it },
                            label = { Text("Lyric text (Hindi / English)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = {
                                editableLines[idx] = editableLines[idx].copy(
                                    startTimeMs = playbackState.positionMs
                                )
                                lyricsDirty = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Stamp Current Time (${formatTimecodeMs(playbackState.positionMs)})")
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        editableLines[idx] = editableLines[idx].copy(text = editingLineText.trim())
                        lyricsDirty = true
                        editingLineIndex = null
                    }) {
                        Text("Apply")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { editingLineIndex = null }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }

    // Paste LRC / plain text dialog
    if (showPasteDialog && loadedSong != null) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = { Text("Paste LRC or Plain Lyrics") },
            text = {
                OutlinedTextField(
                    value = pasteBuffer,
                    onValueChange = { pasteBuffer = it },
                    minLines = 6,
                    maxLines = 12,
                    placeholder = { Text("[00:12.50]Tum hi ho...\nor paste plain lines") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val parsed = LrcParser.parseLrc(pasteBuffer)
                    val next = if (parsed.isNotEmpty()) {
                        parsed
                    } else {
                        val regions = WavUtils.detectActiveVocalRegionsMs(File(loadedSong.backingTrackPath))
                        LrcParser.estimateTimingForPlainText(pasteBuffer, loadedSong.durationMs, regions)
                    }
                    editableLines.clear()
                    editableLines.addAll(next)
                    lyricsDirty = true
                    tapSyncCursor = 0
                    showPasteDialog = false
                }) {
                    Text("Apply Lyrics")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Interactive LRCLIB search dialog
    if (showLrcSearchDialog && loadedSong != null) {
        AlertDialog(
            onDismissRequest = {
                showLrcSearchDialog = false
                studioViewModel.clearLrcSearch()
            },
            title = { Text("Search LRCLIB Synced Lyrics") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = lrcSearchInput,
                            onValueChange = { lrcSearchInput = it },
                            singleLine = true,
                            label = { Text("Title & Artist") },
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { studioViewModel.searchLrcLibCandidates(lrcSearchInput) }) {
                            Text("Go")
                        }
                    }

                    if (lrcLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = SpotlightAmber, modifier = Modifier.size(28.dp))
                        }
                    }
                    lrcError?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        lrcCandidates.take(5).forEach { entry ->
                            val hasSynced = !entry.syncedLyrics.isNullOrBlank()
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val nextLines = if (hasSynced) {
                                            LrcParser.parseLrc(entry.syncedLyrics!!)
                                        } else {
                                            val regions = WavUtils.detectActiveVocalRegionsMs(File(loadedSong.backingTrackPath))
                                            LrcParser.estimateTimingForPlainText(
                                                entry.plainLyrics.orEmpty(),
                                                loadedSong.durationMs,
                                                regions
                                            )
                                        }
                                        editableLines.clear()
                                        editableLines.addAll(nextLines)
                                        lyricsDirty = true
                                        tapSyncCursor = 0
                                        showLrcSearchDialog = false
                                        studioViewModel.clearLrcSearch()
                                    }
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(entry.trackName, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                    Text(
                                        text = "${entry.artistName} • ${if (hasSynced) "Synced LRC" else "Plain Text"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (hasSynced) SignalEmerald else SpotlightAmber
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showLrcSearchDialog = false
                    studioViewModel.clearLrcSearch()
                }) {
                    Text("Close")
                }
            }
        )
    }
}
