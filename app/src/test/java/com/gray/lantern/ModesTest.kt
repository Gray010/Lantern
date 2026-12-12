package com.gray.lantern

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ModesTest {
    private val pal = listOf(rgbF(255, 0, 0), rgbF(0, 100, 200), rgbF(0, 0, 0))

    @Test fun cycStartsAtFirstColour() = assertArrayEquals(pal[0], cyc(pal, 0f), 0.001f)
    @Test fun cycReachesSecondColourAtOne() = assertArrayEquals(pal[1], cyc(pal, 1f), 0.001f)
    @Test fun cycMidpoint() = assertArrayEquals(floatArrayOf(127.5f, 50f, 100f), cyc(pal, 0.5f), 0.001f)
    @Test fun cycWrapsToFirst() = assertArrayEquals(pal[0], cyc(pal, 3f), 0.001f)

    @Test fun guideEnvelope() {
        assertEquals(0f, guideLevel(0f), 0.001f)
        assertEquals(1f, guideLevel(4f), 0.001f)
        assertEquals(1f, guideLevel(7.9f), 0.001f)
        assertEquals(0f, guideLevel(13.999f), 0.01f)
        assertEquals(0f, guideLevel(14f), 0.001f)
    }
}
