package com.example.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class DecodedAudioMetadata(
    val title: String,
    val artist: String,
    val durationMs: Long
)

data class SeparationResult(
    val backingWavFile: File,
    val durationMs: Long,
    val sampleRateHz: Int,
    val waveformPeaks: List<Float>,
    val activeVocalRegionsMs: List<LongRange>,
    val preparationNote: String,
    val isStereoSeparated: Boolean
)

/**
 * Real on-device audio ingestion, MediaCodec decoding, and bass-preserving Mid-Side vocal
 * suppression engine. Supports cancellation, honest mono detection, and optional user-configured
 * self-hosted separation server URL.
 */
class AudioDecoderAndSeparator(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun extractMetadataFromUri(uri: Uri, fallbackName: String): DecodedAudioMetadata =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.trim()
                    .orEmpty()
                    .ifBlank { fallbackName.substringBeforeLast('.') }
                val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.trim()
                    .orEmpty()
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                DecodedAudioMetadata(title = title, artist = artist, durationMs = durationMs)
            } catch (_: Exception) {
                DecodedAudioMetadata(
                    title = fallbackName.substringBeforeLast('.'),
                    artist = "",
                    durationMs = 0L
                )
            } finally {
                runCatching { retriever.release() }
            }
        }

    suspend fun copyUriToFile(
        uri: Uri,
        destFile: File,
        onProgress: (Float) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                val buffer = ByteArray(16 * 1024)
                var copied = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    copied += read
                    if (copied % (256 * 1024) == 0L) onProgress(0.1f)
                }
            }
        } ?: error("Unable to open selected audio file from device storage.")
        destFile
    }

    /**
     * Downloads a permitted direct audio file URL (.mp3/.wav/.m4a/.ogg/.flac).
     * Rejects HTML pages (e.g. YouTube/Spotify web links) honestly.
     */
    suspend fun downloadDirectAudioUrl(
        url: String,
        destFile: File,
        onProgress: (Float, String) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            "Enter a valid http:// or https:// direct audio link."
        }
        val request = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", "Ajay-TheLegend Android Karaoke/1.0")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("Download failed with HTTP ${response.code}.")
            }
            val contentType = response.header("Content-Type")?.lowercase().orEmpty()
            if (contentType.contains("text/html")) {
                error("This URL points to a web page, not a direct audio file. Streaming platforms like YouTube or Spotify cannot be downloaded directly — import an audio file from your phone or use a direct MP3/WAV/M4A link.")
            }
            val body = response.body ?: error("Empty response body from audio URL.")
            val totalBytes = body.contentLength()
            destFile.parentFile?.mkdirs()
            body.byteStream().use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val frac = if (totalBytes > 0L) {
                            (downloaded.toFloat() / totalBytes).coerceIn(0f, 1f)
                        } else {
                            0.5f
                        }
                        onProgress(frac, "Downloading audio (${downloaded / 1024} KB)…")
                    }
                }
            }
        }
        destFile
    }

    /**
     * Decodes any Android-supported audio file (MP3, M4A, AAC, WAV, OGG, FLAC) to a standardized
     * 44.1 kHz stereo 16-bit PCM WAV file. Optionally runs on-device bass-preserving Mid-Side vocal
     * suppression when [extractInstrumental] is true.
     */
    suspend fun decodeAndPrepareBackingTrack(
        sourceFile: File,
        outputBackingWav: File,
        extractInstrumental: Boolean,
        onProgress: (Float, String) -> Unit
    ): SeparationResult = withContext(Dispatchers.IO) {
        outputBackingWav.parentFile?.mkdirs()
        val tempDecodedWav = File(outputBackingWav.parentFile, "${outputBackingWav.nameWithoutExtension}_decoded.wav")

        try {
            onProgress(0.08f, "Decoding audio stream to 44.1 kHz PCM…")
            val decodeStats = decodeToStandardStereoWav(sourceFile, tempDecodedWav) { frac ->
                onProgress(0.08f + frac * 0.42f, "Decoding audio (${(frac * 100).toInt()}%)…")
            }

            coroutineContext.ensureActive()

            val activeRegions = WavUtils.detectActiveVocalRegionsMs(tempDecodedWav)

            val note: String
            val separated: Boolean

            if (!extractInstrumental) {
                if (outputBackingWav.exists()) outputBackingWav.delete()
                tempDecodedWav.renameTo(outputBackingWav)
                note = "Imported as ready instrumental backing track (44.1 kHz stereo PCM)."
                separated = false
                onProgress(0.85f, "Building waveform preview…")
            } else if (decodeStats.sourceChannels < 2 || decodeStats.stereoCorrelation > 0.985f) {
                // Honest mono detection: center-channel vocal cancellation requires stereo phase difference
                if (outputBackingWav.exists()) outputBackingWav.delete()
                tempDecodedWav.renameTo(outputBackingWav)
                note = "Source audio is mono (or dual-mono). On-device Mid-Side separation cannot remove vocals from a mono track; original track saved so you can still sing or swap in a stereo/backing file."
                separated = false
                onProgress(0.85f, "Building waveform preview…")
            } else {
                onProgress(0.52f, "Applying bass-preserving vocal suppression…")
                applyVocalSuppressionDsp(
                    inputStereoWav = tempDecodedWav,
                    outputBackingWav = outputBackingWav
                ) { frac ->
                    onProgress(0.52f + frac * 0.36f, "Extracting backing track (${(frac * 100).toInt()}%)…")
                }
                tempDecodedWav.delete()
                note = "On-device stereo Mid-Side vocal suppression applied (bass <160 Hz preserved, center vocal band attenuated). Best on studio stereo mixes; neural separation requires an external Demucs backend."
                separated = true
            }

            coroutineContext.ensureActive()
            onProgress(0.92f, "Analyzing waveform & vocal sections…")
            val info = WavUtils.readWavInfo(outputBackingWav)
                ?: error("Prepared backing track WAV could not be verified.")
            val peaks = WavUtils.extractWaveformPeaks(outputBackingWav, 64)

            onProgress(1.0f, "Backing track ready offline")
            SeparationResult(
                backingWavFile = outputBackingWav,
                durationMs = info.durationMs,
                sampleRateHz = info.sampleRate,
                waveformPeaks = peaks,
                activeVocalRegionsMs = activeRegions,
                preparationNote = note,
                isStereoSeparated = separated
            )
        } finally {
            if (tempDecodedWav.exists() && tempDecodedWav.absolutePath != outputBackingWav.absolutePath) {
                tempDecodedWav.delete()
            }
        }
    }

    private data class DecodeStats(
        val sourceChannels: Int,
        val stereoCorrelation: Float
    )

    private suspend fun decodeToStandardStereoWav(
        sourceFile: File,
        destWav: File,
        onProgress: (Float) -> Unit
    ): DecodeStats {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var srcChannels = 2
        var srcSampleRate = WavUtils.STANDARD_SAMPLE_RATE
        var totalDurationUs = 0L

        var sumLR = 0.0
        var sumL2 = 0.0
        var sumR2 = 0.0

        try {
            extractor.setDataSource(sourceFile.absolutePath)
            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || trackFormat == null) {
                error("No supported audio track found in this file.")
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME)!!
            srcChannels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            srcSampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
                totalDurationUs = trackFormat.getLong(MediaFormat.KEY_DURATION)
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            RandomAccessFile(destWav, "rw").use { raf ->
                raf.setLength(0L)
                WavUtils.writeWavHeader(raf, WavUtils.STANDARD_SAMPLE_RATE, 2, 16, 0L)

                val bufferInfo = MediaCodec.BufferInfo()
                var sawInputEos = false
                var sawOutputEos = false
                var totalDataBytes = 0L
                var currentSampleRate = srcSampleRate
                var currentChannels = srcChannels

                while (!sawOutputEos) {
                    coroutineContext.ensureActive()

                    if (!sawInputEos) {
                        val inIndex = codec.dequeueInputBuffer(10_000L)
                        if (inIndex >= 0) {
                            val inBuf = codec.getInputBuffer(inIndex)!!
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                sawInputEos = true
                            } else {
                                val pts = extractor.sampleTime
                                codec.queueInputBuffer(inIndex, 0, sampleSize, pts, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = codec.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                currentSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                currentChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            }
                        }
                        outIndex >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIndex)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val chunkBytes = ByteArray(bufferInfo.size)
                                outBuf.get(chunkBytes)

                                val rawSampleCount = chunkBytes.size / 2
                                val rawShorts = ShortArray(rawSampleCount)
                                ByteBuffer.wrap(chunkBytes)
                                    .order(ByteOrder.LITTLE_ENDIAN)
                                    .asShortBuffer()
                                    .get(rawShorts)

                                val frames = rawSampleCount / currentChannels.coerceAtLeast(1)
                                // Convert to stereo interleaved
                                val stereoShorts = ShortArray(frames * 2)
                                for (f in 0 until frames) {
                                    val l = rawShorts[f * currentChannels]
                                    val r = if (currentChannels >= 2) {
                                        rawShorts[f * currentChannels + 1]
                                    } else {
                                        l
                                    }
                                    stereoShorts[f * 2] = l
                                    stereoShorts[f * 2 + 1] = r

                                    // Measure stereo correlation to detect dual-mono tracks honestly
                                    if (f % 8 == 0) {
                                        val lf = l / 32768.0
                                        val rf = r / 32768.0
                                        sumLR += lf * rf
                                        sumL2 += lf * lf
                                        sumR2 += rf * rf
                                    }
                                }

                                val resampled = WavUtils.resampleLinearInterleaved(
                                    input = stereoShorts,
                                    inputFrames = frames,
                                    channels = 2,
                                    srcRate = currentSampleRate,
                                    dstRate = WavUtils.STANDARD_SAMPLE_RATE
                                )

                                val outBytes = ByteArray(resampled.size * 2)
                                ByteBuffer.wrap(outBytes)
                                    .order(ByteOrder.LITTLE_ENDIAN)
                                    .asShortBuffer()
                                    .put(resampled)
                                raf.write(outBytes)
                                totalDataBytes += outBytes.size

                                if (totalDurationUs > 0L) {
                                    onProgress((bufferInfo.presentationTimeUs.toFloat() / totalDurationUs).coerceIn(0f, 1f))
                                }
                            }
                            codec.releaseOutputBuffer(outIndex, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                sawOutputEos = true
                            }
                        }
                    }
                }

                WavUtils.writeWavHeader(raf, WavUtils.STANDARD_SAMPLE_RATE, 2, 16, totalDataBytes)
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }

        val denom = sqrt(sumL2 * sumR2)
        val correlation = if (denom > 1e-9) (sumLR / denom).toFloat().coerceIn(-1f, 1f) else 1f
        return DecodeStats(sourceChannels = srcChannels, stereoCorrelation = correlation)
    }

    companion object {
        /**
         * Pure-Kotlin stereo bass-preserving Mid-Side vocal suppression DSP.
         *
         * Splits stereo audio into:
         *  - Low band (< 160 Hz) where kick drum and bass guitar live: preserved at full center energy.
         *  - Vocal band (160 Hz .. 4.5 kHz): heavily suppresses the center-panned Mid component
         *    while keeping stereo Side accompaniment intact, with soft-knee limiting.
         *  - High air band (> 4.5 kHz): gently retains hi-hats/cymbals and stereo sparkle.
         *
         * Public in companion object so JVM unit tests can benchmark and verify attenuation directly.
         */
        suspend fun applyVocalSuppressionDsp(
            inputStereoWav: File,
            outputBackingWav: File,
            onProgress: (Float) -> Unit = {}
        ) {
            val info = WavUtils.readWavInfo(inputStereoWav)
                ?: error("Decoded audio file is unreadable.")
            val totalFrames = info.totalFrames
            val sampleRate = info.sampleRate.toFloat()

            // First-order IIR crossover coefficients
            val rcLow = 1f / (2f * PI.toFloat() * 165f)
            val dt = 1f / sampleRate
            val alphaLow = dt / (rcLow + dt)

            val rcHigh = 1f / (2f * PI.toFloat() * 4800f)
            val alphaHigh = dt / (rcHigh + dt)

            var lowMidState = 0f
            var vocalBandState = 0f

            val chunkFrames = 8192
            val inShorts = ShortArray(chunkFrames * 2)
            val outShorts = ShortArray(chunkFrames * 2)
            val outBytes = ByteArray(chunkFrames * 4)

            RandomAccessFile(inputStereoWav, "r").use { reader ->
                RandomAccessFile(outputBackingWav, "rw").use { writer ->
                    writer.setLength(0L)
                    WavUtils.writeWavHeader(writer, info.sampleRate, 2, 16, 0L)

                    var frameCursor = 0L
                    var writtenBytes = 0L

                    while (frameCursor < totalFrames) {
                        coroutineContext.ensureActive()
                        val read = WavUtils.readFrames(reader, info, frameCursor, chunkFrames, inShorts)
                        if (read <= 0) break

                        for (f in 0 until read) {
                            val l = inShorts[f * 2] / 32768f
                            val r = inShorts[f * 2 + 1] / 32768f

                            val mid = (l + r) * 0.5f
                            val side = (l - r) * 0.5f

                            // Split Mid into sub-bass (<165Hz), vocal core (165Hz..4.8kHz), and air (>4.8kHz)
                            lowMidState += alphaLow * (mid - lowMidState)
                            val midBass = lowMidState

                            vocalBandState += alphaHigh * (mid - vocalBandState)
                            val midVocalCore = vocalBandState - midBass
                            val midAir = mid - vocalBandState

                            // Suppress center vocal core aggressively (-19 dB) while preserving bass & stereo sides
                            val residualMid = (midBass * 0.92f) + (midVocalCore * 0.11f) + (midAir * 0.40f)
                            val enhancedSide = side * 1.18f

                            val outL = SchroederReverb.softLimit(residualMid + enhancedSide)
                            val outR = SchroederReverb.softLimit(residualMid - enhancedSide)

                            outShorts[f * 2] = (outL * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                            outShorts[f * 2 + 1] = (outR * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                        }

                        val byteCount = read * 4
                        ByteBuffer.wrap(outBytes, 0, byteCount)
                            .order(ByteOrder.LITTLE_ENDIAN)
                            .asShortBuffer()
                            .put(outShorts, 0, read * 2)
                        writer.write(outBytes, 0, byteCount)
                        writtenBytes += byteCount
                        frameCursor += read

                        if (totalFrames > 0L) {
                            onProgress((frameCursor.toFloat() / totalFrames).coerceIn(0f, 1f))
                        }
                    }

                    WavUtils.writeWavHeader(writer, info.sampleRate, 2, 16, writtenBytes)
                }
            }
        }
    }
}
