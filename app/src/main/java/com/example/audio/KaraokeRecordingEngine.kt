package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.sqrt

data class RecordingTelemetry(
    val isRecording: Boolean = false,
    val playbackPositionMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val vocalLevelNormalized: Float = 0f,
    val vocalDbFs: Float = -60f,
    val isClipping: Boolean = false,
    val routedInputName: String = "",
    val error: String? = null
)

data class RecordingSessionResult(
    val rawVocalWavFile: File,
    val durationMs: Long,
    val sampleRateHz: Int,
    val measuredStartSyncMs: Long,
    val measuredEndDriftMs: Long,
    val routedInputName: String
)

/**
 * Dual-thread synchronized karaoke recording engine:
 *  - Playback thread streams backing track WAV directly to headphones via low-latency AudioTrack.
 *  - Capture thread owns the microphone exclusively via AudioRecord (CameraX runs video-only with
 *    audio disabled so the voice is never captured or mixed twice), writing raw uncompressed
 *    44.1 kHz mono 16-bit PCM to [rawVocalWavFile].
 *  - Records monotonic timestamps to measure start sync delta and end-of-take drift honestly.
 */
class KaraokeRecordingEngine {

    private val _telemetry = MutableStateFlow(RecordingTelemetry())
    val telemetry: StateFlow<RecordingTelemetry> = _telemetry.asStateFlow()

    private val running = AtomicBoolean(false)
    private var playbackThread: Thread? = null
    private var captureThread: Thread? = null

    private val playbackStartNano = AtomicLong(0L)
    private val captureStartNano = AtomicLong(0L)
    private val playedFrames = AtomicLong(0L)
    private val capturedFrames = AtomicLong(0L)

    @Volatile
    private var currentSampleRate = WavUtils.STANDARD_SAMPLE_RATE

    @Volatile
    private var currentVocalFile: File? = null

    @Volatile
    private var routedMicLabel: String = ""

    @Volatile
    private var onPlaybackCompletedCallback: (() -> Unit)? = null

    @SuppressLint("MissingPermission")
    fun startSession(
        backingWavFile: File,
        rawVocalWavFile: File,
        preferredInputDevice: AudioDeviceInfo?,
        onNaturalTrackEnd: () -> Unit
    ): Result<Unit> {
        if (running.get()) return Result.failure(IllegalStateException("Recording already active."))
        val wavInfo = WavUtils.readWavInfo(backingWavFile)
            ?: return Result.failure(IllegalStateException("Backing track WAV file is missing or corrupted."))

        rawVocalWavFile.parentFile?.mkdirs()
        currentVocalFile = rawVocalWavFile
        currentSampleRate = wavInfo.sampleRate
        onPlaybackCompletedCallback = onNaturalTrackEnd
        playedFrames.set(0L)
        capturedFrames.set(0L)
        playbackStartNano.set(0L)
        captureStartNano.set(0L)

        val recordMinBuf = AudioRecord.getMinBufferSize(
            wavInfo.sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val audioRecord = createBestAudioRecord(wavInfo.sampleRate, recordMinBuf * 4)
            ?: return Result.failure(IllegalStateException("Could not initialize AudioRecord on this device."))

        if (preferredInputDevice != null) {
            audioRecord.setPreferredDevice(preferredInputDevice)
        }

        val trackChannelMask = if (wavInfo.channels >= 2) {
            AudioFormat.CHANNEL_OUT_STEREO
        } else {
            AudioFormat.CHANNEL_OUT_MONO
        }
        val playMinBuf = AudioTrack.getMinBufferSize(
            wavInfo.sampleRate,
            trackChannelMask,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(wavInfo.sampleRate)
                    .setChannelMask(trackChannelMask)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(playMinBuf * 3)
            .build()

        if (audioTrack.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { audioRecord.release() }
            runCatching { audioTrack.release() }
            return Result.failure(IllegalStateException("Could not initialize AudioTrack playback."))
        }

        running.set(true)
        val readyBarrier = CountDownLatch(2)
        val goLatch = CountDownLatch(1)

        _telemetry.value = RecordingTelemetry(
            isRecording = true,
            playbackPositionMs = 0L,
            totalDurationMs = wavInfo.durationMs,
            routedInputName = preferredInputDevice?.productName?.toString().orEmpty()
        )

        captureThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            try {
                RandomAccessFile(rawVocalWavFile, "rw").use { raf ->
                    raf.setLength(0L)
                    WavUtils.writeWavHeader(raf, wavInfo.sampleRate, 1, 16, 0L)

                    readyBarrier.countDown()
                    goLatch.await(2, TimeUnit.SECONDS)

                    audioRecord.startRecording()
                    captureStartNano.set(SystemClock.elapsedRealtimeNanos())

                    routedMicLabel = audioRecord.routedDevice?.productName?.toString()
                        ?.takeIf { it.isNotBlank() }
                        ?: preferredInputDevice?.productName?.toString()
                        ?: "Active Mic"

                    val chunkFrames = 1024
                    val shortBuf = ShortArray(chunkFrames)
                    val byteBuf = ByteArray(chunkFrames * 2)
                    var totalBytesWritten = 0L
                    var smoothLevel = 0f

                    while (running.get()) {
                        val read = audioRecord.read(shortBuf, 0, shortBuf.size)
                        if (read > 0) {
                            ByteBuffer.wrap(byteBuf, 0, read * 2)
                                .order(ByteOrder.LITTLE_ENDIAN)
                                .asShortBuffer()
                                .put(shortBuf, 0, read)
                            raf.write(byteBuf, 0, read * 2)
                            totalBytesWritten += read * 2
                            capturedFrames.addAndGet(read.toLong())

                            var sumSq = 0.0
                            var peak = 0
                            for (i in 0 until read) {
                                val s = shortBuf[i].toInt()
                                val a = abs(s)
                                if (a > peak) peak = a
                                val norm = s / 32768.0
                                sumSq += norm * norm
                            }
                            val rms = sqrt(sumSq / read).toFloat()
                            val dbFs = SchroederReverb.rmsToDbFs(rms)
                            val visualNorm = ((dbFs + 55f) / 55f).coerceIn(0f, 1f)
                            smoothLevel = smoothLevel * 0.6f + visualNorm * 0.4f

                            _telemetry.value = _telemetry.value.copy(
                                vocalLevelNormalized = smoothLevel,
                                vocalDbFs = dbFs,
                                isClipping = peak >= 31_800,
                                routedInputName = routedMicLabel
                            )
                        }
                    }

                    WavUtils.writeWavHeader(raf, wavInfo.sampleRate, 1, 16, totalBytesWritten)
                }
            } catch (e: Exception) {
                _telemetry.value = _telemetry.value.copy(error = e.localizedMessage ?: "Mic capture error")
            } finally {
                runCatching { audioRecord.stop() }
                runCatching { audioRecord.release() }
            }
        }, "KaraokeVocalCapture")

        playbackThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            var endedNaturally = false
            try {
                RandomAccessFile(backingWavFile, "r").use { raf ->
                    val chunkFrames = 1024
                    val shortBuf = ShortArray(chunkFrames * wavInfo.channels)
                    var cursorFrame = 0L

                    readyBarrier.countDown()
                    goLatch.await(2, TimeUnit.SECONDS)

                    audioTrack.play()
                    playbackStartNano.set(SystemClock.elapsedRealtimeNanos())

                    while (running.get() && cursorFrame < wavInfo.totalFrames) {
                        val read = WavUtils.readFrames(raf, wavInfo, cursorFrame, chunkFrames, shortBuf)
                        if (read <= 0) break
                        val writtenSamples = audioTrack.write(
                            shortBuf,
                            0,
                            read * wavInfo.channels,
                            AudioTrack.WRITE_BLOCKING
                        )
                        if (writtenSamples > 0) {
                            val writtenFrames = writtenSamples / wavInfo.channels
                            cursorFrame += writtenFrames
                            playedFrames.set(cursorFrame)

                            val headFrames = (audioTrack.playbackHeadPosition.toLong() and 0xFFFFFFFFL)
                                .coerceAtMost(wavInfo.totalFrames)
                            val posMs = if (headFrames > 0L) {
                                (headFrames * 1000L) / wavInfo.sampleRate
                            } else {
                                (cursorFrame * 1000L) / wavInfo.sampleRate
                            }
                            _telemetry.value = _telemetry.value.copy(playbackPositionMs = posMs)
                        }
                    }
                    if (running.get() && cursorFrame >= wavInfo.totalFrames) {
                        endedNaturally = true
                    }
                }
            } catch (e: Exception) {
                _telemetry.value = _telemetry.value.copy(error = e.localizedMessage ?: "Playback error")
            } finally {
                runCatching { audioTrack.stop() }
                runCatching { audioTrack.release() }
                if (endedNaturally && running.get()) {
                    onPlaybackCompletedCallback?.invoke()
                }
            }
        }, "KaraokeBackingPlayback")

        captureThread?.start()
        playbackThread?.start()

        // Wait briefly for both threads to arm, then release simultaneously
        readyBarrier.await(1500, TimeUnit.MILLISECONDS)
        goLatch.countDown()

        return Result.success(Unit)
    }

    fun stopSession(): RecordingSessionResult? {
        if (!running.getAndSet(false)) return null
        runCatching { playbackThread?.join(2500) }
        runCatching { captureThread?.join(2500) }
        playbackThread = null
        captureThread = null

        val file = currentVocalFile ?: return null
        val pStart = playbackStartNano.get()
        val cStart = captureStartNano.get()
        val startSyncDeltaMs = if (pStart > 0L && cStart > 0L) {
            (cStart - pStart) / 1_000_000L
        } else {
            0L
        }

        val playedMs = (playedFrames.get() * 1000L) / currentSampleRate.coerceAtLeast(1)
        val capturedMs = (capturedFrames.get() * 1000L) / currentSampleRate.coerceAtLeast(1)
        val endDriftMs = capturedMs - playedMs
        val durationMs = maxOf(playedMs, capturedMs)

        _telemetry.value = _telemetry.value.copy(
            isRecording = false,
            vocalLevelNormalized = 0f,
            isClipping = false
        )

        return RecordingSessionResult(
            rawVocalWavFile = file,
            durationMs = durationMs,
            sampleRateHz = currentSampleRate,
            measuredStartSyncMs = startSyncDeltaMs,
            measuredEndDriftMs = endDriftMs,
            routedInputName = routedMicLabel
        )
    }

    @SuppressLint("MissingPermission")
    private fun createBestAudioRecord(sampleRate: Int, bufferBytes: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.VOICE_PERFORMANCE,
            MediaRecorder.AudioSource.MIC
        )
        for (src in sources) {
            val rec = runCatching {
                AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec?.release() }
        }
        return null
    }
}
