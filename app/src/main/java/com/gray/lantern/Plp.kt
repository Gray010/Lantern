package com.gray.lantern

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

const val AUDIO_RATE = 44100
const val HOP = 512 // samples per analysis step; the FFT window is two hops
const val FRAME_RATE = AUDIO_RATE.toDouble() / HOP
const val FRAME_MS = HOP * 1000f / AUDIO_RATE // 11.6 ms

// Slider ms (+ = light later, for Bluetooth speakers) to PLP lookahead frames (+ = beat earlier).
fun lookFrames(delayMs: Int) = -(delayMs / FRAME_MS).roundToInt()

// Real-time predominant local pulse (Meier, Chiu, Mueller, TISMIR 2024, MIT) on a novelty curve: a 6 s tempogram picks
// tempo and phase, cosine kernels overlap-add into a curve of future beats, a beat is that curve peaking at the cursor.
// While the curve is not trusted (first 3 s, or stability under 0.7: a younger curve is still ~25 ms late) a plain novelty onset stands in.
// Deviations from the paper, found with synthetic audio: tempo is smoothed and refined (a 3 s half window alone wanders
// by +-5 BPM, which is +-70 ms of phase), the novelty's DC is removed, and 2 missed beats in a row restart the tracker.
class BeatTracker {
    private val n = (6 * FRAME_RATE).roundToInt()
    private val half = n / 2
    private val win = DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / n) }
    private val winSum = (0 until half).sumOf { win[it] }
    private val cosT = Array(NT) { k -> DoubleArray(half) { cos(2 * PI * (LO + k) / 60 / FRAME_RATE * it) * win[it] } }
    private val sinT = Array(NT) { k -> DoubleArray(half) { sin(2 * PI * (LO + k) / 60 / FRAME_RATE * it) * win[it] } }
    private val mag = DoubleArray(NT)
    private val nb = DoubleArray(half) // novelty history, newest last; the future half of the paper's buffer is zero
    private val z = DoubleArray(half)
    private val p = DoubleArray(n) // predicted beat curve; index half-1 is now

    var stability = 0f; private set // peak height / best peak height recently, 0..1
    var tempo = 0f; private set // BPM, 0 until locked
    private var tempoS = 0.0
    private var frames = 0 // since the last restart
    private var t = 0 // never restarts
    private var maxPk = 1e-9
    private var lastBeat = -999
    private var misses = 0
    private var locked = false
    private var prevNov = 0.0
    private var onsetMax = 1e-9
    private var lastOnset = -999
    private val due = ArrayList<Int>() // onset beats waiting out a positive delay
    private val onsets = ArrayDeque<Int>()

    fun reset() {
        nb.fill(0.0); p.fill(0.0)
        stability = 0f; tempo = 0f; tempoS = 0.0; frames = 0; maxPk = 1e-9; lastBeat = -999; misses = 0; locked = false
    }

    // One novelty value per frame; look = frames the beat is reported ahead of the curve (negative = later).
    fun feed(nov: Double, look: Int): Boolean {
        System.arraycopy(nb, 1, nb, 0, half - 1); nb[half - 1] = nov
        frames++; t++
        var dc = 0.0
        for (i in 0 until half) dc += nb[i] * win[i]
        dc /= winSum
        for (i in 0 until half) z[i] = nb[i] - dc
        var k0 = 0
        for (k in 0 until NT) {
            var re = 0.0; var im = 0.0
            val cc = cosT[k]; val ss = sinT[k]
            for (i in 0 until half) { re += cc[i] * z[i]; im += ss[i] * z[i] }
            mag[k] = sqrt(re * re + im * im)
            if (mag[k] > mag[k0]) k0 = k
        }
        var raw = (LO + k0).toDouble()
        if (k0 in 1 until NT - 1) {
            val d = mag[k0 - 1] - 2 * mag[k0] + mag[k0 + 1]
            if (d < 0) raw += 0.5 * (mag[k0 - 1] - mag[k0 + 1]) / d
        }
        tempoS = if (tempoS == 0.0 || abs(raw - tempoS) > 0.25 * tempoS) raw else tempoS + 0.05 * (raw - tempoS)
        val w = tempoS / 60 / FRAME_RATE // cycles per frame
        System.arraycopy(p, 1, p, 0, n - 1); p[n - 1] = 0.0
        if (mag[k0] > 1e-6) {
            var re = 0.0; var im = 0.0
            for (i in 0 until half) { re += z[i] * win[i] * cos(2 * PI * w * i); im -= z[i] * win[i] * sin(2 * PI * w * i) }
            val phi = -atan2(im, re) / (2 * PI)
            for (i in 0 until n) p[i] += win[i] * cos(2 * PI * (i * w - phi))
        }
        val c = half - 1 + look + LAG
        val per = 1 / w
        var pa = 0.0
        for (i in half - 1 - per.roundToInt()..half - 1) pa = max(pa, p[i])
        maxPk = max(maxPk * 0.9995, pa); stability = (pa / maxPk).toFloat()
        // a predicted beat with no real onset near it, twice in a row, means the tempo changed
        if (locked && p[half - 5] > p[half - 6] && p[half - 5] >= p[half - 4] && p[half - 5] > 0.3 * maxPk) {
            misses = if (onsets.any { abs(it - (t - 4)) <= 4 }) 0 else misses + 1
            if (misses >= 2) { reset(); return false }
        }
        locked = frames > half && stability > 0.7f
        tempo = if (locked) tempoS.toFloat() else 0f
        val beat = locked && p[c - 1] > p[c - 2] && p[c - 1] >= p[c] && p[c - 1] > 0.3 * maxPk && frames - lastBeat > per * 0.6
        if (beat) lastBeat = frames
        if (t >= 3 && nov > prevNov && nov > 0.5 * onsetMax && t - lastOnset > 9) { // 100 ms lockout
            lastOnset = t; onsets.addLast(t); if (onsets.size > 6) onsets.removeFirst()
            due.add(t + max(0, -look - LAG))
        }
        prevNov = nov; onsetMax = max(onsetMax * 0.998, nov)
        val fire = !locked && due.isNotEmpty() && due[0] <= t
        due.removeAll { it <= t }
        if (locked) due.clear()
        return beat || fire
    }

    private companion object {
        const val LO = 70; const val NT = 91 // 70..160 BPM
        const val LAG = 2 // frames: the novelty peaks ~2 frames after the true onset
    }
}
