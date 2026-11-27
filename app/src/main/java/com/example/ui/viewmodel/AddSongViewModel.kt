package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.KaraokeApp
import com.example.data.model.LrcParser
import com.example.data.model.LyricsSourceType
import com.example.data.model.PreparationStatus
import com.example.data.model.SongEntity
import com.example.data.model.SongSourceType
import com.example.data.remote.LyricsLookupResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

enum class AudioInputMode {
    LOCAL_FILE,
    DIRECT_URL
}

data class AddSongUiState(
    val inputMode: AudioInputMode = AudioInputMode.LOCAL_FILE,
    val selectedUri: Uri? = null,
    val selectedFileName: String = "",
    val directUrl: String = "",
    val title: String = "",
    val artist: String = "",
    val language: String = "Hindi",
    val extractInstrumental: Boolean = true,
    val autoFetchLyrics: Boolean = true,
    val manualLyricsInput: String = "",
    val isPreparing: Boolean = false,
    val progress: Float = 0f,
    val progressMessage: String = "",
    val errorMessage: String? = null,
    val lyricsStatusMessage: String? = null,
    val completedSongId: String? = null
)

class AddSongViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as KaraokeApp
    private val repository = app.repository
    private val separator = app.separator
    private val lrcLibClient = app.lrcLibClient
    private val json = Json { encodeDefaults = true }

    private val _uiState = MutableStateFlow(AddSongUiState())
    val uiState: StateFlow<AddSongUiState> = _uiState.asStateFlow()

    private var preparationJob: Job? = null

    fun setInputMode(mode: AudioInputMode) {
        _uiState.update { it.copy(inputMode = mode, errorMessage = null) }
    }

    fun onAudioFilePicked(uri: Uri) {
        val fileName = resolveFileName(uri)
        _uiState.update {
            it.copy(
                selectedUri = uri,
                selectedFileName = fileName,
                errorMessage = null
            )
        }
        viewModelScope.launch {
            val meta = separator.extractMetadataFromUri(uri, fileName)
            _uiState.update { current ->
                current.copy(
                    title = current.title.ifBlank { meta.title },
                    artist = current.artist.ifBlank { meta.artist }
                )
            }
        }
    }

    fun onLyricsFilePicked(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val content = runCatching {
                app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull().orEmpty()
            if (content.isNotBlank()) {
                _uiState.update {
                    it.copy(
                        manualLyricsInput = content,
                        lyricsStatusMessage = "Loaded lyrics file (${content.lines().count { l -> l.isNotBlank() }} lines)."
                    )
                }
            }
        }
    }

    fun updateDirectUrl(url: String) = _uiState.update { it.copy(directUrl = url, errorMessage = null) }
    fun updateTitle(title: String) = _uiState.update { it.copy(title = title, errorMessage = null) }
    fun updateArtist(artist: String) = _uiState.update { it.copy(artist = artist) }
    fun updateLanguage(language: String) = _uiState.update { it.copy(language = language) }
    fun setExtractInstrumental(enabled: Boolean) = _uiState.update { it.copy(extractInstrumental = enabled) }
    fun setAutoFetchLyrics(enabled: Boolean) = _uiState.update { it.copy(autoFetchLyrics = enabled) }
    fun updateManualLyrics(text: String) = _uiState.update { it.copy(manualLyricsInput = text) }

    fun startPreparation() {
        val state = _uiState.value
        val hasAudio = when (state.inputMode) {
            AudioInputMode.LOCAL_FILE -> state.selectedUri != null
            AudioInputMode.DIRECT_URL -> state.directUrl.isNotBlank()
        }
        if (!hasAudio) {
            _uiState.update {
                it.copy(errorMessage = "Choose an audio file from your phone or enter a direct MP3/WAV/M4A link first.")
            }
            return
        }
        val cleanTitle = state.title.trim().ifBlank {
            state.selectedFileName.substringBeforeLast('.').ifBlank { "Untitled Song" }
        }

        preparationJob?.cancel()
        preparationJob = viewModelScope.launch {
            val songId = UUID.randomUUID().toString()
            val songFolder = File(repository.songsDir, songId).apply { mkdirs() }
            val originalCopy = File(songFolder, "source_audio.bin")
            val backingWav = File(songFolder, "backing.wav")

            _uiState.update {
                it.copy(
                    isPreparing = true,
                    progress = 0.02f,
                    progressMessage = "Preparing song workspace…",
                    errorMessage = null,
                    lyricsStatusMessage = null,
                    completedSongId = null
                )
            }

            try {
                // Step 1: Acquire audio file locally
                when (state.inputMode) {
                    AudioInputMode.LOCAL_FILE -> {
                        val uri = state.selectedUri!!
                        _uiState.update { it.copy(progress = 0.05f, progressMessage = "Importing audio into offline library…") }
                        separator.copyUriToFile(uri, originalCopy)
                    }
                    AudioInputMode.DIRECT_URL -> {
                        separator.downloadDirectAudioUrl(state.directUrl, originalCopy) { frac, msg ->
                            _uiState.update { it.copy(progress = 0.02f + frac * 0.18f, progressMessage = msg) }
                        }
                    }
                }

                // Step 2: Decode to 44.1 kHz stereo WAV and optionally apply on-device Mid-Side vocal suppression
                val sepResult = separator.decodeAndPrepareBackingTrack(
                    sourceFile = originalCopy,
                    outputBackingWav = backingWav,
                    extractInstrumental = state.extractInstrumental
                ) { frac, msg ->
                    val scaled = 0.20f + frac * 0.62f
                    _uiState.update { it.copy(progress = scaled, progressMessage = msg) }
                }

                // Step 3: Resolve timed draft lyrics (manual LRC/text OR automatic LRCLIB synced lookup)
                _uiState.update { it.copy(progress = 0.85f, progressMessage = "Preparing timed draft lyrics…") }
                var resolvedLines = emptyList<com.example.data.model.LyricLine>()
                var lyricsSource = LyricsSourceType.NONE
                var lyricsNote = ""

                val pasted = state.manualLyricsInput.trim()
                if (pasted.isNotBlank()) {
                    val parsedLrc = LrcParser.parseLrc(pasted)
                    if (parsedLrc.isNotEmpty()) {
                        resolvedLines = parsedLrc
                        lyricsSource = LyricsSourceType.LRC_IMPORTED
                        lyricsNote = "Imported ${parsedLrc.size} timestamped LRC lines."
                    } else {
                        resolvedLines = LrcParser.estimateTimingForPlainText(
                            plainText = pasted,
                            durationMs = sepResult.durationMs,
                            activeRegionsMs = sepResult.activeVocalRegionsMs
                        )
                        lyricsSource = LyricsSourceType.MANUAL
                        lyricsNote = "Aligned ${resolvedLines.size} plain lyric lines to detected vocal sections. Review or tap-sync if needed."
                    }
                } else if (state.autoFetchLyrics) {
                    val durationSec = (sepResult.durationMs / 1000L).toInt().takeIf { it > 10 }
                    when (val lookup = lrcLibClient.searchBestLyrics(cleanTitle, state.artist.trim(), durationSec)) {
                        is LyricsLookupResult.SyncedFound -> {
                            resolvedLines = LrcParser.parseLrc(lookup.syncedLrc)
                            lyricsSource = LyricsSourceType.LRCLIB_SYNCED
                            lyricsNote = "Synced lyrics loaded from LRCLIB (${lookup.matchedTrack} — ${lookup.matchedArtist})."
                        }
                        is LyricsLookupResult.PlainFound -> {
                            resolvedLines = LrcParser.estimateTimingForPlainText(
                                plainText = lookup.plainText,
                                durationMs = sepResult.durationMs,
                                activeRegionsMs = sepResult.activeVocalRegionsMs
                            )
                            lyricsSource = LyricsSourceType.LRCLIB_PLAIN_ALIGNED
                            lyricsNote = "Draft lyrics from LRCLIB auto-timed to vocal sections (${resolvedLines.size} lines). Tap-sync to refine."
                        }
                        is LyricsLookupResult.NotFound -> {
                            lyricsSource = LyricsSourceType.NONE
                            lyricsNote = lookup.reason
                        }
                        is LyricsLookupResult.Error -> {
                            lyricsSource = LyricsSourceType.NONE
                            lyricsNote = lookup.message
                        }
                    }
                }

                // Step 4: Persist SongEntity offline in Room
                _uiState.update { it.copy(progress = 0.96f, progressMessage = "Saving prepared song offline…") }
                val sourceType = when {
                    state.inputMode == AudioInputMode.DIRECT_URL -> SongSourceType.DIRECT_URL
                    state.extractInstrumental -> SongSourceType.LOCAL_FULL_SONG
                    else -> SongSourceType.LOCAL_INSTRUMENTAL
                }

                val combinedNote = listOf(sepResult.preparationNote, lyricsNote)
                    .filter { it.isNotBlank() }
                    .joinToString("\n")

                val song = SongEntity(
                    id = songId,
                    title = cleanTitle,
                    artist = state.artist.trim().ifBlank { "Personal Library" },
                    language = state.language,
                    durationMs = sepResult.durationMs,
                    sourceType = sourceType.name,
                    originalAudioPath = originalCopy.absolutePath,
                    backingTrackPath = sepResult.backingWavFile.absolutePath,
                    lyricsJson = LrcParser.toJson(resolvedLines),
                    lyricsSource = lyricsSource.name,
                    preparationStatus = PreparationStatus.READY.name,
                    preparationNote = combinedNote,
                    waveformPeaksJson = json.encodeToString(sepResult.waveformPeaks),
                    sampleRateHz = sepResult.sampleRateHz
                )
                repository.saveSong(song)

                _uiState.update {
                    it.copy(
                        isPreparing = false,
                        progress = 1f,
                        progressMessage = "Ready for offline singing!",
                        lyricsStatusMessage = lyricsNote.ifBlank { null },
                        completedSongId = songId
                    )
                }
            } catch (_: CancellationException) {
                songFolder.deleteRecursively()
                _uiState.update {
                    it.copy(
                        isPreparing = false,
                        progress = 0f,
                        progressMessage = "",
                        errorMessage = "Preparation cancelled."
                    )
                }
            } catch (e: Exception) {
                songFolder.deleteRecursively()
                _uiState.update {
                    it.copy(
                        isPreparing = false,
                        progress = 0f,
                        progressMessage = "",
                        errorMessage = e.localizedMessage ?: "Failed to prepare song audio."
                    )
                }
            }
        }
    }

    fun cancelPreparation() {
        preparationJob?.cancel()
        preparationJob = null
    }

    fun resetForAnotherSong() {
        preparationJob?.cancel()
        _uiState.value = AddSongUiState()
    }

    private fun resolveFileName(uri: Uri): String {
        return runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "audio_file"
    }
}
