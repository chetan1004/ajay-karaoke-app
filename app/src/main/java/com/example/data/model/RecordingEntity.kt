package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recordings")
data class RecordingEntity(
    @PrimaryKey val id: String,
    val songId: String,
    val songTitle: String,
    val songArtist: String,
    val createdAt: Long = System.currentTimeMillis(),
    val durationMs: Long = 0L,
    val isVideoMode: Boolean = true,
    val rawVocalPath: String = "",
    val rawVideoPath: String = "",
    val backingTrackPath: String = "",
    val exportedFilePath: String = "",
    val exportedMediaStoreUri: String = "",
    val voiceGain: Float = 1.0f,
    val musicGain: Float = 0.85f,
    val vocalOffsetMs: Int = 0,
    val reverbEnabled: Boolean = true,
    val reverbWet: Float = 0.24f,
    val audioRouteSummary: String = "",
    val measuredStartSyncMs: Long = 0L,
    val measuredEndDriftMs: Long = 0L,
    val sampleRateHz: Int = 44100
)
