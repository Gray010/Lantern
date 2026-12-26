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

    private fun au(rms: Float, beat: Boolean, kick: Boolean = false, hat: Boolean = false, chroma: FloatArray? = null) =
        Audio(rms, 0f, 0f, 0f, beat, kick = kick, hat = hat, chroma = chroma)

    private fun note(i: Long) = FloatArray(12).also { it[(i % 12).toInt()] = 1f }

    // 50 ms steps; a beat every 500 ms unless [beats] is false. Returns (time, style) at each change.
    private fun play(
        dj: AutoDj, from: Long, ms: Long, beats: Boolean = true, chroma: (Long) -> FloatArray? = { null }, rms: (Long) -> Float,
    ): List<Pair<Long, String>> {
        val out = ArrayList<Pair<Long, String>>()
        for (t in from until from + ms step 50) {
            val n = dj.changes
            dj.feed(t, au(rms(t - from), beats && t % 500 == 0L, chroma = chroma(t)), false)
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
        assertTrue(dj.style in suitedOf(PRESETS).getValue(Section.CALM))
    }

    @Test fun aSteadySongKeepsItsFirstStyle() {
        assertEquals(1, play(AutoDj(Random(3)), 0, 600_000, chroma = { note(0) }) { 0.3f }.size)
        // with no beats at all there is one more, when the part is found to be calm
        assertEquals(2, play(AutoDj(Random(3)), 0, 600_000, beats = false) { 0.3f }.size)
    }

    @Test fun aNewSoundChangesTheStyleWithin12Beats() {
        val dj = AutoDj(Random(3))
        play(dj, 0, 32_000, chroma = { note(0) }) { 0.3f } // 64 beats
        assertEquals(1, dj.changes)
        play(dj, 32_000, 6000, chroma = { note(5) }) { 0.3f }
        assertEquals(2, dj.changes)
    }

    @Test fun aRepeatingChordLoopIsNotANewSound() =
        assertEquals(1, play(AutoDj(Random(3)), 0, 600_000, chroma = { note(it / 2000 % 4) }) { 0.3f }.size) // 4 chords, 4 beats each

    @Test fun louderAndQuieterPartsStillChange() {
        val dj = AutoDj(Random(3))
        play(dj, 0, 20_000) { 0.3f }
        assertEquals(1, dj.changes)
        play(dj, 20_000, 5000) { 0.1f }
        assertTrue(dj.changes >= 2 && dj.style in suitedOf(PRESETS).getValue(Section.CALM))
    }

    // A new note every 24 s: something for Auto to change on.
    private val changing: (Long) -> FloatArray? = { note(it / 24_000) }

    @Test fun grooveOrderIsNotAFixedCycle() {
        val s = play(AutoDj(Random(3)), 0, 2_400_000, chroma = changing) { 0.3f }.map { it.second }
        assertTrue("${s.size}", s.size > 50)
        s.zipWithNext { a, b -> assertTrue(a != b) }
        assertTrue(s.windowed(3).any { it[0] == it[2] }) // a fixed 3-cycle never goes A B A
    }

    @Test fun steadyLoudnessStaysGroove() {
        val dj = AutoDj(Random(6))
        for (t in 0L until 60_000 step 50) {
            dj.feed(t, au(0.3f, t % 500 == 0L), false)
            assertEquals(Section.GROOVE, dj.section)
        }
    }

    @Test fun aQuarterLouderIsAPeak() {
        val dj = AutoDj(Random(7))
        play(dj, 0, 20_000) { 0.3f }
        play(dj, 20_000, 5000) { 0.375f }
        assertEquals(Section.PEAK, dj.section)
        assertTrue(dj.style in suitedOf(PRESETS).getValue(Section.PEAK))
    }

    @Test fun peakAfterADropEndsWhenTheMusicComesBackDown() {
        val dj = AutoDj(Random(8))
        play(dj, 0, 10_000) { 0.3f }
        dj.feed(10_000, au(0.5f, true), true)
        play(dj, 10_050, 5000) { 0.5f }
        assertEquals(Section.PEAK, dj.section)
        play(dj, 15_050, 4000) { 0.3f }
        assertEquals(Section.GROOVE, dj.section)
    }

    @Test fun autoChangesOnABeat() {
        val c = play(AutoDj(Random(4)), 0, 120_000) { 0.3f }
        assertTrue(c.all { it.first % 500 == 0L })
    }

    @Test fun keepThisHoldsThroughADropAndANewPart() {
        val dj = AutoDj(Random(5))
        play(dj, 0, 20_000) { 0.3f }
        dj.hold = true
        val kept = dj.style
        dj.feed(20_000, au(0.5f, true), true)
        play(dj, 20_050, 8000) { 0.1f }
        assertEquals(Section.CALM, dj.section)
        assertEquals(1, dj.changes)
        assertEquals(kept, dj.style)
        dj.hold = false
        play(dj, 28_050, 500) { 0.1f } // the part moved on: it follows on the next beat
        assertEquals(2, dj.changes)
        assertTrue(dj.style in suitedOf(PRESETS).getValue(Section.CALM))
    }

    @Test fun aPartWithNothingTickedPlaysPulse() {
        val none = suitedOf(emptyList())
        assertTrue(Section.entries.all { none.getValue(it) == listOf("Pulse") })
        val dj = AutoDj(Random(1), none)
        play(dj, 0, 20_000) { 0.3f }
        play(dj, 20_000, 5000) { 0.1f } // a one-item pool, and the current style is that item
        assertTrue(dj.changes >= 2)
        assertEquals("Pulse", dj.style)
    }

    @Test fun anOwnStyleNamedLikeAPatternStaysAStyle() {
        val mine = SyncMode("Red running", From.PALETTE, Reacts.BEAT, Motion.STEP, 50, parts = Section.entries.toSet())
        val dj = AutoDj(Random(1), suitedOf(listOf(mine))).also { it.own = setOf(mine.name) }
        play(dj, 0, 30_000) { 0.3f }
        assertEquals("Red running", dj.style) // as a pattern it would have changed colour
    }

    @Test fun anAccentedBassMarksBeatOne() {
        val c = BarClock()
        for (i in 0 until 32) {
            c.beat(if (i % 4 == 0) 2f else 1f, null)
            if (i < 15) assertTrue(c.one == null) else assertEquals("beat $i", i % 4 == 0, c.one)
        }
    }

    @Test fun equalBeatsLeaveBeatOneUnknown() {
        val c = BarClock()
        for (i in 0 until 40) { c.beat(1f, FloatArray(12) { 1f / 12 }); assertTrue(c.one == null) }
    }

    @Test fun dropCutsAtOnceToAPeakStyle() {
        val dj = AutoDj(Random(5))
        play(dj, 0, 6000) { 0.3f }
        assertFalse(dj.cut)
        val n = dj.changes
        dj.feed(6010, au(0.9f, false), true)
        assertEquals(n + 1, dj.changes)
        assertTrue(dj.cut)
        assertTrue(dj.style in suitedOf(PRESETS).getValue(Section.PEAK))
    }

    // Kicks every 450 ms while [kick] says, hats while [hat] says, a beat every 500 ms; loudness never changes. Returns the section at each step.
    private fun drums(dj: AutoDj, ms: Long, kick: (Long) -> Boolean = { it % 450 == 0L }, hat: (Long) -> Boolean): Map<Long, Section> =
        (0L until ms step 50).associateWith { t -> dj.feed(t, au(0.3f, t % 500 == 0L, kick(t), hat(t)), false); dj.section }

    @Test fun steadyKicksWithHitsArePeak() =
        assertEquals(Section.PEAK, drums(AutoDj(Random(6)), 12_000) { it % 500 == 0L }.getValue(11_950L))

    @Test fun energySaysHowBusyAPeakMustBe() {
        assertEquals(Section.GROOVE, drums(AutoDj(Random(6)).also { it.energy = 0 }, 12_000) { false }.getValue(11_950L))
        assertEquals(Section.PEAK, drums(AutoDj(Random(6)), 12_000) { false }.getValue(11_950L))
    }

    @Test fun kicksThatStopAreCalmAndPeakWhenTheyReturn() {
        val s = drums(AutoDj(Random(6)), 24_000, { it % 450 == 0L && it !in 12_000L until 20_000L }) { it % 500 == 0L }
        assertEquals(Section.PEAK, s.getValue(11_950L))
        assertEquals(Section.CALM, s.getValue(15_000L))
        assertEquals(Section.PEAK, s.getValue(23_950L))
    }

    @Test fun hitsSpeedingUpWithoutTheKickAreABuild() {
        val s = drums(AutoDj(Random(6)), 18_000, { it < 12_000 && it % 450 == 0L }) { if (it < 14_000) it % 500 == 0L else it % 200 == 0L }
        assertEquals(Section.BUILD, s.getValue(15_500L))
    }

    @Test fun slowKicksAreNotPeakButBusyUnevenOnesAre() {
        assertEquals(Section.GROOVE, drums(AutoDj(Random(6)), 12_000, { it % 900 == 0L }) { it % 500 == 0L }.getValue(11_950L))
        assertEquals(Section.PEAK, drums(AutoDj(Random(6)), 12_000, { it % 900 == 0L || it % 900 == 300L }) { it % 500 == 0L }.getValue(11_950L))
    }

    // 10 ms steps, loudness never changes; [kick] and [snare] get the position in a bar of four beats. A beat on every hit.
    private fun song(bpm: Int, energy: Int, kick: List<Double>, snare: List<Double>): Section {
        val dj = AutoDj(Random(6)).also { it.energy = energy }
        val beat = 60_000.0 / bpm
        fun times(at: List<Double>) = (0 until 40).flatMap { bar -> at.map { Math.round((bar * 4 + it) * beat / 10) * 10 } }.toSet()
        val k = times(kick); val s = times(snare)
        for (t in 0L until 20_000L step 10) dj.feed(t, Audio(0.3f, 0f, 0f, 0f, t in k || t in s, kick = t in k, snare = t in s, bpm = bpm.toFloat()), false)
        return dj.section
    }

    @Test fun fastUnevenDrumsReachPeak() {
        assertEquals(Section.PEAK, song(174, 50, listOf(0.0, 2.5), listOf(1.0, 3.0)))
        assertEquals(Section.GROOVE, song(174, 0, listOf(0.0, 2.5), listOf(1.0, 3.0)))
        assertEquals(Section.PEAK, song(128, 50, listOf(0.0, 1.0, 2.0, 3.0), emptyList()))
        assertEquals(Section.GROOVE, song(100, 50, listOf(0.0, 2.0), listOf(1.0, 3.0)))
    }

    private val everyHue = listOf(rgbF(255, 0, 64), rgbF(255, 138, 0), rgbF(255, 230, 0), rgbF(61, 255, 106), rgbF(0, 240, 255), rgbF(58, 91, 255), rgbF(176, 0, 255), rgbF(255, 0, 168)) // the default sync palette
    private fun colsOf(n: String) = PATTERNS.first { it.name == n }.cols

    @Test fun patternsMatchThePalette() {
        val m = patternsFor(listOf(rgbF(255, 0, 0), rgbF(0, 0, 255)), false)
        assertTrue(m.values.flatten().all { n -> colsOf(n).all { it in "RBW" } && colsOf(n) != "W" })
        assertTrue(m.getValue(Section.GROOVE).isNotEmpty() && m.getValue(Section.CALM).isEmpty())
        assertTrue(m.getValue(Section.PEAK).isNotEmpty())
    }
    @Test fun orangeIsRedAndYellow() =
        assertTrue("Red-yellow gradual" in patternsFor(listOf(rgbF(255, 128, 0)), false).getValue(Section.CALM))
    @Test fun rainbowsNeedEveryHue() {
        assertEquals(39, patternsFor(everyHue, false).getValue(Section.PEAK).size) // all but the three all-white ones
        assertTrue(patternsFor(everyHue.take(4), false).values.flatten().none { '7' in colsOf(it) })
    }
    @Test fun autoMixesPatternsAboutHalfTheTime() {
        val dj = AutoDj(Random(9)).also { it.patterns = patternsFor(everyHue, true) }
        val s = play(dj, 0, 4_800_000, chroma = changing) { 0.3f }.map { it.second }
        val share = s.count { n -> PRESETS.none { it.name == n } } / s.size.toDouble()
        assertTrue("$share", share in 0.3..0.7)
        s.zipWithNext { a, b -> assertTrue(a != b) }
    }
    @Test fun aPatternThatNoLongerFitsIsLeftOnTheNextBeat() {
        val dj = AutoDj(Random(9)).also { it.patterns = patternsFor(everyHue, true) }
        var t = 0L
        while (PRESETS.any { it.name == dj.style } && t < 600_000) { play(dj, t, 500, chroma = changing) { 0.3f }; t += 500 }
        assertTrue(PRESETS.none { it.name == dj.style })
        dj.patterns = emptyMap()
        play(dj, t, 550) { 0.3f }
        assertTrue(PRESETS.any { it.name == dj.style })
    }

    private fun moveOf(n: String) = PATTERNS.first { it.name == n }.move

    // Beats every 500 ms; returns (time, pattern) each time the pattern changes.
    private fun colours(dj: AutoDj, from: Long, ms: Long, rms: Float = 0.3f, bpm: Float = 0f): List<Pair<Long, String>> {
        val out = ArrayList<Pair<Long, String>>()
        for (t in from until from + ms step 50) {
            val was = dj.style
            dj.feed(t, au(rms, t % 500 == 0L).copy(bpm = bpm), false)
            if (dj.style != was) out.add(t to dj.style)
        }
        return out
    }
    private fun gaps(c: List<Pair<Long, String>>) = c.zipWithNext { a, b -> b.first - a.first }
    private fun locked(id: Int) = AutoDj(Random(1), patternSuited(false)).also { it.lock = findPattern(id) }

    @Test fun theSectionDoesNotChangeTheCount() {
        val dj = locked(0x19) // red tail
        val groove = colours(dj, 0, 22_000, bpm = 120f)
        assertEquals(Section.GROOVE, dj.section)
        assertEquals("Green tail", groove[0].second)
        dj.feed(22_000, au(0.3f, true).copy(bpm = 120f), true)
        val peak = colours(dj, 22_050, 6000, bpm = 120f)
        assertEquals(Section.PEAK, dj.section)
        val calm = colours(dj, 28_050, 6000, 0.1f, 120f)
        assertEquals(Section.CALM, dj.section)
        val all = groove + peak + calm
        assertTrue("$all", all.size > 30 && gaps(all).all { it == 1000L }) // every 2 beats throughout
        assertTrue(all.all { moveOf(it.second) == "tail" })
    }

    @Test fun paceSetsTheBeatsBetweenColours() {
        for ((pace, gap) in listOf(0 to 2000L, 1 to 1000L, 2 to 500L)) {
            val c = colours(locked(0x19).also { it.pace = pace }, 0, 20_000, bpm = 120f)
            assertTrue("$pace $c", c.size > 8 && gaps(c).all { it == gap })
        }
        // tempo unknown: Faster stays at 2 beats
        assertTrue(gaps(colours(locked(0x19).also { it.pace = 2 }, 0, 20_000)).all { it == 1000L })
    }

    @Test fun fasterTakesTwoBeatsOnAFastSong() {
        val dj = locked(0x19).also { it.pace = 2 }
        val beats = (0 until 60).map { Math.round(it * 60_000.0 / 174 / 10) * 10 }.toSet()
        val out = ArrayList<Long>()
        for (t in 0L until 20_000 step 10) {
            val was = dj.style
            dj.feed(t, au(0.3f, t in beats).copy(bpm = 174f), false)
            if (dj.style != was) out.add(t)
        }
        assertTrue("$out", out.size > 20 && out.zipWithNext { a, b -> b - a }.all { it in 680L..700L })
    }

    @Test fun changesLandOnBeatOne() {
        for ((pace, every) in listOf(0 to 4, 1 to 2)) {
            val dj = locked(0x19).also { it.pace = pace }
            val out = ArrayList<Long>()
            for (t in 0L until 60_000 step 50) {
                val was = dj.style
                // the bass accent, so beat 1, is on the 2nd, 6th, 10th... beat
                dj.feed(t, au(0.3f, t % 500 == 0L).copy(bass = if (t / 500 % 4 == 1L) 2f else 1f, bpm = 120f), false)
                if (dj.style != was && t > 12_000) out.add(t)
            }
            assertTrue("$pace $out", out.size > 10 && out.all { (it / 500 - 1) % every == 0L })
        }
    }

    @Test fun aDropDoesNotSwallowADueColour() {
        val dj = locked(0x19)
        colours(dj, 0, 5500, bpm = 120f)
        val was = dj.style
        dj.feed(5500, au(0.3f, true).copy(bpm = 120f), true) // changes fall on 500, 1500, ... 5500
        assertTrue(dj.style != was)
    }

    @Test fun aMissedBeatDoesNotShiftTheGrid() {
        val dj = locked(0x19)
        val out = ArrayList<Long>()
        for (t in 0L until 20_000 step 50) {
            val was = dj.style
            dj.feed(t, au(0.3f, t % 500 == 0L && t != 5000L && t != 9500L).copy(bpm = 120f), false)
            if (dj.style != was) out.add(t)
        }
        assertTrue("$out", 5500L in out && 10_000L in out) // 9500 was due: it follows on the next beat
        assertTrue("$out", out.filter { it != 10_000L }.all { it % 1000 == 500L })
    }

    // Beats every 500 ms; the times the pattern turns round.
    private fun flips(dj: AutoDj, from: Long, ms: Long, rms: Float = 0.3f): List<Long> {
        val out = ArrayList<Long>()
        for (t in from until from + ms step 50) {
            val was = dj.reverse; val style = dj.style
            dj.feed(t, au(rms, t % 500 == 0L), false)
            if (dj.reverse != was) { out.add(t); assertTrue("with the colour", dj.style != style || moveOf(dj.style) == "Magic") }
        }
        return out
    }

    @Test fun itTurnsRoundEvery16BeatsInAGrooveAnd8InAPeak() {
        val dj = locked(0x19) // red tail
        assertFalse(dj.reverse) // a locked pattern starts its chosen way
        val groove = flips(dj, 0, 30_000)
        assertTrue("$groove", groove.size >= 3 && groove.zipWithNext { a, b -> b - a }.all { it == 8000L })
        dj.feed(30_000, au(0.3f, true), true)
        val peak = flips(dj, 30_050, 20_000)
        assertEquals(Section.PEAK, dj.section)
        assertTrue("$peak", peak.size >= 4 && peak.zipWithNext { a, b -> b - a }.all { it == 4000L })
    }

    @Test fun aDrumFillInAPeakTurnsItSooner() {
        val dj = locked(0x19)
        // a fill at the end of every 4 beats
        fun heard(t: Long) = au(0.3f, t % 500 == 0L, kick = t % 2000 == 1700L || t % 2000 == 1900L)
            .copy(snare = t % 2000 == 1800L || t % 2000 == 1900L, bpm = 120f)
        for (t in 0L until 6000 step 50) dj.feed(t, heard(t), false)
        dj.feed(6000, heard(6000), true)
        val out = ArrayList<Long>()
        for (t in 6050L until 20_000 step 50) {
            val was = dj.reverse; val style = dj.style
            dj.feed(t, heard(t), false)
            if (dj.reverse != was) { out.add(t); assertTrue("with the colour", dj.style != style) }
        }
        assertEquals(Section.PEAK, dj.section)
        assertTrue("$out", out.size >= 4 && out.zipWithNext { a, b -> b - a }.all { it == 2000L })
    }

    @Test fun calmNeverTurnsRound() {
        val dj = locked(0x19)
        flips(dj, 0, 22_000)
        flips(dj, 22_000, 3000, 0.1f)
        assertEquals(Section.CALM, dj.section)
        assertTrue(flips(dj, 25_000, 6000, 0.1f).isEmpty())
    }

    @Test fun aOneWayPatternNeverTurnsAndOneColourTurnsAlone() {
        assertTrue(flips(locked(0xD4), 0, 30_000).isEmpty())
        assertTrue(flips(locked(0x01), 0, 30_000).size >= 3) // Magic has one colour
    }

    @Test fun aMovementWithOneColourStays() = assertTrue(colours(locked(0xD4), 0, 30_000).isEmpty())

    @Test fun aNewColourKeepsTheMovement() {
        val dj = AutoDj(Random(1), patternSuited(false))
        var recoloured = 0
        for (t in 0L until 60_000L step 50) {
            val was = dj.style; val n = dj.changes
            dj.feed(t, au(0.3f, t % 500 == 0L), false)
            if (dj.changes == n && dj.style != was) { assertEquals(moveOf(was), moveOf(dj.style)); recoloured++ }
        }
        assertTrue("$recoloured", recoloured > 10)
    }

    @Test fun flashingPatternsOnlyAtPeaksAndOnlyWhenOn() {
        fun flashing(m: Map<Section, List<String>>) = m.filterValues { l -> l.any { moveOf(it) in FLASHY_MOVES } }.keys
        assertEquals(setOf(Section.PEAK), flashing(patternSuited(true)))
        assertTrue(flashing(patternSuited(false)).isEmpty())
        assertTrue(flashing(patternsFor(everyHue, false)).isEmpty())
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
