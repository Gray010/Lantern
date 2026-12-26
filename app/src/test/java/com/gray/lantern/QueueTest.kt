package com.gray.lantern

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueTest {
    private fun b(v: Int) = byteArrayOf(v.toByte())

    @Test fun latestPerKeyWins() {
        val q = WriteQueue()
        q.add("c", b(1)); q.add("b", b(9)); q.add("c", b(2))
        assertArrayEquals(b(2), q.next())
        assertNull(q.next()) // one in flight at a time
        q.done(true)
        assertArrayEquals(b(9), q.next())
        q.done(true)
        assertNull(q.next())
    }

    // colour and pattern share "c", so only the last tap is written
    @Test fun patternReplacesQueuedColour() {
        val q = WriteQueue()
        q.add("x", b(0)); q.next() // a write in flight
        q.add("c", b(1)); q.add("b", b(2)); q.add("c", b(3))
        q.done(true)
        assertArrayEquals(b(3), q.next())
        q.done(true)
        assertArrayEquals(b(2), q.next())
        q.done(true)
        assertNull(q.next())
    }

    @Test fun retriesOnceThenDrops() {
        val q = WriteQueue()
        q.add("c", b(1))
        q.next()
        assertArrayEquals(b(1), q.done(false)) // first failure: write again
        assertNull(q.done(false)) // second failure: give up
        assertNull(q.inFlight)
    }

    @Test fun noRetryWithoutLink() {
        val q = WriteQueue()
        q.add("c", b(1)); q.next()
        assertNull(q.done(false, canRetry = false))
    }

    @Test fun dropKeepsQueued() {
        val q = WriteQueue()
        q.add("c", b(1)); q.next(); q.add("b", b(5))
        q.drop() // link lost mid-write
        assertArrayEquals(b(5), q.next())
    }
}
