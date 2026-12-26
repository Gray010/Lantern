package com.gray.lantern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternsTest {
    @Test fun everyNumberOnce() {
        assertEquals(117, PATTERNS.size)
        assertEquals((0..0xD4).toList(), PATTERNS.flatMap { listOfNotNull(it.id, it.back) }.sorted())
    }
    @Test fun namesAreUnique() = assertEquals(117, PATTERNS.map { it.name }.toSet().size)
    @Test fun groupsMatch() = assertEquals(PATTERN_GROUPS.toSet(), PATTERNS.map { it.group }.toSet())
    @Test fun knownNumbers() {
        assertEquals("7-colour water", findPattern(0x27)!!.name)
        assertEquals(0x27, findPattern(0x28)!!.id)
        assertEquals("White water", findPattern(0x38)!!.name)
        assertEquals("7-colour energy", findPattern(0xD4)!!.name)
    }
    @Test fun relaxingGroupsHaveNoStrobes() =
        assertTrue(PATTERNS.filter { "strobe" in it.name || "jump" in it.name }.all { it.group == "More" })
    @Test fun direction() {
        assertEquals(0x28, findPattern(0x27)!!.inDirection(true))
        assertEquals(0xC4, findPattern(0xC4)!!.inDirection(true)) // one-way
    }
    @Test fun movements() {
        fun move(id: Int) = findPattern(id)!!.move
        assertEquals(listOf("running", "dots", "dots", "fade-to", "open/close", "flush open/close", "flush", "7-colour energy"),
            listOf(0x59, 0x71, 0x81, 0x09, 0x39, 0xBB, 0xB5, 0xD4).map(::move))
    }
    @Test fun aNewColourRunsTheSameWay() {
        val green = findPattern(0x1B)!! // green tail; 0x19 / 0x1A are red tail, forward and back
        assertEquals(0x1C, green.sameWay(0x1A))
        assertEquals(0x1B, green.sameWay(0x19))
        assertEquals(0x1B, green.sameWay(0x1A, flip = true))
    }
    @Test fun sceneText() {
        assertEquals(39, scenePattern("pattern:39"))
        listOf("", "evening:Candle", "pattern:", "pattern:x", "pattern:213", "pattern:-1").forEach { assertNull(scenePattern(it)) }
    }
    @Test fun everyPatternHasAPreview() = assertTrue(PATTERNS.all { patternStripes(it).isNotEmpty() })
}
