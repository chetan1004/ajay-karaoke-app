package com.example

import com.example.audio.AudioDecoderAndSeparator
import com.example.audio.SchroederReverb
import com.example.audio.WavUtils
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class AudioDspTest {

    @Test
    fun softLimitPreventsHardClippingAboveUnity() {
        val linearSample = 0.5f
        assertEquals(linearSample, SchroederReverb.softLimit(linearSample), 0.0001f)

        val hotSum = 2.5f
        val limited = SchroederReverb.softLimit(hotSum)
        assertTrue("Expected soft-limited output < 1.0f, got $limited", limited < 1.0f)
        assertTrue("Expected soft-limited output > 0.88f, got $limited", limited > 0.88f)
    }

    @Test
    fun schroederReverbCleanBypassMatchesDryAndWetAddsTail() {
        val reverb = SchroederReverb(44_100)
        val lr = FloatArray(2)

        // Exact bypass check
        reverb.processMonoToStereo(0.6f, enabled = false, wetMix = 0.4f, outLeftRight = lr)
        assertEquals(0.6f, lr[0], 0.0001f)
        assertEquals(0.6f, lr[1], 0.0001f)

        // Impulse response with reverb enabled should produce non-zero delayed tail
        reverb.reset()
        var tailEnergy = 0.0
        for (i in 0 until 4000) {
            val impulse = if (i == 0) 0.9f else 0f
            reverb.processMonoToStereo(impulse, enabled = true, wetMix = 0.35f, outLeftRight = lr)
            if (i > 1000) {
                tailEnergy += (lr[0] * lr[0] + lr[1] * lr[1]).toDouble()
            }
        }
        assertTrue("Expected audible reverb tail energy > 0", tailEnergy > 0.001)
    }

    @Test
    fun vocalSuppressionAttenuatesCenterVocalWhilePreservingBassAndStereoSides() = runBlocking {
        val sampleRate = 44_100
        val frames = sampleRate // 1 second
        val inFile = File.createTempFile("test_stereo_in", ".wav")
        val outFile = File.createTempFile("test_backing_out", ".wav")

        try {
            // Generate synthetic stereo mix:
            //  - Center-panned 1000 Hz vocal (L = R)
            //  - Stereo side-panned 440 Hz guitar (L = +s, R = -s)
            //  - Center-panned 80 Hz sub-bass (L = R)
            val samples = ShortArray(frames * 2)
            for (f in 0 until frames) {
                val t = f.toDouble() / sampleRate
                val centerVocal = 0.45 * sin(2.0 * PI * 1000.0 * t)
                val centerBass = 0.25 * sin(2.0 * PI * 80.0 * t)
                val sideInstrument = 0.25 * sin(2.0 * PI * 440.0 * t)
                val l = (centerVocal + centerBass + sideInstrument).coerceIn(-0.99, 0.99)
                val r = (centerVocal + centerBass - sideInstrument).coerceIn(-0.99, 0.99)
                samples[f * 2] = (l * 32767.0).toInt().toShort()
                samples[f * 2 + 1] = (r * 32767.0).toInt().toShort()
            }

            RandomAccessFile(inFile, "rw").use { raf ->
                val bytes = ByteArray(samples.size * 2)
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples)
                WavUtils.writeWavHeader(raf, sampleRate, 2, 16, bytes.size.toLong())
                raf.write(bytes)
            }

            AudioDecoderAndSeparator.applyVocalSuppressionDsp(inFile, outFile)

            val outInfo = WavUtils.readWavInfo(outFile)
            assertNotNull(outInfo)
            assertEquals(frames.toLong(), outInfo!!.totalFrames)

            val outSamples = ShortArray(frames * 2)
            RandomAccessFile(outFile, "r").use { raf ->
                WavUtils.readFrames(raf, outInfo, 0L, frames, outSamples)
            }

            // Measure Goertzel/DFT magnitude at 1000 Hz (vocal), 80 Hz (bass), and 440 Hz (side) on L channel
            val inVocalMag = dftMagnitude(samples, frames, sampleRate, 1000.0)
            val outVocalMag = dftMagnitude(outSamples, frames, sampleRate, 1000.0)
            val outBassMag = dftMagnitude(outSamples, frames, sampleRate, 80.0)
            val inBassMag = dftMagnitude(samples, frames, sampleRate, 80.0)
            val outSideMag = dftMagnitude(outSamples, frames, sampleRate, 440.0)
            val inSideMag = dftMagnitude(samples, frames, sampleRate, 440.0)

            assertTrue(
                "Expected center 1 kHz vocal to be attenuated by >70% (in=$inVocalMag, out=$outVocalMag)",
                outVocalMag < inVocalMag * 0.30
            )
            assertTrue(
                "Expected 80 Hz bass to stay strongly preserved (in=$inBassMag, out=$outBassMag)",
                outBassMag > inBassMag * 0.75
            )
            assertTrue(
                "Expected stereo side 440 Hz instrument to remain preserved (in=$inSideMag, out=$outSideMag)",
                outSideMag > inSideMag * 0.90
            )
        } finally {
            inFile.delete()
            outFile.delete()
        }
    }

    private fun dftMagnitude(stereoInterleaved: ShortArray, frames: Int, sampleRate: Int, freqHz: Double): Double {
        var re = 0.0
        var im = 0.0
        val omega = 2.0 * PI * freqHz / sampleRate
        // Skip first 4096 frames for filter settling
        for (f in 4096 until frames) {
            val s = stereoInterleaved[f * 2] / 32768.0
            val angle = omega * f
            re += s * kotlin.math.cos(angle)
            im -= s * sin(angle)
        }
        return sqrt(re * re + im * im) / (frames - 4096)
    }
}
