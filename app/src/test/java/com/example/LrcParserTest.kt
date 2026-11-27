package com.example

import com.example.data.model.LrcParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun parsesHindiAndEnglishLrcTimestampsAccurately() {
        val sampleLrc = """
            [00:12.50]तुम ही हो अब तुम ही हो
            [00:17.25]Zindagi ab tum hi ho
            [01:02.100]Chain bhi mera dard bhi
        """.trimIndent()

        val lines = LrcParser.parseLrc(sampleLrc)
        assertEquals(3, lines.size)
        assertEquals(12_500L, lines[0].startTimeMs)
        assertEquals("तुम ही हो अब तुम ही हो", lines[0].text)
        assertEquals(17_250L, lines[1].startTimeMs)
        assertEquals("Zindagi ab tum hi ho", lines[1].text)
        assertEquals(62_100L, lines[2].startTimeMs)
    }

    @Test
    fun findsActiveLineAndDetectsInstrumentalIntro() {
        val lines = LrcParser.parseLrc(
            """
            [00:10.00]First verse line
            [00:18.00]Second verse line
            [00:30.00]Chorus line
            """.trimIndent()
        )
        assertEquals(-1, LrcParser.findActiveLineIndex(lines, 5_000L))
        assertEquals(0, LrcParser.findActiveLineIndex(lines, 10_000L))
        assertEquals(0, LrcParser.findActiveLineIndex(lines, 17_999L))
        assertEquals(1, LrcParser.findActiveLineIndex(lines, 18_000L))
        assertEquals(2, LrcParser.findActiveLineIndex(lines, 45_000L))
    }

    @Test
    fun plainTextAlignmentRespectsVocalRegionsAndSkipsInstrumentalIntro() {
        val plain = """
            Line one
            Line two
            Line three
            Line four
        """.trimIndent()

        val activeRegions = listOf(15_000L..35_000L, 50_000L..70_000L)
        val estimated = LrcParser.estimateTimingForPlainText(
            plainText = plain,
            durationMs = 80_000L,
            activeRegionsMs = activeRegions
        )
        assertEquals(4, estimated.size)
        assertTrue(estimated.first().startTimeMs >= 15_000L)
        assertTrue(estimated.all { line -> activeRegions.any { r -> line.startTimeMs in r } })
    }
}
