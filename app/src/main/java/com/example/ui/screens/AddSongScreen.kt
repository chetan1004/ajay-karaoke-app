package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SpotlightAmber
import com.example.ui.theme.TallyCrimson
import com.example.ui.viewmodel.AddSongViewModel
import com.example.ui.viewmodel.AudioInputMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSongScreen(
    viewModel: AddSongViewModel,
    onBack: () -> Unit,
    onSongPrepared: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onAudioFilePicked(uri)
        }
    }

    val lyricsPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onLyricsFilePicked(uri)
        }
    }

    LaunchedEffect(state.completedSongId) {
        val songId = state.completedSongId
        if (songId != null) {
            viewModel.resetForAnotherSong()
            onSongPrepared(songId)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add & Prepare Song") },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (state.isPreparing) viewModel.cancelPreparation()
                            onBack()
                        },
                        modifier = Modifier.testTag("add_song_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Source selector (zero-permission SAF picker vs permitted direct audio URL)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = state.inputMode == AudioInputMode.LOCAL_FILE,
                    onClick = { viewModel.setInputMode(AudioInputMode.LOCAL_FILE) },
                    enabled = !state.isPreparing,
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    modifier = Modifier.testTag("source_mode_local")
                ) {
                    Text("Phone Audio File")
                }
                SegmentedButton(
                    selected = state.inputMode == AudioInputMode.DIRECT_URL,
                    onClick = { viewModel.setInputMode(AudioInputMode.DIRECT_URL) },
                    enabled = !state.isPreparing,
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    modifier = Modifier.testTag("source_mode_url")
                ) {
                    Text("Direct Audio URL")
                }
            }

            if (state.inputMode == AudioInputMode.LOCAL_FILE) {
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
                            Icon(
                                imageVector = if (state.selectedUri != null) Icons.Default.CheckCircle else Icons.Default.AudioFile,
                                contentDescription = null,
                                tint = if (state.selectedUri != null) SignalEmerald else SpotlightAmber
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = state.selectedFileName.ifBlank { "No audio file selected yet" },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Supports MP3, M4A, WAV, FLAC, OGG, and AAC from your device. Prepared tracks are saved offline.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = { audioPicker.launch(arrayOf("audio/*")) },
                            enabled = !state.isPreparing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("pick_audio_file_button")
                        ) {
                            Icon(Icons.Default.AudioFile, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (state.selectedUri == null) "Choose Audio File" else "Change Audio File")
                        }
                    }
                }
            } else {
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
                        OutlinedTextField(
                            value = state.directUrl,
                            onValueChange = viewModel::updateDirectUrl,
                            enabled = !state.isPreparing,
                            label = { Text("Direct Audio URL (.mp3, .wav, .m4a)") },
                            placeholder = { Text("https://example.com/song.mp3") },
                            leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("direct_url_input")
                        )
                        Text(
                            text = "Only direct downloadable audio links are supported. Streaming site web pages (YouTube, Spotify, etc.) are not scraped.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 2. Song metadata
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Song Details", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = state.title,
                        onValueChange = viewModel::updateTitle,
                        enabled = !state.isPreparing,
                        label = { Text("Song Title") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("song_title_input")
                    )
                    OutlinedTextField(
                        value = state.artist,
                        onValueChange = viewModel::updateArtist,
                        enabled = !state.isPreparing,
                        label = { Text("Singer / Artist (improves synced lyrics match)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("song_artist_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Hindi", "English", "Bilingual").forEach { lang ->
                            FilterChip(
                                selected = state.language == lang,
                                onClick = { viewModel.updateLanguage(lang) },
                                enabled = !state.isPreparing,
                                label = { Text(lang) }
                            )
                        }
                    }
                }
            }

            // 3. Instrumental extraction & lyrics options
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Extract Instrumental On-Device", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = if (state.extractInstrumental) {
                                    "Applies bass-preserving stereo vocal suppression locally. Turn off if this file is already an instrumental backing track."
                                } else {
                                    "Keeps audio verbatim as a ready instrumental track."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = state.extractInstrumental,
                            onCheckedChange = viewModel::setExtractInstrumental,
                            enabled = !state.isPreparing,
                            modifier = Modifier.testTag("extract_instrumental_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Fetch Timed Draft Lyrics", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Queries LRCLIB (free Hindi & English synced lyrics). If plain text is found, aligns it to vocal sections.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = state.autoFetchLyrics,
                            onCheckedChange = viewModel::setAutoFetchLyrics,
                            enabled = !state.isPreparing,
                            modifier = Modifier.testTag("auto_lyrics_switch")
                        )
                    }

                    OutlinedButton(
                        onClick = { lyricsPicker.launch(arrayOf("text/*", "application/octet-stream")) },
                        enabled = !state.isPreparing,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("import_lrc_button")
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Optional: Import .LRC or .TXT Lyrics")
                    }

                    OutlinedTextField(
                        value = state.manualLyricsInput,
                        onValueChange = viewModel::updateManualLyrics,
                        enabled = !state.isPreparing,
                        label = { Text("Optional: Paste LRC or Plain Lyrics (Hindi / English)") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_lyrics_input")
                    )
                }
            }

            // 4. Live preparation progress or error card
            if (state.isPreparing) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SpotlightAmber.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = state.progressMessage.ifBlank { "Preparing karaoke track…" },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${(state.progress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = SpotlightAmber
                            )
                        }
                        LinearProgressIndicator(
                            progress = { state.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                            color = SpotlightAmber
                        )
                        OutlinedButton(
                            onClick = viewModel::cancelPreparation,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("cancel_prepare_button")
                        ) {
                            Text("Cancel Preparation")
                        }
                    }
                }
            }

            state.errorMessage?.let { err ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, TallyCrimson.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = TallyCrimson)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        OutlinedButton(
                            onClick = viewModel::startPreparation,
                            modifier = Modifier.testTag("retry_prepare_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry")
                        }
                    }
                }
            }

            // 5. Primary CTA
            Button(
                onClick = viewModel::startPreparation,
                enabled = !state.isPreparing,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(vertical = 15.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SpotlightAmber),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("prepare_karaoke_button")
            ) {
                Icon(Icons.Default.AutoFixHigh, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Prepare Karaoke Offline", style = MaterialTheme.typography.titleSmall)
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
