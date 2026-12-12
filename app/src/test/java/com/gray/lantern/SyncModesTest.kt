package com.gray.lantern

import org.junit.Assert.assertArrayEquals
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
}
