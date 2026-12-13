package com.gray.lantern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTest {
    @Test fun bpmIsMedianOfBeatGaps() {
        assertEquals(120, bpmOf(listOf(0L, 500, 1000, 1500, 2000)))
        assertEquals(120, bpmOf(listOf(0L, 500, 1000, 1900, 2400, 2900))) // one odd gap does not move the median
        assertEquals(0, bpmOf(listOf(0L, 500, 1000))) // too few beats
        assertEquals(0, bpmOf(listOf(0L, 100, 200, 300, 400))) // faster than 220 BPM is noise
    }

    @Test fun pulseTempoReplacesBeatGapBpm() {
        val t = LiveTracker("test")
        assertEquals(0, t.bpm())
        t.frame(0, Audio(0.1f, 0f, 0f, 0f, false, tempo = 127.6f), 0, 0.5f, 0f, 0.1f)
        assertEquals(128, t.bpm())
        t.frame(20, Audio(0.1f, 0f, 0f, 0f, false), 0, 0.5f, 0f, 0.1f) // tempo lost: back to the beat-gap fallback
        assertEquals(0, t.bpm())
    }

    @Test fun fakeSourceBeatsTwiceASecond() {
        var beats = 0
        for (ms in 50L..4000L step 50) if (fakeAudio(ms, ms - 50).beat) beats++
        assertEquals(8, beats)
    }

    @Test fun trackerPublishesAtMostTenPerSecond() {
        val t = LiveTracker("test")
        val a = Audio(0.1f, 0f, 0f, 0f, false)
        var n = 0
        for (ms in 0L..1000L step 10) if (t.frame(ms, a, 0xFF0000, 0.5f, 0f, 0.1f) != null) n++
        assertTrue(n in 9..11)
    }

    @Test fun trackerKeepsFortyHistoryEntriesAndCountsBeats() {
        val t = LiveTracker("test")
        val a = Audio(0.1f, 0f, 0f, 0f, false)
        var last: LiveState? = null
        for (i in 0 until 600) {
            if (i % 50 == 0) t.beat(i * 20L)
            t.frame(i * 20L, a, i, 0.5f, 0f, 0.1f)?.let { last = it }
        }
        assertNotNull(last)
        assertEquals(40, last!!.history.size)
        assertEquals(12, last!!.beats)
        assertEquals(10f, last!!.gain, 0.01f)
    }
}
