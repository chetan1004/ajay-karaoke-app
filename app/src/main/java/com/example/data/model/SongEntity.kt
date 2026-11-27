package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class SongSourceType {
    LOCAL_FULL_SONG,
    LOCAL_INSTRUMENTAL,
    DIRECT_URL
}

enum class PreparationStatus {
    READY,
    PREPARING,
    NEEDS_PREP,
    FAILED
}

enum class LyricsSourceType {
    LRCLIB_SYNCED,
    LRCLIB_PLAIN_ALIGNED,
    LRC_IMPORTED,
    MANUAL,
    NONE
}

@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val language: String = "Hindi",
    val durationMs: Long = 0L,
    val sourceType: String = SongSourceType.LOCAL_FULL_SONG.name,
    val originalAudioPath: String = "",
    val backingTrackPath: String = "",
    val lyricsJson: String = "[]",
    val lyricsSource: String = LyricsSourceType.NONE.name,
    val preparationStatus: String = PreparationStatus.NEEDS_PREP.name,
    val preparationNote: String = "",
    val waveformPeaksJson: String = "[]",
    val sampleRateHz: Int = 44100,
    val createdAt: Long = System.currentTimeMillis(),
    val lastSungAt: Long = 0L
) {
    val parsedLyrics: List<LyricLine>
        get() = LrcParser.fromJson(lyricsJson)

    val isReadyOffline: Boolean
        get() = preparationStatus == PreparationStatus.READY.name && backingTrackPath.isNotBlank()
}
