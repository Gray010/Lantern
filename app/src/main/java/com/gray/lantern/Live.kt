package com.gray.lantern

import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// Pure state for the Music screen's live panel (no Android imports so LiveTest can run on the JVM).
data class LiveState(
    val rgb: Int = 0, val level: Float = 0f, val beat: Boolean = false, val bpm: Int = 0,
    val history: List<Int> = emptyList(), val dbfs: Float = -90f,
    val bass: Float = 0f, val mid: Float = 0f, val treble: Float = 0f,
    val gain: Float = 1f, val peak: Float = 0f, val silence: Float = 0f,
    val src: String = "", val fps: Int = 0, val beats: Int = 0,
)

// BPM from the median gap between recent beats; 0 until 4 beats are seen. Gaps outside 40..220 BPM are ignored.
fun bpmOf(beats: List<Long>): Int {
    val gaps = beats.zipWithNext { a, b -> b - a }.filter { it in 270..1500 }.sorted()
    return if (gaps.size < 3) 0 else (60000.0 / gaps[gaps.size / 2]).roundToInt()
}

fun packRgb(c: FloatArray) = (c[0].roundToInt().coerceIn(0, 255) shl 16) or (c[1].roundToInt().coerceIn(0, 255) shl 8) or c[2].roundToInt().coerceIn(0, 255)

// Collects per-frame facts and hands out a new LiveState at most every 100 ms, so the UI is not recomposed per frame.
class LiveTracker(private val src: String) {
    private val beatTimes = ArrayDeque<Long>()
    private val hist = ArrayDeque<Int>()
    private var beats = 0
    private var lastBeat = -1000L
    private var lastHist = -1000L
    private var lastPub = -1000L
    private var frames = 0
    private var fps = 0
    private var fpsT = 0L

    fun bpm() = bpmOf(beatTimes.toList())

    fun beat(now: Long) {
        beats++; lastBeat = now
        beatTimes.addLast(now)
        while (beatTimes.size > 12) beatTimes.removeFirst()
    }

    fun frame(now: Long, a: Audio, rgb: Int, lvl: Float, quiet: Float, peak: Float): LiveState? {
        frames++
        if (now - fpsT >= 1000) { fps = frames; frames = 0; fpsT = now }
        if (now - lastHist >= 250) { lastHist = now; hist.addLast(rgb); while (hist.size > 40) hist.removeFirst() }
        if (now - lastPub < 100) return null
        lastPub = now
        return LiveState(
            rgb, lvl, now - lastBeat < 150, bpmOf(beatTimes.toList()), hist.toList(),
            20f * log10(max(a.rms, 1e-5f)), a.bass, a.mid, a.treble,
            1f / peak, peak, quiet, src, fps, beats,
        )
    }
}

// Paces sends: the due time advances by [gap], so 23 ms audio blocks still average the asked rate; after a stall it starts over.
class Pacer(private val gap: Long) {
    private var due = 0L
    fun ready(now: Long): Boolean {
        if (now < due) return false
        due = if (now - due > gap) now + gap else due + gap
        return true
    }
}

// Synthetic 120 BPM source for the mode preview: a beat every 500 ms (kick and snare alternate); beat is true on the step that crosses a kick.
fun fakeAudio(ms: Long, prev: Long): Audio {
    val k = exp(-(ms % 500) / 150f)
    fun every(period: Long, offset: Long) = (ms + offset) / period != (prev + offset) / period
    return Audio(
        0.2f + 0.3f * k, 0.1f + 0.8f * k, 0.4f, 0.2f + 0.2f * (1 - k), every(500, 0), 0.35f + 0.65f * k,
        kick = every(1000, 0), snare = every(1000, 500), hat = every(750, 250), bpm = 120f,
        chord = (ms / 2000 % 4).toInt(), tone = 0.5f + 0.5f * sin(ms / 700f),
    )
}
