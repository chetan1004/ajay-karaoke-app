package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

data class MixParameters(
    val voiceGain: Float = 1.0f,
    val musicGain: Float = 0.85f,
    val vocalOffsetMs: Int = 0,
    val reverbEnabled: Boolean = true,
    val reverbWet: Float = 0.24f
)

data class MixPlaybackState(
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

/**
 * Real-time non-destructive software mixer for Mix Studio preview AND standalone backing track preview.
 * Runs the exact same gain, timing-offset, SchroederReverb, and softLimit DSP chain as Mp4ExportEngine.
 */
class MixReviewPlayer {

    private val _state = MutableStateFlow(MixPlaybackState())
    val state: StateFlow<MixPlaybackState> = _state.asStateFlow()

    @Volatile
    private var params = MixParameters()

    private val playing = AtomicBoolean(false)
    private val seekTargetMs = AtomicLong(-1L)
    private var playThread: Thread? = null
    private var currentBackingFile: File? = null
    private var currentVocalFile: File? = null
    private var totalDurationMs: Long = 0L

    fun load(backingWav: File, rawVocalWav: File? = null, initialParams: MixParameters = MixParameters()) {
        stop()
        currentBackingFile = backingWav
        currentVocalFile = rawVocalWav?.takeIf { it.exists() }
        params = initialParams

        val backingInfo = WavUtils.readWavInfo(backingWav)
        val vocalInfo = currentVocalFile?.let { WavUtils.readWavInfo(it) }
        totalDurationMs = when {
            vocalInfo != null && backingInfo != null -> min(backingInfo.durationMs, vocalInfo.durationMs)
                .coerceAtLeast(vocalInfo.durationMs)
            backingInfo != null -> backingInfo.durationMs
            vocalInfo != null -> vocalInfo.durationMs
            else -> 0L
        }
        _state.value = MixPlaybackState(isPlaying = false, positionMs = 0L, durationMs = totalDurationMs)
    }

    fun updateMix(newParams: MixParameters) {
        params = newParams
    }

    fun play(fromPositionMs: Long = _state.value.positionMs) {
        val backing = currentBackingFile ?: return
        if (playing.get()) return

        val backingInfo = WavUtils.readWavInfo(backing) ?: return
        val vocalFile = currentVocalFile
        val vocalInfo = vocalFile?.let { WavUtils.readWavInfo(it) }

        val sampleRate = backingInfo.sampleRate
        val targetDurationMs = totalDurationMs.coerceAtLeast(1L)
        val startMs = if (fromPositionMs >= targetDurationMs - 200L) 0L else fromPositionMs.coerceAtLeast(0L)
        val totalFrames = ((targetDurationMs * sampleRate) / 1000L).coerceAtLeast(1L)

        playing.set(true)
        seekTargetMs.set(-1L)
        _state.value = _state.value.copy(isPlaying = true, positionMs = startMs)

        playThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(minBuf * 3)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                playing.set(false)
                _state.value = _state.value.copy(isPlaying = false)
                return@Thread
            }

            val reverb = SchroederReverb(sampleRate)
            val reverbLR = FloatArray(2)
            val chunkFrames = 1024
            val backingShorts = ShortArray(chunkFrames * backingInfo.channels)
            val vocalShorts = ShortArray(chunkFrames * (vocalInfo?.channels ?: 1))
            val mixOut = ShortArray(chunkFrames * 2)

            var backingRaf: RandomAccessFile? = null
            var vocalRaf: RandomAccessFile? = null

            try {
                backingRaf = RandomAccessFile(backing, "r")
                if (vocalFile != null && vocalInfo != null) {
                    vocalRaf = RandomAccessFile(vocalFile, "r")
                }

                track.play()
                var frameCursor = (startMs * sampleRate) / 1000L

                while (playing.get() && frameCursor < totalFrames) {
                    val requestedSeek = seekTargetMs.getAndSet(-1L)
                    if (requestedSeek >= 0L) {
                        frameCursor = ((requestedSeek * sampleRate) / 1000L).coerceIn(0L, totalFrames - 1)
                        reverb.reset()
                        track.pause()
                        track.flush()
                        track.play()
                    }

                    val p = params
                    val framesThisChunk = min(chunkFrames.toLong(), totalFrames - frameCursor).toInt()
                    val bRead = WavUtils.readFrames(backingRaf, backingInfo, frameCursor, framesThisChunk, backingShorts)

                    // Apply vocal timing offset (positive offset shifts vocal later; negative pulls earlier)
                    val offsetFrames = (p.vocalOffsetMs.toLong() * sampleRate) / 1000L
                    val vocalRateRatio = if (vocalInfo != null && vocalInfo.sampleRate > 0) {
                        vocalInfo.sampleRate.toDouble() / sampleRate.toDouble()
                    } else {
                        1.0
                    }

                    val vocalChunkStart = ((frameCursor - offsetFrames) * vocalRateRatio).toLong()
                    val vRead = if (vocalRaf != null && vocalInfo != null && vocalChunkStart < vocalInfo.totalFrames) {
                        val safeStart = max(0L, vocalChunkStart)
                        val padLeading = (safeStart - vocalChunkStart).toInt().coerceIn(0, framesThisChunk)
                        val toRead = (framesThisChunk - padLeading).coerceAtLeast(0)
                        if (toRead > 0) {
                            val temp = ShortArray(toRead * vocalInfo.channels)
                            val actuallyRead = WavUtils.readFrames(vocalRaf, vocalInfo, safeStart, toRead, temp)
                            vocalShorts.fill(0)
                            for (i in 0 until actuallyRead) {
                                vocalShorts[padLeading + i] = temp[i * vocalInfo.channels]
                            }
                            padLeading + actuallyRead
                        } else {
                            0
                        }
                    } else {
                        0
                    }

                    for (f in 0 until framesThisChunk) {
                        val bL = if (f < bRead) backingShorts[f * backingInfo.channels] / 32768f else 0f
                        val bR = if (f < bRead) {
                            val chIdx = if (backingInfo.channels >= 2) 1 else 0
                            backingShorts[f * backingInfo.channels + chIdx] / 32768f
                        } else {
                            0f
                        }

                        val rawVocal = if (f < vRead) vocalShorts[f] / 32768f else 0f
                        reverb.processMonoToStereo(
                            drySample = rawVocal * p.voiceGain,
                            enabled = p.reverbEnabled && vocalInfo != null,
                            wetMix = p.reverbWet,
                            outLeftRight = reverbLR
                        )

                        val outL = (bL * p.musicGain) + reverbLR[0]
                        val outR = (bR * p.musicGain) + reverbLR[1]

                        mixOut[f * 2] = SchroederReverb.floatToPcm16(outL)
                        mixOut[f * 2 + 1] = SchroederReverb.floatToPcm16(outR)
                    }

                    track.write(mixOut, 0, framesThisChunk * 2, AudioTrack.WRITE_BLOCKING)
                    frameCursor += framesThisChunk

                    val currentMs = ((frameCursor * 1000L) / sampleRate).coerceAtMost(targetDurationMs)
                    _state.value = _state.value.copy(positionMs = currentMs)
                }
            } catch (_: Exception) {
                // Stop cleanly
            } finally {
                runCatching { backingRaf?.close() }
                runCatching { vocalRaf?.close() }
                runCatching { track.stop() }
                runCatching { track.release() }
                val completed = playing.get()
                playing.set(false)
                _state.value = _state.value.copy(
                    isPlaying = false,
                    positionMs = if (completed) 0L else _state.value.positionMs
                )
            }
        }, "KaraokeMixReviewPlayer")
        playThread?.start()
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, totalDurationMs.coerceAtLeast(0L))
        if (playing.get()) {
            seekTargetMs.set(clamped)
        }
        _state.value = _state.value.copy(positionMs = clamped)
    }

    fun pause() {
        if (!playing.getAndSet(false)) return
        runCatching { playThread?.join(1500) }
        playThread = null
        _state.value = _state.value.copy(isPlaying = false)
    }

    fun stop() {
        pause()
        _state.value = _state.value.copy(positionMs = 0L)
    }
}
