package com.gray.lantern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PatternSyncTest {
    private val soft = Audio(0.2f, 0f, 0f, 0f, false, 0f)
    private fun PatternSync.at(now: Long, want: Int? = 0x27, a: Audio = soft, s: Section = Section.GROOVE, climb: Float? = null, user: Int = 80) =
        frame(now, want, a, s, climb, user, 50, 1f)

    @Test fun picksOnlyRealAndGentlePatterns() {
        val suited = patternSuited(false)
        val names = suited.values.flatten()
        assertEquals(Section.entries.toSet(), suited.keys)
        assertTrue(suited.values.all { it.size >= 3 })
        assertTrue(names.all { n -> PATTERNS.any { it.name == n } })
        assertTrue(names.none { "strobe" in it || "jump" in it || "marquee" in it })
        assertEquals(42, suited.getValue(Section.PEAK).size) // tails 8, open and close 13, running 12, race, wave and flush 9
        assertEquals(58, patternSuited(true).getValue(Section.PEAK).size)
    }
    @Test fun nothingFollowsAPatternFor400Ms() {
        val p = PatternSync()
        val first = p.at(1000)
        assertEquals(0x27, first.pattern); assertEquals(80, first.bright); assertNull(first.speed)
        for (t in 1050L..1350L step 50) { val s = p.at(t, a = soft.copy(beat = true)); assertNull(s.pattern); assertNull(s.bright); assertNull(s.speed) }
        assertNotNull(p.at(1400).speed)
    }
    @Test fun noPatternYetSendsNothing() { val s = PatternSync().at(1000, want = null); assertNull(s.pattern); assertNull(s.bright); assertNull(s.speed) }
    @Test fun beatHitsYourSettingThenEases() {
        val p = PatternSync(); p.at(0)
        repeat(20) { p.at(500L + it * 50) } // settled
        assertEquals(80, p.at(1600, a = soft.copy(beat = true)).bright)
        var low = 80
        for (t in 1650L..2200L step 50) p.at(t).bright?.let { low = it }
        assertEquals(48, low)
    }
    private fun restAfter(ms: Long): Int { // loud music, one beat at 500 ms, last brightness sent after [ms]
        val p = PatternSync(); val loud = soft.copy(level = 0.9f); var b = 0
        p.at(0, a = loud); p.at(500, a = loud.copy(beat = true))
        for (t in 550L..500 + ms step 50) p.at(t, a = loud).bright?.let { b = it }
        return b
    }
    @Test fun loudSongsStillDip() = assertEquals(55, restAfter(400))
    @Test fun noBeatsRestsBrighter() = assertEquals(68, restAfter(3000))
    @Test fun brightnessStaysBetween1AndYourSetting() {
        for (user in listOf(1, 50, 100)) {
            val p = PatternSync()
            for (i in 0..200) p.at(i * 50L, a = Audio(if (i < 100) 0.5f else 0f, 0f, 0f, 0f, i % 10 == 0, 1f), user = user).bright?.let { assertTrue("$it", it in 1..user) }
        }
    }
    @Test fun silenceFadesToOnePercent() {
        val p = PatternSync(); var b = 0
        for (i in 0..100) p.at(i * 50L, a = Audio(0f, 0f, 0f, 0f, false, 0f)).bright?.let { b = it }
        assertEquals(1, b)
    }
    @Test fun patternChangeInSilenceStaysDark() {
        val p = PatternSync(); val silent = Audio(0f, 0f, 0f, 0f, false, 0f)
        for (i in 0..100) p.at(i * 50L, a = silent)
        val s = p.at(5050, want = 0x29, a = silent)
        assertEquals(0x29, s.pattern); assertEquals(1, s.bright)
    }
    @Test fun aPatternStartingAfterSilenceElsewhereStaysDark() { // Auto was on a normal style: no pattern wanted
        val p = PatternSync(); val silent = Audio(0f, 0f, 0f, 0f, false, 0f)
        for (i in 0..100) p.at(i * 50L, want = null, a = silent)
        assertEquals(1, p.at(5050, a = silent).bright)
    }
    @Test fun speedFollowsTheSong() {
        fun speed(s: Section, bpm: Float = 0f, climb: Float? = null): Int { val p = PatternSync(); p.at(0, s = s); return p.at(2000, a = soft.copy(bpm = bpm), s = s, climb = climb).speed!! }
        assertEquals(25, speed(Section.CALM)); assertEquals(50, speed(Section.GROOVE)); assertEquals(90, speed(Section.PEAK))
        assertEquals(30, speed(Section.GROOVE, 70f)); assertEquals(70, speed(Section.GROOVE, 180f)); assertEquals(70, speed(Section.GROOVE, 220f))
        assertEquals(40, speed(Section.BUILD, climb = 0f)); assertEquals(90, speed(Section.BUILD, climb = 1f))
    }
    @Test fun speedChangesAtMostOnceASecond() {
        val p = PatternSync(); p.at(0, s = Section.BUILD, climb = 0f)
        val sent = (0..160).count { p.at(500L + it * 50, s = Section.BUILD, climb = it / 160f).speed != null } // 8 s
        assertTrue("$sent", sent in 5..9)
    }
    @Test fun resetSendsThePatternAgain() { val p = PatternSync(); p.at(0); p.reset(); assertEquals(0x27, p.at(5000).pattern) }
    @Test fun djPlaysPatterns() {
        val suited = patternSuited(true)
        val dj = AutoDj(Random(1), suited)
        for (t in 0L..30_000L step 50) dj.feed(t, soft.copy(rms = if (t < 20_000) 0.3f else 0.1f, beat = t % 500 == 0L), false) // a quieter part
        assertTrue(dj.changes >= 2); assertTrue(dj.style in suited.getValue(dj.section))
    }
}
