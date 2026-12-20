package com.gray.lantern

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncModesTest {
    private val pal = listOf(rgbF(255, 0, 0), rgbF(0, 255, 0), rgbF(0, 0, 255))
    private val quiet = Audio(0f, 0f, 0f, 0f, false)

    @Test fun silenceFadesToDarkAfterTwoSeconds() {
        val m = SyncMode("t", From.PALETTE, Reacts.VOLUME, Motion.DRIFT, 50)
        val s = SyncState()
        fun run(frames: Int) = (1..frames).map { syncFrame(m, s, quiet, pal, 50, 1f) }.last()
        assertTrue(run(20).max() > 0f) // 1 s: still lit (drift keeps a floor)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f), run(40), 0f) // 3 s
        val back = syncFrame(m, s, Audio(0.3f, 0f, 0f, 0f, false), pal, 50, 1f)
        assertTrue(back.max() > 0f) // sound resumes at once
    }

    @Test fun beatAdvancesPaletteInStep() {
        val m = PRESETS[0]
        val s = SyncState()
        val loud = Audio(0.5f, 0f, 0f, 0f, false)
        assertArrayEquals(pal[0], syncFrame(m, s, loud, pal, 50, 2f), 0.01f)
        assertArrayEquals(pal[1], syncFrame(m, s, loud.copy(beat = true), pal, 50, 2f), 0.01f)
        assertArrayEquals(pal[1], syncFrame(m, s, loud, pal, 50, 2f), 0.01f) // no beat: stays
    }

    @Test fun bassHeavySpectrumIsRed() {
        val s = SyncState()
        var c = FloatArray(3)
        repeat(20) { c = syncFrame(PRESETS[1], s, Audio(0.3f, 1f, 0.1f, 0.05f, false), pal, 50, 2f) }
        assertTrue(c[0] > c[1] && c[0] > c[2])
    }

    @Test fun autoGainFillsRangeForQuietAndLoudSources() {
        val quietSrc = AutoGain(); val loudSrc = AutoGain()
        var q = 0f; var l = 0f
        for (i in 0 until 50) { q = quietSrc.norm(0.05f, i * 23L); l = loudSrc.norm(0.5f, i * 23L) }
        assertEquals(1f, q, 0.01f) // peak follows the quiet source up
        assertEquals(1f, l, 0.01f)
        assertEquals(0.5f, quietSrc.norm(0.025f, 1200), 0.01f) // half the peak is half the range
    }

    @Test fun autoGainReleasesOverFiveSeconds() {
        val g = AutoGain()
        g.norm(0.5f, 0)
        val soon = g.norm(0.05f, 100)
        val later = g.norm(0.05f, 10_100)
        assertTrue(soon < 0.11f) // just after a loud peak the quiet sound is small
        assertTrue(later > 0.6f) // ten seconds later the peak has released
    }

    @Test fun autoGainFloorKeepsHissDown() = assertTrue(AutoGain().norm(0.002f, 0) < 0.11f)

    @Test fun trimIsPlusMinusTwelveDb() {
        assertEquals(1f, trimOf(50), 0.001f)
        assertEquals(3.98f, trimOf(100), 0.02f)
        assertEquals(0.25f, trimOf(0), 0.02f)
    }

    @Test fun flashPeaksAtOneAndDecaysToGlow() {
        val m = PRESETS[2]
        val s = SyncState()
        val hit = syncFrame(m, s, Audio(0.5f, 0f, 0f, 0f, true), pal, 50, 1f)
        assertEquals(255f, hit.max(), 0.01f) // full on the beat
        var c = hit
        repeat(8) { c = syncFrame(m, s, Audio(0.5f, 0f, 0f, 0f, false), pal, 50, 1f) } // 400 ms
        assertEquals(0.15f * 0.5f * 255f, c.max(), 0.01f) // dim glow with music, not black
    }

    @Test fun flashSpeedLengthensDecay() {
        fun after(speed: Int): Float {
            val s = SyncState()
            val m = SyncMode("t", From.PALETTE, Reacts.BEAT, Motion.FLASH, speed)
            syncFrame(m, s, Audio(0.5f, 0f, 0f, 0f, true), pal, 50, 1f)
            return (1..3).map { syncFrame(m, s, Audio(0.5f, 0f, 0f, 0f, false), pal, 50, 1f) }.last().max()
        }
        assertEquals(0.15f * 0.5f * 255f, after(0), 0.01f) // 150 ms is past the 120 ms decay: back to the glow
        assertTrue(after(100) > 100f) // 400 ms decay still lit
    }

    // Loud, compressed music: rms rises only ~10% on a kick, but the bass band jumps.
    @Test fun compressedKickIsABeat() {
        val rate = 44100; val an = Analyzer(rate); val buf = ShortArray(1024)
        var beats = 0; var t = 0
        for (blk in 0 until 172) { // ~4 s, kick every 500 ms
            val now = blk * 1024L * 1000 / rate
            val kick = now % 500 < 60
            for (i in buf.indices) {
                val x = (t + i).toDouble() / rate
                val v = 0.3 * Math.sin(2 * Math.PI * 1000 * x) + (if (kick) 0.15 else 0.02) * Math.sin(2 * Math.PI * 60 * x)
                buf[i] = (v * 32767).toInt().toShort()
            }
            t += buf.size
            if (an.feed(buf, buf.size, now).beat) beats++
        }
        assertTrue("beats=$beats", beats in 6..9)
    }

    // Decaying kick every 500 ms in silence (the Java onset detector alone, aubio cannot load on the JVM): about one beat per kick.
    @Test fun cleanKicksAreBeats() {
        val rate = 44100; val an = Analyzer(rate); val buf = ShortArray(1024)
        var beats = 0
        for (blk in 0 until 172) { // ~4 s
            val now = blk * 1024L * 1000 / rate
            for (i in buf.indices) {
                val ph = now % 500 / 1000.0 + i / rate.toDouble()
                val v = 0.8 * Math.exp(-ph * 30) * (Math.sin(2 * Math.PI * 100 * ph) + 0.5 * Math.sin(2 * Math.PI * 2000 * ph))
                buf[i] = Math.round(v * 32767).toInt().toShort()
            }
            if (an.feed(buf, buf.size, now).beat) beats++
        }
        assertTrue("beats=$beats", beats in 6..8)
    }
}
