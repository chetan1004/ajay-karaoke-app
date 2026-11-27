package com.example.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.example.data.local.KaraokeDao
import com.example.data.model.LyricLine
import com.example.data.model.LrcParser
import com.example.data.model.RecordingEntity
import com.example.data.model.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class KaraokeRepository(
    private val context: Context,
    private val dao: KaraokeDao
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("ajay_studio_prefs", Context.MODE_PRIVATE)

    val songsDir: File = File(context.filesDir, "karaoke/songs").apply { mkdirs() }
    val recordingsDir: File = File(context.filesDir, "karaoke/recordings").apply { mkdirs() }
    val exportsDir: File = File(context.filesDir, "karaoke/exports").apply { mkdirs() }

    fun observeSongs(query: String): Flow<List<SongEntity>> {
        return if (query.isBlank()) dao.observeAllSongs() else dao.searchSongs(query.trim())
    }

    fun observeSong(songId: String): Flow<SongEntity?> = dao.observeSong(songId)

    suspend fun getSong(songId: String): SongEntity? = dao.getSongById(songId)

    suspend fun saveSong(song: SongEntity) = dao.upsertSong(song)

    suspend fun updateSongLyrics(
        songId: String,
        lines: List<LyricLine>,
        sourceType: String
    ) {
        val current = dao.getSongById(songId) ?: return
        dao.upsertSong(
            current.copy(
                lyricsJson = LrcParser.toJson(lines),
                lyricsSource = sourceType
            )
        )
    }

    suspend fun markSongSung(songId: String) = dao.markSongSung(songId)

    suspend fun deleteSongAndFiles(song: SongEntity) = withContext(Dispatchers.IO) {
        dao.deleteSong(song.id)
        if (song.originalAudioPath.isNotBlank()) File(song.originalAudioPath).delete()
        if (song.backingTrackPath.isNotBlank()) File(song.backingTrackPath).delete()
        File(songsDir, song.id).deleteRecursively()
    }

    fun observeRecordings(): Flow<List<RecordingEntity>> = dao.observeAllRecordings()

    fun observeRecording(recordingId: String): Flow<RecordingEntity?> = dao.observeRecording(recordingId)

    suspend fun getRecording(recordingId: String): RecordingEntity? = dao.getRecordingById(recordingId)

    suspend fun saveRecording(recording: RecordingEntity) = dao.upsertRecording(recording)

    suspend fun deleteRecordingAndFiles(recording: RecordingEntity) = withContext(Dispatchers.IO) {
        dao.deleteRecording(recording.id)
        if (recording.rawVocalPath.isNotBlank()) File(recording.rawVocalPath).delete()
        if (recording.rawVideoPath.isNotBlank()) File(recording.rawVideoPath).delete()
        if (recording.exportedFilePath.isNotBlank()) File(recording.exportedFilePath).delete()
        File(recordingsDir, recording.id).deleteRecursively()
    }

    fun getDefaultLatencyOffsetMs(): Int = prefs.getInt(KEY_DEFAULT_OFFSET_MS, 0)

    fun setDefaultLatencyOffsetMs(offsetMs: Int) {
        prefs.edit().putInt(KEY_DEFAULT_OFFSET_MS, offsetMs.coerceIn(-500, 500)).apply()
    }

    fun getCustomSeparationEndpoint(): String = prefs.getString(KEY_CUSTOM_SEP_URL, "") ?: ""

    fun setCustomSeparationEndpoint(url: String) {
        prefs.edit().putString(KEY_CUSTOM_SEP_URL, url.trim()).apply()
    }

    suspend fun computeStorageUsageBytes(): Long = withContext(Dispatchers.IO) {
        val root = File(context.filesDir, "karaoke")
        if (!root.exists()) return@withContext 0L
        root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    companion object {
        private const val KEY_DEFAULT_OFFSET_MS = "default_latency_offset_ms"
        private const val KEY_CUSTOM_SEP_URL = "custom_separation_endpoint"
    }
}
