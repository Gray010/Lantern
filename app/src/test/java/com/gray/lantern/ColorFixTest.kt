package com.gray.lantern

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ColorFixTest {
    // anchors: white, red, yellow, green, cyan, blue, magenta; every channel 1.0 except what a test sets
    private fun table(vararg set: Triple<Int, Int, Float>) = ColorFix.IDENTITY.copyOf().also { t -> set.forEach { t[it.first * 3 + it.second] = it.third } }

    @Test fun identityChangesNothing() = assertArrayEquals(intArrayOf(155, 123, 255), ColorFix.apply(155, 123, 255, ColorFix.IDENTITY))

    @Test fun anchorsReturnTheirGains() {
        val t = table(Triple(1, 1, 0.5f), Triple(0, 2, 0.8f))
        assertArrayEquals(intArrayOf(255, 128, 0), ColorFix.apply(255, 255, 0, table(Triple(2, 1, 0.5f))))
        assertArrayEquals(intArrayOf(255, 0, 0), ColorFix.apply(255, 0, 0, t)) // red's own G gain is applied to 0
        assertArrayEquals(intArrayOf(255, 255, 204), ColorFix.apply(255, 255, 255, t)) // white anchor
    }

    @Test fun midwayHueInterpolates() {
        val g = ColorFix.gains(table(Triple(1, 0, 1.0f), Triple(2, 0, 0.6f)), 30f, 1f)
        assertEquals(0.8f, g[0], 1e-4f) // halfway between red 1.0 and yellow 0.6
    }

    @Test fun zeroSaturationIsTheWhiteAnchor() {
        val g = ColorFix.gains(table(Triple(0, 2, 0.7f), Triple(1, 2, 1.4f)), 0f, 0f)
        assertEquals(0.7f, g[2], 1e-4f)
    }

    @Test fun nudgeStaysInRange() {
        var t = ColorFix.IDENTITY.copyOf()
        repeat(20) { t = ColorFix.nudge(t, 3, 1, 1) }
        assertEquals(1.5f, t[10], 1e-4f)
        repeat(40) { t = ColorFix.nudge(t, 3, 1, -1) }
        assertEquals(0.5f, t[10], 1e-4f)
    }

    @Test fun parseFallsBackToIdentity() {
        assertArrayEquals(ColorFix.IDENTITY, ColorFix.parse("1,2"), 0f)
        assertArrayEquals(ColorFix.IDENTITY, ColorFix.parse(null), 0f)
    }

    @Test fun padCorners() {
        assertEquals(0f, padSat(0f), 0f); assertEquals(100, padBright(0f))
        assertEquals(1f, padSat(1f), 0f); assertEquals(1, padBright(1f))
        assertEquals(1f, padSat(7f), 0f); assertEquals(1, padBright(9f)) // clamps
        assertEquals(0f, padY(100), 0f); assertEquals(1f, padY(1), 1e-6f)
    }
}
