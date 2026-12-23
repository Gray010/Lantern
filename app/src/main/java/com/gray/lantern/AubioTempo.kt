package com.gray.lantern

// aubio (GPL-3.0, native, see src/main/cpp) tempo tracker: beat flag and BPM from the same blocks the Analyzer reads.
class AubioTempo private constructor(rate: Int) : BeatTracker {
    private val h = nCreate(rate)
    private external fun nCreate(rate: Int): Long
    private external fun nFeed(h: Long, x: FloatArray): Boolean
    private external fun nBpm(h: Long): Float
    private external fun nConfidence(h: Long): Float
    private external fun nClose(h: Long)

    override fun feed(x: FloatArray) = nFeed(h, x)
    override fun bpm() = nBpm(h)
    override fun confidence() = nConfidence(h)
    fun close() = nClose(h)

    companion object {
        private val loaded = runCatching { System.loadLibrary("lantern_aubio") }.isSuccess

        // null if the library is missing for this ABI; the Analyzer then runs on the Java onset detector alone
        fun create(rate: Int): AubioTempo? =
            if (loaded) runCatching { AubioTempo(rate) }.getOrNull()?.takeIf { it.h != 0L } else null
    }
}
