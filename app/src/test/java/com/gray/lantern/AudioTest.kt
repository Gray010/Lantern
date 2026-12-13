package com.gray.lantern

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Audio is synthesised here, so the whole chain (FFT, novelty, PLP, gate, bands) is judged on known beat times.
class AudioTest {
    private val rate = AUDIO_RATE

    private class Track(val pcm: ShortArray, val kicks: List<Double>)

    private class Run(val beats: List<Double>, val frames: List<Audio>) // beat times in seconds, one Audio per hop

    // Kicks (60 Hz decaying sine bursts) every beat, white-noise hats half a beat later, and a vocal-ish 300..3000 Hz bed
    // (30 sines, syllable-rate amplitude). segments = (bpm, seconds); silence zeroes a time span.
    private fun synth(segments: List<Pair<Double, Double>>, silence: ClosedFloatingPointRange<Double>? = null): Track {
        val rnd = Random(1)
        val total = (segments.sumOf { it.second } * rate).toInt()
        val x = DoubleArray(total)
        val kicks = ArrayList<Double>()
        var t = 0.3; var segEnd = 0.0
        for ((bpm, sec) in segments) {
            segEnd += sec
            val per = 60 / bpm
            while (t < segEnd) {
                kicks.add(t)
                val i = (t * rate).toInt()
                for (n in 0 until (0.25 * rate).toInt()) if (i + n < total) x[i + n] += 0.8 * exp(-n.toDouble() / rate / 0.07) * sin(2 * PI * 60 * n / rate)
                val j = ((t + per / 2) * rate).toInt()
                for (n in 0 until (0.04 * rate).toInt()) if (j + n < total) x[j + n] += 0.12 * exp(-n.toDouble() / rate / 0.012) * rnd.nextGaussian()
                t += per
            }
        }
        val f = DoubleArray(30) { 300 + 2700 * rnd.nextDouble() }
        val ph = DoubleArray(30) { 2 * PI * rnd.nextDouble() }
        for (n in 0 until total) {
            val s = n.toDouble() / rate
            var v = 0.0
            for (k in 0 until 30) v += sin(2 * PI * f[k] * s + ph[k])
            x[n] += 0.05 * (0.5 + 0.5 * sin(2 * PI * 3.7 * s)) * v / sqrt(30.0)
        }
        silence?.let { for (n in (it.start * rate).toInt() until minOf(total, (it.endInclusive * rate).toInt())) x[n] = 0.0 }
        return Track(ShortArray(total) { (x[it].coerceIn(-1.0, 1.0) * 32767).toInt().toShort() }, kicks)
    }

    private fun run(tr: Track, look: Int = 0, chunk: Int = HOP): Run {
        val an = Analyzer(); an.lookahead = look
        val beats = ArrayList<Double>(); val frames = ArrayList<Audio>()
        var fed = 0; var done = 0
        while (fed + chunk <= tr.pcm.size) {
            val a = an.feed(tr.pcm.copyOfRange(fed, fed + chunk), chunk, fed / 44L)
            fed += chunk
            if (a != null) { done++; frames.add(a); if (a.beat) beats.add(done * HOP.toDouble() / rate) }
        }
        return Run(beats, frames)
    }

    private fun err(beat: Double, kicks: List<Double>) = (kicks.minBy { abs(it - beat) }.let { beat - it }) * 1000 // ms, signed

    private val steady by lazy { synth(listOf(120.0 to 20.0)) }

    @Test fun fftMatchesDirectDft() {
        val rnd = Random(7)
        val n = 256
        val x = DoubleArray(n) { rnd.nextGaussian() }
        val re = x.copyOf(); val im = DoubleArray(n)
        fft(re, im)
        for (k in 0 until n) {
            var dr = 0.0; var di = 0.0
            for (i in 0 until n) { dr += x[i] * cos(2 * PI * k * i / n); di -= x[i] * sin(2 * PI * k * i / n) }
            assertEquals(dr, re[k], 1e-3); assertEquals(di, im[k], 1e-3)
        }
    }

    @Test fun beatsLandOnKicksAndNeverOnHats() {
        val r = run(steady)
        val late = r.beats.filter { it > 4.0 }
        assertTrue(late.size >= 28) // 32 kicks in 4..20 s
        for (b in late) assertTrue("beat at $b is ${err(b, steady.kicks)} ms from a kick", abs(err(b, steady.kicks)) <= 25)
        for (k in steady.kicks.filter { it in 4.5..19.5 }) assertTrue("no beat for kick at $k", late.any { abs(it - k) <= 0.025 })
    }

    @Test fun lockedPulseIsStableAndFindsTempo() {
        val r = run(steady).frames.drop((4 * FRAME_RATE).toInt())
        assertTrue(r.all { it.stability > 0.6f })
        assertEquals(120f, r.last().tempo, 3f)
    }

    @Test fun tempoChangeRelocksWithinFourBeats() {
        val tr = synth(listOf(100.0 to 12.0, 128.0 to 12.0))
        val after = 12.0 + 4 * 60 / 128.0
        val late = run(tr).beats.filter { it > after }
        assertTrue(late.size >= 15)
        for (b in late) assertTrue("beat at $b is ${err(b, tr.kicks)} ms from a kick", abs(err(b, tr.kicks)) <= 25)
    }

    @Test fun silenceGivesNoBeatsAndFadesToDark() {
        val tr = synth(listOf(120.0 to 20.0), 8.1..11.1)
        val r = run(tr)
        assertTrue(r.beats.none { it > 8.4 && it < 11.1 })
        assertTrue(r.beats.any { it > 12.5 }) // and the beat comes back with the music
        val m = PRESETS[3]; val s = SyncState()
        val pal = listOf(rgbF(255, 0, 0), rgbF(0, 255, 0))
        r.frames.forEachIndexed { i, a ->
            syncFrame(m, s, a, pal, 12, 1f)
            if (i == (10.8 * FRAME_RATE).toInt()) assertEquals(0f, s.env, 0f) // 2 s quiet + 0.5 s fade after 8.1 s
        }
    }

    @Test fun lookaheadMovesBeatsEarlierByWholeFrames() {
        val base = run(steady).beats.filter { it > 4.0 }.map { err(it, steady.kicks) }.average()
        for (n in intArrayOf(3, 6)) {
            val shifted = run(steady, n).beats.filter { it > 4.0 }.map { err(it, steady.kicks) }.average()
            assertEquals(-n * FRAME_MS.toDouble(), shifted - base, FRAME_MS.toDouble())
        }
    }

    @Test fun bandsFollowTheSpectrum() {
        fun tone(hz: Double) = Track(ShortArray(rate) { (0.5 * sin(2 * PI * hz * it / rate) * 32767).toInt().toShort() }, emptyList())
        val low = run(tone(60.0)).frames[40]
        assertTrue(low.bass > 0.3f && low.treble < 0.1f)
        val high = run(tone(8000.0)).frames[40]
        assertTrue(high.treble > 0.3f && high.bass < 0.1f)
    }

    @Test fun partialHopsAreCollected() {
        val an = Analyzer()
        val half = ShortArray(HOP / 2)
        assertNull(an.feed(half, half.size, 0))
        assertNotNull(an.feed(half, half.size, 0))
    }
}
