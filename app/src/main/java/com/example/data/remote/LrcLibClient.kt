package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
data class LrcLibEntry(
    val id: Long = 0L,
    val trackName: String = "",
    val artistName: String = "",
    val albumName: String? = null,
    val duration: Double? = null,
    val instrumental: Boolean = false,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null
)

sealed interface LyricsLookupResult {
    data class SyncedFound(
        val syncedLrc: String,
        val matchedTrack: String,
        val matchedArtist: String
    ) : LyricsLookupResult

    data class PlainFound(
        val plainText: String,
        val matchedTrack: String,
        val matchedArtist: String
    ) : LyricsLookupResult

    data class NotFound(val reason: String) : LyricsLookupResult
    data class Error(val message: String) : LyricsLookupResult
}

/**
 * Real HTTP client for LRCLIB (https://lrclib.net) — a free, open, no-API-key synced lyrics database
 * supporting Hindi (Devanagari/Hinglish) and English tracks.
 */
class LrcLibClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun searchBestLyrics(
        title: String,
        artist: String = "",
        durationSec: Int? = null
    ): LyricsLookupResult = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        if (cleanTitle.isBlank()) {
            return@withContext LyricsLookupResult.NotFound("Song title is required to search lyrics.")
        }

        // 1. Try exact match endpoint when artist is known
        if (cleanArtist.isNotBlank()) {
            val exactResult = runCatching { queryExact(cleanTitle, cleanArtist, durationSec) }.getOrNull()
            if (exactResult != null) {
                pickLyricsFromEntry(exactResult)?.let { return@withContext it }
            }
        }

        // 2. Fallback to broad search endpoint
        runCatching {
            val query = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
            val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Ajay-TheLegend Android Karaoke/1.0")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext LyricsLookupResult.Error("LRCLIB returned HTTP ${response.code}.")
                }
                val body = response.body?.string().orEmpty()
                val entries = json.decodeFromString<List<LrcLibEntry>>(body)
                if (entries.isEmpty()) {
                    return@withContext LyricsLookupResult.NotFound(
                        "No matching lyrics found on LRCLIB for \"$cleanTitle\"."
                    )
                }

                // Prefer synced lyrics closest in duration, otherwise plain lyrics
                val sorted = entries.sortedWith(
                    compareByDescending<LrcLibEntry> { !it.syncedLyrics.isNullOrBlank() }
                        .thenBy { entry ->
                            if (durationSec != null && entry.duration != null) {
                                kotlin.math.abs(entry.duration - durationSec)
                            } else {
                                0.0
                            }
                        }
                )
                for (entry in sorted) {
                    pickLyricsFromEntry(entry)?.let { return@withContext it }
                }
                LyricsLookupResult.NotFound("Found track entries on LRCLIB, but none contain lyrics text.")
            }
        }.getOrElse { err ->
            LyricsLookupResult.Error(
                "Could not reach LRCLIB (${err.localizedMessage ?: "network unavailable"}). You can still paste or import an LRC file offline."
            )
        }
    }

    suspend fun searchCandidates(query: String): Result<List<LrcLibEntry>> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext Result.success(emptyList())
        runCatching {
            val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                .addQueryParameter("q", clean)
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Ajay-TheLegend Android Karaoke/1.0")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val body = response.body?.string().orEmpty()
                json.decodeFromString<List<LrcLibEntry>>(body)
                    .filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() }
                    .take(12)
            }
        }
    }

    private fun queryExact(title: String, artist: String, durationSec: Int?): LrcLibEntry? {
        val urlBuilder = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
        if (durationSec != null && durationSec > 10) {
            urlBuilder.addQueryParameter("duration", durationSec.toString())
        }
        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", "Ajay-TheLegend Android Karaoke/1.0")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string().orEmpty()
            return json.decodeFromString<LrcLibEntry>(body)
        }
    }

    private fun pickLyricsFromEntry(entry: LrcLibEntry): LyricsLookupResult? {
        val synced = entry.syncedLyrics?.trim().orEmpty()
        if (synced.isNotBlank()) {
            return LyricsLookupResult.SyncedFound(
                syncedLrc = synced,
                matchedTrack = entry.trackName,
                matchedArtist = entry.artistName
            )
        }
        val plain = entry.plainLyrics?.trim().orEmpty()
        if (plain.isNotBlank()) {
            return LyricsLookupResult.PlainFound(
                plainText = plain,
                matchedTrack = entry.trackName,
                matchedArtist = entry.artistName
            )
        }
        return null
    }
}
