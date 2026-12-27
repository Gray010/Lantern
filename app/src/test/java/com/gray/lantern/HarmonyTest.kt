package com.gray.lantern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class HarmonyTest {
    private val rate = 44100
    private var t = 0

    private fun hz(midi: Int) = 440.0 * 2.0.pow((midi - 69) / 12.0)

    // Feeds [seconds] of [sample] in blocks of [block].
    private fun play(h: Harmony, seconds: Double, block: Int = 1024, sample: (Int) -> Double) {
        var left = (seconds * rate).toInt()
        while (left > 0) {
            val n = minOf(block, left)
            var sq = 0.0
            val b = ShortArray(n) { val v = sample(t + it); sq += v * v; (v * 32767).toInt().toShort() }
            h.feed(b, n, sqrt(sq / n).toFloat())
            t += n; left -= n
        }
    }

    // Sines: MIDI note to amplitude.
    private fun mixOf(vararg notes: Pair<Int, Double>): (Int) -> Double =
        { i -> notes.sumOf { (m, a) -> a * sin(2 * PI * hz(m) * i / rate) } }

    private fun triad(a: Int, b: Int, c: Int) = mixOf(a to 0.2, b to 0.2, c to 0.2)

    private val c = triad(60, 64, 67)
    private val am = triad(57, 60, 64)
    private val f = triad(53, 57, 60)
    private val g = triad(55, 59, 62)

    private fun loop(block: Int) {
        val h = Harmony(rate)
        val got = (0 until 8).map { play(h, 2.0, block, listOf(c, am, f, g)[it % 4]); h.chord }
        assertEquals(listOf(0, 1, 2, 3, 0, 1, 2, 3), got)
    }

    @Test fun chordsAreNumberedInOrderAndComeBack() = loop(1024)

    @Test fun oddBlockSizesWork() = loop(777)

    @Test fun noiseIsNotAChord() {
        val h = Harmony(rate); val rnd = Random(1)
        repeat(200) {
            play(h, 0.05) { rnd.nextDouble(-0.3, 0.3) }
            assertEquals(-1, h.chord)
        }
    }

    @Test fun aRisingLeadRisesInTone() {
        val h = Harmony(rate)
        val tones = listOf(60, 62, 64, 67, 69, 72).map {
            play(h, 1.0, sample = mixOf(it to 0.4, 48 to 0.03, 52 to 0.03, 55 to 0.03))
            assertNotNull("$it", h.tone)
            h.tone!!
        }
        assertTrue("$tones", tones.zipWithNext().all { (a, b) -> b >= a } && tones.last() > tones.first() + 0.3f)
    }

    @Test fun anEvenChordHasNoLead() {
        val h = Harmony(rate)
        play(h, 2.0, sample = c)
        assertNull(h.tone)
    }

    @Test fun aLongSilenceIsANewSong() {
        val h = Harmony(rate)
        play(h, 2.0, sample = c)
        play(h, 2.0, sample = g)
        assertEquals(1, h.chord)
        play(h, 1.0) { 0.0 }
        assertEquals(1, h.chord) // a short pause keeps them
        play(h, 2.0) { 0.0 }
        assertEquals(-1, h.chord)
        play(h, 2.0, sample = g)
        assertEquals(0, h.chord)
    }
}
