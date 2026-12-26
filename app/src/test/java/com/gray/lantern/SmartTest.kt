package com.gray.lantern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SmartTest {
    // 50 ms steps; level ramps from lo to hi over `s` seconds with a steady bass, returns the times a drop fired
    private fun run(d: DropDetector, from: Long, s: Int, lo: Float, hi: Float, bass: Float): List<Long> {
        val fired = ArrayList<Long>()
        val steps = s * 20
        for (i in 0 until steps) {
            val t = from + i * 50L
            if (d.feed(t, lo + (hi - lo) * i / steps, bass)) fired.add(t)
        }
        return fired
    }

    @Test fun dropFiresAfterBuildUpAndBassJump() {
        val d = DropDetector()
        assertTrue(run(d, 0, 6, 0.2f, 0.7f, 0.1f).isEmpty()) // build-up alone is not a drop
        val hit = run(d, 6000, 1, 0.9f, 0.9f, 0.6f) // bass jumps
        assertEquals(1, hit.size)
    }

    @Test fun steadyLoudMusicNeverDrops() {
        val d = DropDetector()
        assertTrue(run(d, 0, 10, 0.7f, 0.7f, 0.1f).isEmpty())
        assertTrue(run(d, 10_000, 3, 0.7f, 0.7f, 0.6f).isEmpty()) // bass jump without a build-up
    }

    @Test fun bassJumpWithoutBuildUpAfterQuietIsIgnoredButCooldownHolds() {
        val d = DropDetector()
        run(d, 0, 6, 0.2f, 0.7f, 0.1f)
        assertEquals(1, run(d, 6000, 1, 0.9f, 0.9f, 0.6f).size)
        // a second build-up and jump within 15 s does not fire
        run(d, 7000, 6, 0.2f, 0.7f, 0.1f)
        assertTrue(run(d, 13_000, 1, 0.9f, 0.9f, 0.6f).isEmpty())
    }

    // 50 ms steps; a beat every 500 ms unless [beats] is false. Returns (time, style) at each change.
    private fun play(dj: AutoDj, from: Long, ms: Long, beats: Boolean = true, rms: (Long) -> Float): List<Pair<Long, String>> {
        val out = ArrayList<Pair<Long, String>>()
        for (t in from until from + ms step 50) {
            val n = dj.changes
            dj.feed(t, rms(t - from), beats && t % 500 == 0L, false)
            if (dj.changes != n) out.add(t to dj.style)
        }
        return out
    }

    @Test fun sectionsFollowTheMusic() {
        val dj = AutoDj(Random(1))
        play(dj, 0, 12_000) { 0.3f }
        assertEquals(Section.GROOVE, dj.section)
        play(dj, 12_000, 3000) { 0.1f } // much quieter than the last 12 s
        assertEquals(Section.CALM, dj.section)
        assertTrue(dj.climb(15_000) == null)
        val b = AutoDj(Random(1))
        play(b, 0, 12_000) { 0.2f }
        play(b, 12_000, 6000) { 0.2f + it / 6000f * 0.25f }
        assertEquals(Section.BUILD, b.section)
        assertTrue(b.climb(18_000)!! > b.climb(16_000)!!)
        play(b, 18_000, 1500) { 0.9f } // jump
        assertEquals(Section.PEAK, b.section)
    }

    @Test fun silenceAndNoBeatsAreCalm() {
        val dj = AutoDj(Random(2))
        play(dj, 0, 8000, beats = false) { 0f }
        assertEquals(Section.CALM, dj.section)
        assertTrue(dj.style in SUITED.getValue(Section.CALM))
    }

    @Test fun autoNeverRepeatsTheLastStyleAndCapsAt16Seconds() {
        for (beats in listOf(true, false)) {
            val c = play(AutoDj(Random(3)), 0, 600_000, beats) { 0.3f }
            assertTrue(c.size >= 37)
            c.zipWithNext { a, b -> assertTrue("${b.first - a.first}", b.first - a.first <= 16_000) }
            c.zipWithNext { a, b -> assertTrue(a.second != b.second) }
        }
    }

    @Test fun grooveOrderIsNotAFixedCycle() {
        val s = play(AutoDj(Random(3)), 0, 600_000) { 0.3f }.map { it.second }
        assertTrue(s.windowed(3).any { it[0] == it[2] }) // a fixed 3-cycle never goes A B A
    }

    @Test fun steadyLoudnessStaysGroove() {
        val dj = AutoDj(Random(6))
        for (t in 0L until 60_000 step 50) {
            dj.feed(t, 0.3f, t % 500 == 0L, false)
            assertEquals(Section.GROOVE, dj.section)
        }
    }

    @Test fun aQuarterLouderIsAPeak() {
        val dj = AutoDj(Random(7))
        play(dj, 0, 20_000) { 0.3f }
        play(dj, 20_000, 5000) { 0.375f }
        assertEquals(Section.PEAK, dj.section)
        assertTrue(dj.style in SUITED.getValue(Section.PEAK))
    }

    @Test fun peakAfterADropEndsWhenTheMusicComesBackDown() {
        val dj = AutoDj(Random(8))
        play(dj, 0, 10_000) { 0.3f }
        dj.feed(10_000, 0.5f, true, true)
        play(dj, 10_050, 5000) { 0.5f }
        assertEquals(Section.PEAK, dj.section)
        play(dj, 15_050, 4000) { 0.3f }
        assertEquals(Section.GROOVE, dj.section)
    }

    @Test fun autoChangesOnABeat() {
        val c = play(AutoDj(Random(4)), 0, 120_000) { 0.3f }
        assertTrue(c.all { it.first % 500 == 0L })
    }

    @Test fun dropCutsAtOnceToAPeakStyle() {
        val dj = AutoDj(Random(5))
        play(dj, 0, 6000) { 0.3f }
        assertFalse(dj.cut)
        val n = dj.changes
        dj.feed(6010, 0.9f, false, true)
        assertEquals(n + 1, dj.changes)
        assertTrue(dj.cut)
        assertTrue(dj.style in SUITED.getValue(Section.PEAK))
    }

    // 12 s with kicks where [kick] says, then 8 s without; loudness never changes. Returns the section at 12 s and at 20 s.
    private fun kicks(kick: (Long) -> Boolean): Pair<Section, Section> {
        val dj = AutoDj(Random(6)); var mid = Section.CALM
        for (t in 0L until 20_000L step 50) {
            if (t == 12_000L) mid = dj.section
            dj.feed(t, 0.3f, t % 500 == 0L, false, kick = t < 12_000 && kick(t))
        }
        return mid to dj.section
    }

    @Test fun steadyKicksArePeakUntilTheyStop() = assertEquals(Section.PEAK to Section.GROOVE, kicks { it % 450 == 0L })

    @Test fun unevenOrSlowKicksAreNotPeak() {
        assertEquals(Section.GROOVE, kicks { it % 900 == 0L || it % 900 == 300L }.first)
        assertEquals(Section.GROOVE, kicks { it % 900 == 0L }.first)
    }

    private val everyHue = listOf(rgbF(255, 0, 64), rgbF(255, 138, 0), rgbF(255, 230, 0), rgbF(61, 255, 106), rgbF(0, 240, 255), rgbF(58, 91, 255), rgbF(176, 0, 255), rgbF(255, 0, 168)) // the default sync palette
    private fun colsOf(n: String) = PATTERNS.first { it.name == n }.cols

    @Test fun patternsMatchThePalette() {
        val m = patternsFor(listOf(rgbF(255, 0, 0), rgbF(0, 0, 255)))
        assertTrue(m.values.flatten().all { n -> colsOf(n).all { it in "RBW" } && colsOf(n) != "W" })
        assertTrue(m.getValue(Section.GROOVE).isNotEmpty() && m.getValue(Section.CALM).isEmpty())
        assertTrue(m.getValue(Section.PEAK).isNotEmpty()) // no peak pattern fits, so running ones
        assertEquals(m.getValue(Section.BUILD), m.getValue(Section.PEAK))
    }
    @Test fun orangeIsRedAndYellow() =
        assertTrue("Red-yellow gradual" in patternsFor(listOf(rgbF(255, 128, 0))).getValue(Section.CALM))
    @Test fun rainbowsNeedEveryHue() {
        assertEquals(9, patternsFor(everyHue).getValue(Section.PEAK).size)
        assertTrue(patternsFor(everyHue.take(4)).values.flatten().none { '7' in colsOf(it) })
    }
    @Test fun autoMixesPatternsAboutHalfTheTime() {
        val dj = AutoDj(Random(9)).also { it.patterns = patternsFor(everyHue) }
        val s = play(dj, 0, 600_000) { 0.3f }.map { it.second }
        val share = s.count { n -> PRESETS.none { it.name == n } } / s.size.toDouble()
        assertTrue("$share", share in 0.3..0.7)
        s.zipWithNext { a, b -> assertTrue(a != b) }
    }
    @Test fun aPatternThatNoLongerFitsIsLeftOnTheNextBeat() {
        val dj = AutoDj(Random(9)).also { it.patterns = patternsFor(everyHue) }
        var t = 0L
        while (PRESETS.any { it.name == dj.style } && t < 300_000) { play(dj, t, 500) { 0.3f }; t += 500 }
        assertTrue(PRESETS.none { it.name == dj.style })
        dj.patterns = emptyMap()
        play(dj, t, 550) { 0.3f }
        assertTrue(PRESETS.any { it.name == dj.style })
    }

    @Test fun hsvRoundTrip() {
        assertEquals(0xFF0000, hsvToRgb(0f, 1f, 1f))
        assertEquals(0x00FF00, hsvToRgb(120f, 1f, 1f))
        assertEquals(0x0000FF, hsvToRgb(240f, 1f, 1f))
        assertEquals(240f, rgbToHsv(0x0000FF)[0], 0.1f)
    }

    @Test fun paletteFindsVividHuesAndSkipsGreyAndBlack() {
        val px = IntArray(1024) { i ->
            when {
                i < 300 -> 0xFFFF1414.toInt() // red
                i < 450 -> 0xFF1414FF.toInt() // blue
                i < 520 -> 0xFF14FF14.toInt() // green
                i < 800 -> 0xFF808080.toInt() // grey
                else -> 0xFF000000.toInt() // black
            }
        }
        val pal = extractPalette(px)
        assertEquals(3, pal.size)
        val hues = pal.map { rgbToHsv(it)[0] }
        assertEquals(0f, hues[0], 8f) // most frequent first
        assertEquals(240f, hues[1], 8f)
        assertEquals(120f, hues[2], 8f)
        assertTrue(pal.all { rgbToHsv(it)[1] >= 0.8f && rgbToHsv(it)[2] == 1f })
    }

    @Test fun paletteOfGreyImageIsEmpty() = assertTrue(extractPalette(IntArray(100) { 0xFF777777.toInt() }).isEmpty())

    @Test fun paletteIgnoresTransparentPixels() = assertTrue(extractPalette(IntArray(100) { 0x00FF0000 }).isEmpty())

    @Test fun screenColorAveragesAndBoostsSaturation() {
        val red = screenColor(IntArray(10) { 0xFFFF0000.toInt() })
        assertEquals(255f, red[0], 1f); assertEquals(0f, red[1], 1f)
        val dull = screenColor(IntArray(10) { 0xFFC8648C.toInt() })
        assertTrue(dull[1] < 100f) // pushes the weak channel down
        val grey = screenColor(intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt()))
        assertEquals(grey[0], grey[2], 1f) // grey stays grey
        assertFalse(screenColor(IntArray(0)).any { it != 0f })
    }
}
