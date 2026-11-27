package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

data class MicMeterState(
    val isMonitoring: Boolean = false,
    val levelNormalized: Float = 0f,
    val levelDbFs: Float = -60f,
    val isClipping: Boolean = false,
    val activeDeviceName: String = "",
    val error: String? = null
)

/**
 * Real pre-recording microphone monitor using AudioRecord bound to the selected input device.
 * Must be stopped before KaraokeRecordingEngine acquires exclusive AudioRecord ownership.
 */
class MicLevelMonitor {

    private val _state = MutableStateFlow(MicMeterState())
    val state: StateFlow<MicMeterState> = _state.asStateFlow()

    private var monitorJob: Job? = null

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope, preferredDevice: AudioDeviceInfo?) {
        stop()
        monitorJob = scope.launch(Dispatchers.IO) {
            val sampleRate = WavUtils.STANDARD_SAMPLE_RATE
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val recorder = createRecorder(sampleRate, minBuf * 2)
            if (recorder == null) {
                _state.value = MicMeterState(error = "Unable to initialize microphone hardware.")
                return@launch
            }

            if (preferredDevice != null) {
                recorder.setPreferredDevice(preferredDevice)
            }

            try {
                recorder.startRecording()
                val routed = recorder.routedDevice
                val activeName = routed?.productName?.toString()?.takeIf { it.isNotBlank() }
                    ?: preferredDevice?.productName?.toString()
                    ?: "Active Mic"
                _state.value = MicMeterState(isMonitoring = true, activeDeviceName = activeName)

                val shortBuf = ShortArray(1024)
                var smoothLevel = 0f
                while (isActive) {
                    val read = recorder.read(shortBuf, 0, shortBuf.size)
                    if (read > 0) {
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
                        smoothLevel = smoothLevel * 0.65f + visualNorm * 0.35f
                        val currentRouted = recorder.routedDevice?.productName?.toString()
                            ?.takeIf { it.isNotBlank() } ?: activeName
                        _state.value = MicMeterState(
                            isMonitoring = true,
                            levelNormalized = smoothLevel,
                            levelDbFs = dbFs,
                            isClipping = peak >= 31_800,
                            activeDeviceName = currentRouted
                        )
                    }
                }
            } catch (e: Exception) {
                _state.value = MicMeterState(error = e.localizedMessage ?: "Mic monitor interrupted.")
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                _state.value = _state.value.copy(isMonitoring = false, levelNormalized = 0f, isClipping = false)
            }
        }
    }

    fun stop() {
        monitorJob?.cancel()
        monitorJob = null
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(sampleRate: Int, bufferBytes: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.VOICE_PERFORMANCE,
            MediaRecorder.AudioSource.MIC
        )
        for (src in sources) {
            val candidate = runCatching {
                AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            }.getOrNull()
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                return candidate
            }
            runCatching { candidate?.release() }
        }
        return null
    }
}
