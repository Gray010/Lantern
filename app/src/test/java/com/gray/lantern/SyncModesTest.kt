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
        fun run(frames: Int): Float { repeat(frames) { syncFrame(m, s, quiet, pal, 50, 1f) }; return s.env }
        assertTrue(run(20) > 0f) // 1 s: still lit (drift keeps a floor)
        assertEquals(0f, run(40), 0f) // 3 s: the strip brightness goes to 0
        syncFrame(m, s, Audio(0.3f, 0f, 0f, 0f, false), pal, 50, 1f)
        assertTrue(s.env > 0f) // sound resumes at once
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

    @Test fun flashPeaksAtOneAndDecaysToDark() {
        val m = PRESETS[2]
        val s = SyncState()
        val hit = syncFrame(m, s, Audio(0.5f, 0f, 0f, 0f, true), pal, 50, 1f)
        assertEquals(255f, hit.max(), 0.01f) // the hue itself is never dimmed
        assertEquals(1f, s.env, 0.01f) // full brightness on the beat
        repeat(8) { syncFrame(m, s, Audio(0.5f, 0f, 0f, 0f, false), pal, 50, 1f) } // 400 ms
        assertEquals(0f, s.env, 0f)
    }

    @Test fun flashSpeedLengthensDecay() {
        fun after(speed: Int): Float { // brightness pulse left after 150 ms
            val s = SyncState()
            val m = SyncMode("t", From.PALETTE, Reacts.BEAT, Motion.FLASH, speed)
            syncFrame(m, s, Audio(0.5f, 0f, 0f, 0f, true), pal, 50, 1f)
            repeat(3) { syncFrame(m, s, Audio(0.5f, 0f, 0f, 0f, false), pal, 50, 1f) }
            return s.env
        }
        assertEquals(0f, after(0), 0f) // 150 ms is past the 120 ms decay
        assertTrue(after(100) > 0.4f) // 400 ms decay still lit
    }

    @Test fun hueStaysPureWhilePulsing() {
        val s = SyncState()
        val soft = syncFrame(PRESETS[0], s, Audio(0.1f, 0f, 0f, 0f, false, 0.2f), pal, 50, 1f)
        val envSoft = s.env
        val loud = syncFrame(PRESETS[0], s, Audio(0.5f, 0f, 0f, 0f, false, 1f), pal, 50, 1f)
        assertArrayEquals(soft, loud, 0f)
        assertTrue(s.env > envSoft)
    }

    @Test fun delaySliderMapsToLookaheadFrames() {
        assertEquals(0, lookFrames(0))
        assertEquals(-13, lookFrames(150)) // light later = beat reported later
        assertEquals(26, lookFrames(-300))
    }

    @Test fun expFilterRisesFastFallsSlowly() {
        val f = ExpFilter(0.1f, 0.9f)
        assertEquals(0.9f, f.update(1f), 1e-6f)
        assertEquals(0.81f, f.update(0f), 1e-6f)
    }
}
