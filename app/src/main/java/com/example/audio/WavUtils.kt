package com.example.audio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class WavInfo(
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val dataOffset: Long,
    val dataSizeBytes: Long
) {
    val bytesPerFrame: Int get() = channels * (bitsPerSample / 8)
    val totalFrames: Long get() = if (bytesPerFrame > 0) dataSizeBytes / bytesPerFrame else 0L
    val durationMs: Long get() = if (sampleRate > 0) (totalFrames * 1000L) / sampleRate else 0L
}

object WavUtils {

    const val STANDARD_SAMPLE_RATE = 44_100

    fun writeWavHeader(
        raf: RandomAccessFile,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int = 16,
        dataSizeBytes: Long
    ) {
        val byteRate = sampleRate.toLong() * channels * (bitsPerSample / 8)
        val blockAlign = (channels * (bitsPerSample / 8)).toShort()
        val riffChunkSize = (36L + dataSizeBytes).coerceAtMost(0xFFFFFFFFL).toInt()
        val dataSizeInt = dataSizeBytes.coerceAtMost(0xFFFFFFFFL).toInt()

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(riffChunkSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // PCM fmt chunk size
        header.putShort(1) // AudioFormat = 1 (PCM)
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate.toInt())
        header.putShort(blockAlign)
        header.putShort(bitsPerSample.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSizeInt)

        raf.seek(0L)
        raf.write(header.array())
    }

    fun readWavInfo(file: File): WavInfo? {
        if (!file.exists() || file.length() < 44L) return null
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val riff = ByteArray(12)
                raf.readFully(riff)
                if (String(riff, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                    String(riff, 8, 4, Charsets.US_ASCII) != "WAVE"
                ) {
                    return null
                }

                var sampleRate = STANDARD_SAMPLE_RATE
                var channels = 2
                var bitsPerSample = 16
                var dataOffset = 44L
                var dataSize = 0L

                val chunkHeader = ByteArray(8)
                while (raf.filePointer + 8 <= raf.length()) {
                    raf.readFully(chunkHeader)
                    val chunkId = String(chunkHeader, 0, 4, Charsets.US_ASCII)
                    val chunkSize = ByteBuffer.wrap(chunkHeader, 4, 4)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .int.toLong() and 0xFFFFFFFFL

                    when (chunkId) {
                        "fmt " -> {
                            val fmtData = ByteArray(min(chunkSize, 16L).toInt())
                            raf.readFully(fmtData)
                            val bb = ByteBuffer.wrap(fmtData).order(ByteOrder.LITTLE_ENDIAN)
                            bb.short // format
                            channels = bb.short.toInt()
                            sampleRate = bb.int
                            bb.int // byteRate
                            bb.short // blockAlign
                            bitsPerSample = bb.short.toInt()
                            if (chunkSize > 16L) {
                                raf.seek(raf.filePointer + (chunkSize - 16L))
                            }
                        }
                        "data" -> {
                            dataOffset = raf.filePointer
                            dataSize = min(chunkSize, raf.length() - dataOffset)
                            break
                        }
                        else -> {
                            raf.seek(raf.filePointer + chunkSize)
                        }
                    }
                }
                WavInfo(
                    sampleRate = sampleRate,
                    channels = channels,
                    bitsPerSample = bitsPerSample,
                    dataOffset = dataOffset,
                    dataSizeBytes = dataSize
                )
            }
        }.getOrNull()
    }

    /**
     * Reads interleaved 16-bit PCM frames starting at [startFrame] into [outShorts].
     * Returns actual number of frames read.
     */
    fun readFrames(
        raf: RandomAccessFile,
        info: WavInfo,
        startFrame: Long,
        frameCount: Int,
        outShorts: ShortArray
    ): Int {
        if (startFrame < 0L || startFrame >= info.totalFrames || frameCount <= 0) return 0
        val availableFrames = min(frameCount.toLong(), info.totalFrames - startFrame).toInt()
        val byteOffset = info.dataOffset + startFrame * info.bytesPerFrame
        val byteCount = availableFrames * info.bytesPerFrame
        val buffer = ByteArray(byteCount)
        raf.seek(byteOffset)
        val readBytes = raf.read(buffer)
        if (readBytes <= 0) return 0
        val readFrames = readBytes / info.bytesPerFrame
        val sampleCount = readFrames * info.channels
        ByteBuffer.wrap(buffer, 0, sampleCount * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(outShorts, 0, sampleCount)
        return readFrames
    }

    /**
     * Extracts normalized waveform peaks (0f..1f) for visualization.
     */
    fun extractWaveformPeaks(file: File, barCount: Int = 64): List<Float> {
        val info = readWavInfo(file) ?: return List(barCount) { 0.15f }
        if (info.totalFrames <= 0L) return List(barCount) { 0.15f }
        val framesPerBar = max(1L, info.totalFrames / barCount)
        val peaks = MutableList(barCount) { 0f }
        val sampleWindow = min(framesPerBar, 2048L).toInt()
        val shortBuf = ShortArray(sampleWindow * info.channels)

        RandomAccessFile(file, "r").use { raf ->
            for (bar in 0 until barCount) {
                val startFrame = bar * framesPerBar
                val read = readFrames(raf, info, startFrame, sampleWindow, shortBuf)
                var maxAbs = 0
                val totalSamples = read * info.channels
                for (i in 0 until totalSamples) {
                    val v = abs(shortBuf[i].toInt())
                    if (v > maxAbs) maxAbs = v
                }
                peaks[bar] = (maxAbs / 32768f).coerceIn(0.06f, 1f)
            }
        }
        return peaks
    }

    /**
     * Detects active energy windows (ms ranges) in a WAV file so plain-text lyrics alignment
     * skips quiet instrumental intros/outros and long silent breaks.
     */
    fun detectActiveVocalRegionsMs(file: File, windowMs: Long = 500L): List<LongRange> {
        val info = readWavInfo(file) ?: return emptyList()
        if (info.totalFrames <= 0L || info.sampleRate <= 0) return emptyList()

        val framesPerWindow = ((info.sampleRate * windowMs) / 1000L).toInt().coerceAtLeast(256)
        val totalWindows = ((info.totalFrames + framesPerWindow - 1) / framesPerWindow).toInt()
        if (totalWindows <= 0) return emptyList()

        val rmsValues = FloatArray(totalWindows)
        val shortBuf = ShortArray(framesPerWindow * info.channels)
        var maxRms = 0f

        RandomAccessFile(file, "r").use { raf ->
            for (w in 0 until totalWindows) {
                val read = readFrames(raf, info, w.toLong() * framesPerWindow, framesPerWindow, shortBuf)
                if (read <= 0) continue
                var sumSq = 0.0
                val n = read * info.channels
                for (i in 0 until n) {
                    val norm = shortBuf[i] / 32768.0
                    sumSq += norm * norm
                }
                val rms = sqrt(sumSq / n).toFloat()
                rmsValues[w] = rms
                if (rms > maxRms) maxRms = rms
            }
        }

        if (maxRms < 0.01f) return listOf(0L..info.durationMs)
        val threshold = maxRms * 0.22f

        val rawRegions = mutableListOf<LongRange>()
        var inRegion = false
        var regionStartMs = 0L
        for (w in rmsValues.indices) {
            val active = rmsValues[w] >= threshold
            val timeMs = w * windowMs
            if (active && !inRegion) {
                inRegion = true
                regionStartMs = timeMs
            } else if (!active && inRegion) {
                inRegion = false
                if (timeMs - regionStartMs >= 1500L) {
                    rawRegions += regionStartMs..timeMs
                }
            }
        }
        if (inRegion) {
            val endMs = info.durationMs
            if (endMs - regionStartMs >= 1500L) {
                rawRegions += regionStartMs..endMs
            }
        }

        // Merge regions separated by brief pauses (< 2.5s)
        if (rawRegions.isEmpty()) return listOf(0L..info.durationMs)
        val merged = mutableListOf<LongRange>()
        var current = rawRegions.first()
        for (i in 1 until rawRegions.size) {
            val next = rawRegions[i]
            if (next.first - current.last < 2_500L) {
                current = current.first..next.last
            } else {
                merged += current
                current = next
            }
        }
        merged += current
        return merged
    }

    /**
     * Linearly resamples mono or stereo float samples from [srcRate] to [dstRate].
     */
    fun resampleLinearInterleaved(
        input: ShortArray,
        inputFrames: Int,
        channels: Int,
        srcRate: Int,
        dstRate: Int
    ): ShortArray {
        if (srcRate == dstRate || inputFrames <= 0) {
            return input.copyOf(inputFrames * channels)
        }
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val outFrames = max(1, (inputFrames / ratio).toInt())
        val output = ShortArray(outFrames * channels)

        for (outFrame in 0 until outFrames) {
            val srcPos = outFrame * ratio
            val idx0 = srcPos.toInt().coerceIn(0, inputFrames - 1)
            val idx1 = (idx0 + 1).coerceIn(0, inputFrames - 1)
            val frac = (srcPos - idx0).toFloat()
            for (ch in 0 until channels) {
                val s0 = input[idx0 * channels + ch].toFloat()
                val s1 = input[idx1 * channels + ch].toFloat()
                val interp = s0 + (s1 - s0) * frac
                output[outFrame * channels + ch] = interp.toInt().coerceIn(-32768, 32767).toShort()
            }
        }
        return output
    }
}
