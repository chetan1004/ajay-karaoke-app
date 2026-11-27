package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

data class ExportResult(
    val localFile: File,
    val mediaStoreUri: Uri?,
    val isVideo: Boolean
)

/**
 * Watermark-free MP4 (H.264 + AAC) and M4A (AAC) export engine.
 *
 * Digitally renders the exact backing track + offset-aligned raw vocal + independent gains +
 * SchroederReverb + soft-knee limiter into AAC-LC (44.1 kHz stereo, 192 kbps) via MediaCodec,
 * then muxes with the silent CameraX H.264 video track via MediaExtractor + MediaMuxer.
 * Zero watermarks, logos, credits, or branded outros are added.
 */
class Mp4ExportEngine(private val context: Context) {

    suspend fun exportPerformance(
        backingWavFile: File,
        rawVocalWavFile: File,
        rawVideoFile: File?,
        mixParams: MixParameters,
        outputLocalFile: File,
        galleryDisplayName: String,
        onProgress: (Float, String) -> Unit
    ): ExportResult = withContext(Dispatchers.IO) {
        val backingInfo = WavUtils.readWavInfo(backingWavFile)
            ?: error("Backing track WAV is missing.")
        val vocalInfo = WavUtils.readWavInfo(rawVocalWavFile)
            ?: error("Raw vocal WAV is missing.")

        val sampleRate = WavUtils.STANDARD_SAMPLE_RATE
        val durationMs = min(backingInfo.durationMs, vocalInfo.durationMs)
            .coerceAtLeast(vocalInfo.durationMs)
            .coerceAtLeast(500L)
        val totalFrames = (durationMs * sampleRate) / 1000L

        val hasVideo = rawVideoFile != null && rawVideoFile.exists() && rawVideoFile.length() > 1024L
        outputLocalFile.parentFile?.mkdirs()
        if (outputLocalFile.exists()) outputLocalFile.delete()

        val tempAacFile = File(outputLocalFile.parentFile, "${outputLocalFile.nameWithoutExtension}_mix.m4a")
        if (tempAacFile.exists()) tempAacFile.delete()

        try {
            onProgress(0.05f, "Mixing vocals & backing track to AAC…")
            encodeMixedPcmToM4a(
                backingWavFile = backingWavFile,
                backingInfo = backingInfo,
                rawVocalWavFile = rawVocalWavFile,
                vocalInfo = vocalInfo,
                mixParams = mixParams,
                totalFrames = totalFrames,
                sampleRate = sampleRate,
                outputM4a = tempAacFile
            ) { frac ->
                val scaled = if (hasVideo) 0.05f + frac * 0.65f else 0.05f + frac * 0.85f
                onProgress(scaled, "Rendering studio mix (${(frac * 100).toInt()}%)…")
            }

            coroutineContext.ensureActive()

            if (hasVideo && rawVideoFile != null) {
                onProgress(0.72f, "Muxing H.264 video & mixed audio (no watermark)…")
                muxVideoAndMixedAudio(
                    videoFile = rawVideoFile,
                    mixedAudioM4a = tempAacFile,
                    outputMp4 = outputLocalFile
                ) { frac ->
                    onProgress(0.72f + frac * 0.20f, "Finalizing MP4 (${(frac * 100).toInt()}%)…")
                }
                tempAacFile.delete()
            } else {
                tempAacFile.renameTo(outputLocalFile)
            }

            coroutineContext.ensureActive()
            onProgress(0.94f, "Saving to device Gallery…")
            val mediaStoreUri = saveToMediaStore(
                sourceFile = outputLocalFile,
                displayName = galleryDisplayName,
                isVideo = hasVideo
            )
            onProgress(1.0f, "Export complete")

            ExportResult(
                localFile = outputLocalFile,
                mediaStoreUri = mediaStoreUri,
                isVideo = hasVideo
            )
        } finally {
            if (tempAacFile.exists() && tempAacFile.absolutePath != outputLocalFile.absolutePath) {
                tempAacFile.delete()
            }
        }
    }

    private suspend fun encodeMixedPcmToM4a(
        backingWavFile: File,
        backingInfo: WavInfo,
        rawVocalWavFile: File,
        vocalInfo: WavInfo,
        mixParams: MixParameters,
        totalFrames: Long,
        sampleRate: Int,
        outputM4a: File,
        onProgress: (Float) -> Unit
    ) {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(outputM4a.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var audioTrackIdx = -1

        val reverb = SchroederReverb(sampleRate)
        val reverbLR = FloatArray(2)
        val chunkFrames = 1024
        val backingShorts = ShortArray(chunkFrames * backingInfo.channels)
        val vocalShorts = ShortArray(chunkFrames)
        val mixShorts = ShortArray(chunkFrames * 2)
        val mixBytes = ByteArray(chunkFrames * 4)

        val offsetFrames = (mixParams.vocalOffsetMs.toLong() * sampleRate) / 1000L
        val vocalRateRatio = if (vocalInfo.sampleRate > 0) {
            vocalInfo.sampleRate.toDouble() / sampleRate.toDouble()
        } else {
            1.0
        }
        val backingRateRatio = if (backingInfo.sampleRate > 0) {
            backingInfo.sampleRate.toDouble() / sampleRate.toDouble()
        } else {
            1.0
        }

        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            RandomAccessFile(backingWavFile, "r").use { backingRaf ->
                RandomAccessFile(rawVocalWavFile, "r").use { vocalRaf ->
                    val bufferInfo = MediaCodec.BufferInfo()
                    var frameCursor = 0L
                    var inputDone = false
                    var outputDone = false

                    while (!outputDone) {
                        coroutineContext.ensureActive()

                        if (!inputDone) {
                            val inIdx = encoder.dequeueInputBuffer(10_000L)
                            if (inIdx >= 0) {
                                val inBuf = encoder.getInputBuffer(inIdx)!!
                                inBuf.clear()
                                if (frameCursor >= totalFrames) {
                                    encoder.queueInputBuffer(
                                        inIdx, 0, 0,
                                        (frameCursor * 1_000_000L) / sampleRate,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    val maxFramesByBuf = min(chunkFrames, inBuf.capacity() / 4)
                                    val framesThisChunk = min(maxFramesByBuf.toLong(), totalFrames - frameCursor).toInt()

                                    val backingStart = (frameCursor * backingRateRatio).toLong()
                                    val bRead = WavUtils.readFrames(
                                        backingRaf, backingInfo, backingStart, framesThisChunk, backingShorts
                                    )

                                    val vocalChunkStart = ((frameCursor - offsetFrames) * vocalRateRatio).toLong()
                                    vocalShorts.fill(0)
                                    val vRead = if (vocalChunkStart < vocalInfo.totalFrames) {
                                        val safeStart = max(0L, vocalChunkStart)
                                        val padLeading = (safeStart - vocalChunkStart).toInt().coerceIn(0, framesThisChunk)
                                        val toRead = (framesThisChunk - padLeading).coerceAtLeast(0)
                                        if (toRead > 0) {
                                            val tmp = ShortArray(toRead * vocalInfo.channels)
                                            val readCount = WavUtils.readFrames(vocalRaf, vocalInfo, safeStart, toRead, tmp)
                                            for (i in 0 until readCount) {
                                                vocalShorts[padLeading + i] = tmp[i * vocalInfo.channels]
                                            }
                                            padLeading + readCount
                                        } else {
                                            0
                                        }
                                    } else {
                                        0
                                    }

                                    for (f in 0 until framesThisChunk) {
                                        val bL = if (f < bRead) backingShorts[f * backingInfo.channels] / 32768f else 0f
                                        val bR = if (f < bRead) {
                                            val ch = if (backingInfo.channels >= 2) 1 else 0
                                            backingShorts[f * backingInfo.channels + ch] / 32768f
                                        } else {
                                            0f
                                        }

                                        val rawV = if (f < vRead) vocalShorts[f] / 32768f else 0f
                                        reverb.processMonoToStereo(
                                            drySample = rawV * mixParams.voiceGain,
                                            enabled = mixParams.reverbEnabled,
                                            wetMix = mixParams.reverbWet,
                                            outLeftRight = reverbLR
                                        )

                                        val outL = (bL * mixParams.musicGain) + reverbLR[0]
                                        val outR = (bR * mixParams.musicGain) + reverbLR[1]

                                        mixShorts[f * 2] = SchroederReverb.floatToPcm16(outL)
                                        mixShorts[f * 2 + 1] = SchroederReverb.floatToPcm16(outR)
                                    }

                                    val byteLen = framesThisChunk * 4
                                    ByteBuffer.wrap(mixBytes, 0, byteLen)
                                        .order(ByteOrder.LITTLE_ENDIAN)
                                        .asShortBuffer()
                                        .put(mixShorts, 0, framesThisChunk * 2)
                                    inBuf.put(mixBytes, 0, byteLen)

                                    val ptsUs = (frameCursor * 1_000_000L) / sampleRate
                                    encoder.queueInputBuffer(inIdx, 0, byteLen, ptsUs, 0)
                                    frameCursor += framesThisChunk
                                    onProgress((frameCursor.toFloat() / totalFrames.coerceAtLeast(1L)).coerceIn(0f, 1f))
                                }
                            }
                        }

                        val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                        when {
                            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                audioTrackIdx = muxer.addTrack(encoder.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                            outIdx >= 0 -> {
                                val outBuf = encoder.getOutputBuffer(outIdx)
                                if (outBuf != null && bufferInfo.size > 0 &&
                                    (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                    muxerStarted
                                ) {
                                    outBuf.position(bufferInfo.offset)
                                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                    muxer.writeSampleData(audioTrackIdx, outBuf, bufferInfo)
                                }
                                encoder.releaseOutputBuffer(outIdx, false)
                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    outputDone = true
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private suspend fun muxVideoAndMixedAudio(
        videoFile: File,
        mixedAudioM4a: File,
        outputMp4: File,
        onProgress: (Float) -> Unit
    ) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        val muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false

        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(mixedAudioM4a.absolutePath)

            var srcVideoTrack = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val fmt = videoExtractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    srcVideoTrack = i
                    videoFormat = fmt
                    break
                }
            }
            if (srcVideoTrack < 0 || videoFormat == null) {
                error("Silent camera recording does not contain a valid video track.")
            }

            var srcAudioTrack = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until audioExtractor.trackCount) {
                val fmt = audioExtractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    srcAudioTrack = i
                    audioFormat = fmt
                    break
                }
            }
            if (srcAudioTrack < 0 || audioFormat == null) {
                error("Encoded mixed AAC audio track could not be opened.")
            }

            videoExtractor.selectTrack(srcVideoTrack)
            audioExtractor.selectTrack(srcAudioTrack)

            // Preserve CameraX rotation metadata so portrait selfie videos play upright in Gallery & WhatsApp
            if (videoFormat.containsKey(MediaFormat.KEY_ROTATION)) {
                muxer.setOrientationHint(videoFormat.getInteger(MediaFormat.KEY_ROTATION))
            }

            val dstVideoTrack = muxer.addTrack(videoFormat)
            val dstAudioTrack = muxer.addTrack(audioFormat)
            muxer.start()
            muxerStarted = true

            val buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            val totalVideoUs = if (videoFormat.containsKey(MediaFormat.KEY_DURATION)) {
                videoFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }

            // Copy H.264 video frames verbatim (lossless, zero re-encode, zero watermark)
            var firstVideoPtsUs = -1L
            while (true) {
                coroutineContext.ensureActive()
                val size = videoExtractor.readSampleData(buffer, 0)
                if (size < 0) break
                val rawPts = videoExtractor.sampleTime
                if (firstVideoPtsUs < 0L) firstVideoPtsUs = rawPts
                info.offset = 0
                info.size = size
                info.presentationTimeUs = (rawPts - firstVideoPtsUs).coerceAtLeast(0L)
                @Suppress("DEPRECATION")
                info.flags = if ((videoExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }
                muxer.writeSampleData(dstVideoTrack, buffer, info)
                videoExtractor.advance()
                if (totalVideoUs > 0L) {
                    onProgress((info.presentationTimeUs.toFloat() / totalVideoUs).coerceIn(0f, 0.5f))
                }
            }

            // Copy mixed AAC audio samples aligned at t = 0
            while (true) {
                coroutineContext.ensureActive()
                val size = audioExtractor.readSampleData(buffer, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = audioExtractor.sampleTime.coerceAtLeast(0L)
                info.flags = 0
                muxer.writeSampleData(dstAudioTrack, buffer, info)
                audioExtractor.advance()
            }
            onProgress(1f)
        } finally {
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private fun saveToMediaStore(sourceFile: File, displayName: String, isVideo: Boolean): Uri? {
        val resolver = context.contentResolver
        val safeName = displayName.replace(Regex("""[^a-zA-Z0-9_\- ]"""), "").trim()
            .ifBlank { "Performance_${System.currentTimeMillis()}" }
        val ext = if (isVideo) "mp4" else "m4a"
        val mime = if (isVideo) "video/mp4" else "audio/mp4"
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$safeName.$ext")
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val relDir = if (isVideo) {
                    "${Environment.DIRECTORY_MOVIES}/Ajay-TheLegend"
                } else {
                    "${Environment.DIRECTORY_MUSIC}/Ajay-TheLegend"
                }
                put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val uri = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val complete = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, complete, null, null)
            }
            uri
        }.getOrElse {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }
}
