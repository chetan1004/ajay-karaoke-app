package com.example.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.max

@Serializable
data class LyricLine(
    val id: String = java.util.UUID.randomUUID().toString(),
    val startTimeMs: Long,
    val text: String
)

/**
 * Parses and formats LRC timestamped lyrics as well as plain-text lyrics (Hindi Devanagari & English).
 * Supports energy-aware draft timing estimation that avoids inventing lyrics in instrumental passages.
 */
object LrcParser {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val timestampRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parseLrc(rawLrc: String): List<LyricLine> {
        val parsed = mutableListOf<LyricLine>()
        val lines = rawLrc.lines()
        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            val matches = timestampRegex.findAll(trimmed).toList()
            if (matches.isEmpty()) continue
            val lyricText = timestampRegex.replace(trimmed, "").trim()
            if (lyricText.isEmpty()) continue
            for (match in matches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = match.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val startMs = (minutes * 60_000L) + (seconds * 1_000L) + millis
                parsed += LyricLine(startTimeMs = startMs, text = lyricText)
            }
        }
        return parsed.sortedBy { it.startTimeMs }
    }

    fun toLrcString(lines: List<LyricLine>): String {
        return lines.sortedBy { it.startTimeMs }.joinToString("\n") { line ->
            val totalMs = max(0L, line.startTimeMs)
            val minutes = totalMs / 60_000L
            val seconds = (totalMs % 60_000L) / 1_000L
            val centis = (totalMs % 1_000L) / 10L
            "[%02d:%02d.%02d]%s".format(minutes, seconds, centis, line.text)
        }
    }

    fun toJson(lines: List<LyricLine>): String = json.encodeToString(lines.sortedBy { it.startTimeMs })

    fun fromJson(rawJson: String): List<LyricLine> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<LyricLine>>(rawJson).sortedBy { it.startTimeMs }
        }.getOrDefault(emptyList())
    }

    /**
     * Distributes plain untimed lyric lines across active vocal regions (startMs..endMs).
     * Instrumental intros, interludes, and outros outside active regions are skipped
     * rather than filled with invented text.
     */
    fun estimateTimingForPlainText(
        plainText: String,
        durationMs: Long,
        activeRegionsMs: List<LongRange> = emptyList()
    ): List<LyricLine> {
        val nonEmpty = plainText.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[") }
        if (nonEmpty.isEmpty()) return emptyList()

        val safeDuration = max(durationMs, nonEmpty.size * 2_500L)
        val regions = if (activeRegionsMs.isNotEmpty()) {
            activeRegionsMs.filter { it.last > it.first + 500L }
        } else {
            // Default: leave a small intro and outro cushion when no energy profile is available
            val intro = (safeDuration * 0.08).toLong().coerceAtMost(12_000L)
            val outro = (safeDuration * 0.94).toLong().coerceAtLeast(intro + 2_000L)
            listOf(intro..outro)
        }

        val effectiveRegions = regions.ifEmpty { listOf(0L..safeDuration) }
        val totalActiveMs = effectiveRegions.sumOf { it.last - it.first }.coerceAtLeast(1_000L)

        // Allocate lines proportional to character weight within active vocal windows
        val weights = nonEmpty.map { line -> line.length.coerceAtLeast(8).toDouble() }
        val totalWeight = weights.sum().coerceAtLeast(1.0)

        var accumulatedActiveOffset = 0.0
        val result = mutableListOf<LyricLine>()
        for (i in nonEmpty.indices) {
            val targetActiveMs = (accumulatedActiveOffset / totalWeight * totalActiveMs).toLong()
            val mappedTimeMs = mapActiveOffsetToTimeline(targetActiveMs, effectiveRegions)
            result += LyricLine(startTimeMs = mappedTimeMs, text = nonEmpty[i])
            accumulatedActiveOffset += weights[i]
        }
        return result
    }

    private fun mapActiveOffsetToTimeline(offsetMs: Long, regions: List<LongRange>): Long {
        var remaining = offsetMs
        for (region in regions) {
            val span = region.last - region.first
            if (remaining <= span) {
                return region.first + remaining
            }
            remaining -= span
        }
        return regions.last().last
    }

    /**
     * Finds the index of the active lyric line at [positionMs], or -1 if currently in an intro/instrumental before the first line.
     */
    fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty() || positionMs < lines.first().startTimeMs) return -1
        var low = 0
        var high = lines.lastIndex
        var active = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].startTimeMs <= positionMs) {
                active = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return active
    }
}
