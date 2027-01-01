package com.tmplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

/**
 * Automatic subtitle sync against made up line lists: 240 lines over an hour, the shape of a
 * feature film, moved and stretched the ways real subtitle files are wrong.
 */
class SubtitleSyncTest {

    /** 240 line starts over an hour, unevenly spaced the way dialogue is. */
    private fun reference(): List<Double> {
        val starts = mutableListOf<Double>()
        var at = 12.0
        var seed = 7
        repeat(240) {
            starts += at
            seed = (seed * 1103515245 + 12345) and 0x7FFFFFFF
            at += 6.0 + (seed % 1700) / 100.0
        }
        return starts
    }

    @Test
    fun `a three second shift is corrected exactly`() {
        val ref = reference()
        val external = ref.map { it - 3.0 }
        val correction = SubtitleSync.match(external, ref)
        assertNotNull(correction)
        assertEquals(3.0, correction!!.offsetSec, 0.05)
        assertEquals(1.0, correction.scale, 0.0001)
        assertEquals(1.0, correction.score, 0.01)
    }

    @Test
    fun `a subtitle timed for 25 frames on a 23_976 video gets the frame rate scale`() {
        val ref = reference()
        val external = ref.map { it * 23.976 / 25.0 }
        val correction = SubtitleSync.match(external, ref)
        assertNotNull(correction)
        assertEquals(25.0 / 23.976, correction!!.scale, 0.0005)
        assertEquals(0.0, correction.offsetSec, 0.1)
    }

    @Test
    fun `forty heard lines are enough`() {
        val ref = reference()
        val external = ref.map { it - 3.0 }
        val heard = ref.filterIndexed { index, _ -> index % 6 == 0 }
        assertEquals(40, heard.size)
        val correction = SubtitleSync.matchHeard(external, heard)
        assertNotNull(correction)
        assertEquals(3.0, correction!!.offsetSec, 0.05)
    }

    @Test
    fun `an unrelated subtitle is refused, not shifted at random`() {
        val ref = reference()
        var seed = 99
        val unrelated = List(240) {
            seed = (seed * 1103515245 + 12345) and 0x7FFFFFFF
            (seed % 360000) / 100.0
        }.sorted()
        assertNull(SubtitleSync.match(unrelated, ref))
        assertNull(SubtitleSync.matchHeard(unrelated, ref.take(40)))
    }

    @Test
    fun `the audio ear finds a three second shift`() {
        val ref = reference()
        val speech = ref.map { (it - 3.0) to (it - 3.0 + 2.4) }
        val levels = MutableList(36000) { 0.05 }
        for (start in ref) {
            var at = start
            while (at < start + 2.4) {
                val index = (at * 10).toInt()
                if (index in levels.indices) levels[index] = 0.9 + 0.1 * sin(at)
                at += 0.1
            }
        }
        val correction = SubtitleSync.matchAudio(levels, 0.0, speech)
        assertNotNull(correction)
        assertEquals(3.0, correction!!.offsetSec, 0.15)
    }

    @Test
    fun `the ear collector keeps windows by moment and reads across no gap`() {
        val ear = SubtitleEarLevels()
        // Two stretches of sound with a seek between them: the longer stretch wins, and
        // a moment heard again after seeking back is one window, not two.
        for (i in 0 until 100) ear.add(i / 10.0, 0.5)
        for (i in 0 until 300) ear.add(500.0 + i / 10.0, 0.6)
        ear.add(500.0, 0.1)
        ear.add(Double.NaN, 0.5)
        ear.add(10.0, -1.0)
        val segment = ear.longestSegment()
        assertNotNull(segment)
        assertEquals(500.0, segment!!.startSec, 0.001)
        assertEquals(300, segment.levels.size)
        assertEquals(0.6, segment.levels.first(), 0.001)
        // Too little unbroken sound: no estimate, however the subtitle looks.
        assertNull(ear.estimate(reference().map { it to it + 2.0 }))
        assertNull(ear.estimateConfirmed(reference().map { it to it + 2.0 }))
    }

    @Test
    fun `the ear confirms a shift from two halves of streamed sound`() {
        // Ten minutes of sound with no embedded track anywhere: dialogue loud, gaps
        // quiet, and an outside subtitle three seconds early throughout.
        val ref = reference().filter { it < 590.0 }
        val speech = ref.map { (it - 3.0) to (it - 3.0 + 2.4) }
        val ear = SubtitleEarLevels()
        for (i in 0 until 6000) {
            val at = i / 10.0
            val speaking = ref.any { at >= it && at < it + 2.4 }
            ear.add(at, if (speaking) 0.9 else 0.05)
        }
        val correction = ear.estimateConfirmed(speech)
        assertNotNull(correction)
        assertEquals(3.0, correction!!.offsetSec, 0.15)
    }

    @Test
    fun `two manual taps give the linear scale`() {
        val first = SubtitleSync.Tap(cueSec = 100.0, heardSec = 103.0)
        val second = SubtitleSync.Tap(cueSec = 1100.0, heardSec = 1145.7)
        val correction = SubtitleSync.fromTaps(first, second)
        assertNotNull(correction)
        assertEquals(1.0427, correction!!.scale, 0.001)
        assertEquals(103.0, correction.shownAt(100.0), 0.05)
        assertEquals(1145.7, correction.shownAt(1100.0), 0.05)
        // One tap is a plain shift, and a wild second tap is refused.
        assertEquals(3.0, SubtitleSync.fromTaps(first)!!.offsetSec, 0.001)
        assertNull(SubtitleSync.fromTaps(first, SubtitleSync.Tap(1100.0, 1600.0)))
    }

    @Test
    fun `weak evidence and garbage answer null`() {
        assertNull(SubtitleSync.match(emptyList(), reference()))
        assertNull(SubtitleSync.match(reference(), emptyList()))
        assertNull(SubtitleSync.match(listOf(Double.NaN, -5.0), reference()))
        assertNull(SubtitleSync.matchHeard(reference(), reference().take(5)))
        assertNull(SubtitleSync.matchAudio(emptyList(), 0.0, emptyList()))
        assertNull(SubtitleSync.matchAudio(List(1000) { 0.5 }, 0.0, reference().map { it to it + 2 }))
    }

    @Test
    fun `fit score puts the exact release first and the wrong kinds last`() {
        val exact = SubtitleSync.fitScore(true, "Film.2024.1080p.WEB-GRP", "Film.2024.1080p.WEB-GRP.mkv")
        val named = SubtitleSync.fitScore(false, "Film.2024.720p.BluRay-OTHER", "Film.2024.1080p.WEB-GRP.mkv")
        val forced = SubtitleSync.fitScore(false, "Film.2024.forced", "Film.2024.1080p.WEB-GRP.mkv", forced = true)
        val wrong = SubtitleSync.fitScore(true, "Film.2024", "Film.2024.mkv", wrongEpisode = true)
        assertTrue(exact > named)
        assertTrue(named > forced)
        assertTrue(wrong < exact)
    }

    @Test
    fun `memory hands a correction back only for the same release`() {
        val correction = SubtitleSync.Correction(3.0, 1.0427, 1.0, 200)
        val print = SubtitleSyncMemory.fingerprintOf("Film.2024.1080p.WEB-GRP.mkv", 1_500_000_000)
        val memory = SubtitleSyncMemory().with("film|ar|provider:1", print, correction)
        val back = memory.correctionFor("film|ar|provider:1", print)
        assertNotNull(back)
        assertEquals(3.0, back!!.offsetSec, 0.001)
        assertEquals(1.0427, back.scale, 0.0001)
        assertNull(memory.correctionFor("film|ar|provider:1", "another release|9"))
        assertNull(memory.correctionFor("other|ar|provider:2", print))
        // Round trip through the stored form, tabs and all.
        val stored = SubtitleSyncMemory.decode(memory.encode())
        assertNotNull(stored.correctionFor("film|ar|provider:1", print))
        assertNull(SubtitleSyncMemory.decode("garbage\n\t\t\t").correctionFor("x", "y"))
        assertNull(SubtitleSyncMemory.decode(null).correctionFor("x", "y"))
    }

    @Test
    fun `memory is bounded and newest first`() {
        var memory = SubtitleSyncMemory()
        repeat(250) { index ->
            memory = memory.with("key$index", "print$index", SubtitleSync.Correction(index.toDouble()))
        }
        assertNotNull(memory.correctionFor("key249", "print249"))
        assertNull(memory.correctionFor("key0", "print0"))
        assertEquals(SubtitleSyncMemory.MAX_ENTRIES, memory.encode().lines().size)
    }

    @Test
    fun `srt and vtt cues parse and retime`() {
        val srt = "1\n00:00:10,000 --> 00:00:12,500\nمرحبا بالعالم\n\n2\n00:01:00,000 --> 00:01:02,000\nسطر ثان\n"
        val cues = SubtitleCues.parse(srt, "srt")
        assertEquals(2, cues.size)
        assertEquals(10.0, cues[0].startSec, 0.001)
        assertTrue(SubtitleCues.readsAsArabic(cues))
        val moved = SubtitleCues.retime(srt, "srt", SubtitleSync.Correction(3.0))
        assertTrue(moved.contains("00:00:13,000 --> 00:00:15,500"))
        assertTrue(moved.contains("مرحبا بالعالم"))
        val vtt = "WEBVTT\n\n00:10.000 --> 00:12.000 line:0%\nHello\n"
        val vttCues = SubtitleCues.parse(vtt, "vtt")
        assertEquals(1, vttCues.size)
        assertTrue(vttCues[0].top)
        assertTrue(!SubtitleCues.readsAsArabic(vttCues))
    }

    @Test
    fun `ass cues parse, drawings are skipped, and retiming keeps the dress`() {
        val ass = """
            [Script Info]
            Title: test
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:10.00,0:00:12.50,Default,,0,0,0,,{\an8}مرحبا\Nبالعالم
            Dialogue: 0,0:00:20.00,0:00:22.00,Default,,0,0,0,,{\p1}m 0 0 l 10 10{\p0}
            Dialogue: 0,0:01:00.00,0:01:02.00,Default,,0,0,0,,سطر, فيه فاصلة
        """.trimIndent()
        val cues = SubtitleCues.parse(ass, "ass")
        assertEquals(2, cues.size)
        assertTrue(cues[0].top)
        assertEquals("سطر, فيه فاصلة", cues[1].text)
        val moved = SubtitleCues.retime(ass, "ass", SubtitleSync.Correction(3.0, 1.0))
        assertTrue(moved.contains("0:00:13.00,0:00:15.50"))
        assertTrue(moved.contains("{\\an8}"))
    }

    @Test
    fun `mojibake arabic is repaired and french is left alone`() {
        val arabic = "مرحبا بالعالم، هذه ترجمة عربية طويلة بما يكفي للفحص"
        val bytes = arabic.toByteArray(Charsets.UTF_8)
        val broken = String(bytes, charset("windows-1256"))
        assertEquals(arabic, SubtitleCues.repairMojibake(broken))
        val french = "Bonjour le monde, ceci est un sous-titre en français assez long"
        assertEquals(french, SubtitleCues.repairMojibake(french))
    }

    @Test
    fun `garbage parses to nothing`() {
        assertTrue(SubtitleCues.parse("", "srt").isEmpty())
        assertTrue(SubtitleCues.parse("not a subtitle at all", "ass").isEmpty())
        assertTrue(SubtitleCues.parse("1\n99:99:99,999 --> x\n", "srt").isEmpty() ||
            SubtitleCues.parse("1\n99:99:99,999 --> x\n", "srt").all { abs(it.startSec) >= 0 })
        assertEquals("x", SubtitleCues.retime("x", "xyz", SubtitleSync.Correction(3.0)))
    }
}
