package com.example.audio

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.tanh

/**
 * Bypassable stereo Schroeder vocal reverb (4 parallel damped comb filters + 2 series all-pass
 * diffusers per stereo channel with slight stereo delay offset for natural vocal space).
 *
 * Used identically in both real-time Mix Review playback and offline MP4/M4A export so that
 * preview and exported mix match consistently.
 */
class SchroederReverb(sampleRate: Int = WavUtils.STANDARD_SAMPLE_RATE) {

    private class DampedComb(delaySamples: Int, private val feedback: Float, private val damp: Float) {
        private val buffer = FloatArray(delaySamples.coerceAtLeast(1))
        private var index = 0
        private var filterStore = 0f

        fun process(input: Float): Float {
            val output = buffer[index]
            filterStore = output * (1f - damp) + filterStore * damp
            buffer[index] = input + filterStore * feedback
            index++
            if (index >= buffer.size) index = 0
            return output
        }

        fun reset() {
            buffer.fill(0f)
            index = 0
            filterStore = 0f
        }
    }

    private class AllPass(delaySamples: Int, private val feedback: Float = 0.5f) {
        private val buffer = FloatArray(delaySamples.coerceAtLeast(1))
        private var index = 0

        fun process(input: Float): Float {
            val buffered = buffer[index]
            val output = -input + buffered
            buffer[index] = input + buffered * feedback
            index++
            if (index >= buffer.size) index = 0
            return output
        }

        fun reset() {
            buffer.fill(0f)
            index = 0
        }
    }

    private val scale = sampleRate / 44_100f

    // Classic Freeverb/Schroeder prime delay lengths scaled for sample rate
    private val combL = arrayOf(
        DampedComb((1116 * scale).toInt(), 0.80f, 0.26f),
        DampedComb((1188 * scale).toInt(), 0.80f, 0.26f),
        DampedComb((1277 * scale).toInt(), 0.80f, 0.26f),
        DampedComb((1356 * scale).toInt(), 0.80f, 0.26f)
    )
    private val combR = arrayOf(
        DampedComb((1139 * scale).toInt(), 0.80f, 0.26f),
        DampedComb((1211 * scale).toInt(), 0.80f, 0.26f),
        DampedComb((1300 * scale).toInt(), 0.80f, 0.26f),
        DampedComb((1379 * scale).toInt(), 0.80f, 0.26f)
    )
    private val allPassL = arrayOf(
        AllPass((556 * scale).toInt()),
        AllPass((441 * scale).toInt())
    )
    private val allPassR = arrayOf(
        AllPass((579 * scale).toInt()),
        AllPass((464 * scale).toInt())
    )

    fun reset() {
        combL.forEach { it.reset() }
        combR.forEach { it.reset() }
        allPassL.forEach { it.reset() }
        allPassR.forEach { it.reset() }
    }

    /**
     * Processes one mono dry vocal sample into stereo output [outLeftRight[0], outLeftRight[1]].
     * When [enabled] is false or [wetMix] <= 0f, acts as an exact clean bypass.
     */
    fun processMonoToStereo(
        drySample: Float,
        enabled: Boolean,
        wetMix: Float,
        outLeftRight: FloatArray
    ) {
        if (!enabled || wetMix <= 0.001f) {
            outLeftRight[0] = drySample
            outLeftRight[1] = drySample
            return
        }

        val clampedWet = wetMix.coerceIn(0f, 0.65f)
        val inputScaled = drySample * 0.25f

        var wetL = 0f
        var wetR = 0f
        for (i in combL.indices) {
            wetL += combL[i].process(inputScaled)
            wetR += combR[i].process(inputScaled)
        }
        for (i in allPassL.indices) {
            wetL = allPassL[i].process(wetL)
            wetR = allPassR[i].process(wetR)
        }

        val dryLevel = 1f - (clampedWet * 0.35f)
        outLeftRight[0] = drySample * dryLevel + wetL * clampedWet
        outLeftRight[1] = drySample * dryLevel + wetR * clampedWet
    }

    companion object {
        /**
         * Soft-knee limiter preventing harsh digital clipping when voice + backing music sum above 0 dBFS.
         */
        fun softLimit(sample: Float): Float {
            val threshold = 0.86f
            val ceiling = 0.995f
            val absVal = abs(sample)
            if (absVal <= threshold) return sample
            val span = ceiling - threshold
            val excess = absVal - threshold
            val compressed = threshold + span * tanh((excess / span).toDouble()).toFloat()
            val bounded = compressed.coerceAtMost(ceiling)
            return if (sample >= 0f) bounded else -bounded
        }

        fun floatToPcm16(sample: Float): Short {
            val limited = softLimit(sample).coerceIn(-0.9999f, 0.9999f)
            return (limited * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }

        fun gainToDbString(gain: Float): String {
            if (gain <= 0.001f) return "-∞ dB"
            val db = 20.0 * log10(gain.toDouble())
            return if (db >= 0.0) "+%.1f dB".format(db) else "%.1f dB".format(db)
        }

        fun rmsToDbFs(rmsNormalized: Float): Float {
            val clamped = max(rmsNormalized, 0.00001f)
            return (20.0 * log10(clamped.toDouble())).toFloat().coerceIn(-60f, 0f)
        }
    }
}
