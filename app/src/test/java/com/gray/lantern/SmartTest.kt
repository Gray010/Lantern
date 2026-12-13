package com.gray.lantern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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

    @Test fun autoPicksByMusicCharacter() {
        assertEquals("Smooth flow", AutoPicker("Pulse").pick(70, 0.2f, 0.3f, 0.1f))
        assertEquals("Beat flash", AutoPicker("Pulse").pick(140, 0.9f, 0.4f, 0.15f))
        assertEquals("Pulse", AutoPicker("Spectrum").pick(110, 0.6f, 0.7f, 0.05f))
        assertEquals("Spectrum", AutoPicker("Pulse").pick(100, 0.5f, 0.2f, 0.35f))
    }

    @Test fun autoDoesNotFlapOnSmallDifferences() {
        // Pulse is only slightly ahead of Beat flash here: whichever is current stays
        val s = autoScores(118, 0.62f, 0.55f, 0.1f)
        assertTrue(s.getValue("Pulse") - s.getValue("Beat flash") < 0.15f)
        assertEquals("Beat flash", AutoPicker("Beat flash").pick(118, 0.62f, 0.55f, 0.1f))
        assertEquals("Pulse", AutoPicker("Pulse").pick(118, 0.62f, 0.55f, 0.1f))
    }

    @Test fun autoHoldsPresetForSixteenSecondsThenNeedsABigChange() {
        val p = AutoPicker("Pulse")
        assertEquals("Smooth flow", p.pick(70, 0.2f, 0.3f, 0.1f, 0))
        assertEquals("Smooth flow", p.pick(140, 0.9f, 0.4f, 0.15f, 15_000)) // clearly different music, but held
        assertEquals("Beat flash", p.pick(140, 0.9f, 0.4f, 0.15f, 16_000))
    }

    @Test fun autoIgnoresSmallDriftEvenAfterTheHold() {
        val p = AutoPicker("Pulse")
        p.pick(100, 0.5f, 0.5f, 0.2f, 0) // first look: remembers tempo and energy
        assertEquals("Pulse", p.pick(100, 0.5f, 0.2f, 0.35f, 30_000)) // Spectrum scores higher, but tempo and energy did not move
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
