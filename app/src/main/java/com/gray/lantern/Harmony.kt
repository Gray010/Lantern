package com.gray.lantern

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

// Pure maths (no Android imports): the chord and the lead note in the music.
private const val DOWN = 4 // samples averaged into one: a null at rate / 4, so little folds down
private const val SIZE = 4096 // kept samples, 371 ms at 44.1 kHz
private const val SHORT = SIZE / 2 // the lead moves faster than the chord
private const val HOP = 1024 // kept samples between readings, about 93 ms
// Thresholds: tune on real music.
private const val CHORD_MATCH = 0.68 // cosine likeness to a triad; flat noise gives 0.5
private const val CHORD_MARGIN = 0.03 // a new chord must beat the current one by this
private const val CHORD_READS = 3
private const val LEAD_RATIO = 1.3 // over every other note but its octaves
private const val LEAD_READS = 2
private const val FORGET_S = 2 // of silence: a new song
private const val RANGE_S = 10f // how fast the lead's range closes in
private const val MIN_SPAN = 7f // semitones

class Harmony(private val rate: Int) {
    var chord = -1; private set // order of first appearance (0, 1, 2...), not the chord's name
    var tone: Float? = null; private set // where the lead sits in its recent range, 0..1; null = no clear lead

    private val ring = FloatArray(SIZE)
    private var pos = 0
    private var filled = 0
    private var since = 0 // kept samples since the last reading
    private var sum = 0f // of the samples not yet averaged
    private var part = 0
    private var silent = 0 // samples
    private val seen = ArrayList<Int>() // triads in order of first appearance
    private var current = -1 // triad: 0..11 major, 12..23 minor
    private var next = -1
    private var nextReads = 0
    private var note = -1 // lead note of the last reading, semitones above C4
    private var noteReads = 0
    private var lo = 0f // the lead's recent range
    private var hi = -1f // below lo = none yet

    private val hann = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / SIZE)).toFloat() }
    private val hannShort = FloatArray(SHORT) { (0.5 - 0.5 * cos(2 * PI * it / SHORT)).toFloat() }
    private val long = FloatArray(SIZE) // windowed, for the chord
    private val short = FloatArray(SHORT) // windowed, for the lead
    // 2 cos w per semitone from C3 (48 notes, to B6)
    private val coef = DoubleArray(48) { 2 * cos(2 * PI * 440.0 * 2.0.pow((it - 21) / 12.0) * DOWN / rate) }
    private val pitch = DoubleArray(12)
    private val high = DoubleArray(36) // strength C4..B6
    private val lead = DoubleArray(24) // C4..B5, with half the octave above
    private val score = DoubleArray(24)

    fun feed(b: ShortArray, n: Int, rms: Float) {
        val quiet = rms < QUIET
        if (quiet) {
            tone = null; note = -1; next = -1
            silent = minOf(silent + n, FORGET_S * rate)
            if (silent >= FORGET_S * rate) { forget(); return }
        } else silent = 0
        for (i in 0 until n) {
            sum += b[i] / 32768f
            if (++part < DOWN) continue
            ring[pos] = sum / DOWN
            pos = (pos + 1) % SIZE
            sum = 0f; part = 0
            if (filled < SIZE) filled++
            since++
            if (!quiet && filled == SIZE && since >= HOP) { since = 0; read() }
        }
    }

    private fun forget() {
        chord = -1; current = -1; seen.clear()
        lo = 0f; hi = -1f
        filled = 0; since = 0; sum = 0f; part = 0
    }

    private fun read() {
        for (i in 0 until SIZE) long[i] = ring[(pos + i) % SIZE] * hann[i]
        for (i in 0 until SHORT) short[i] = ring[(pos + SIZE - SHORT + i) % SIZE] * hannShort[i]
        readChord()
        readLead()
    }

    // Goertzel: the strength of one note.
    private fun strength(x: FloatArray, semitone: Int): Double {
        val c = coef[semitone]
        var s1 = 0.0; var s2 = 0.0
        for (v in x) { val s = v + c * s1 - s2; s2 = s1; s1 = s }
        return sqrt(max(0.0, s1 * s1 + s2 * s2 - c * s1 * s2))
    }

    private fun readChord() {
        pitch.fill(0.0)
        for (i in 0 until 36) pitch[i % 12] += strength(long, i) // C3..B5
        var sq = 0.0
        for (v in pitch) sq += v * v
        if (sq <= 0.0) return
        var best = 0
        for (t in 0 until 24) {
            val r = t % 12
            score[t] = (pitch[r] + pitch[(r + if (t < 12) 4 else 3) % 12] + pitch[(r + 7) % 12]) / sqrt(3 * sq)
            if (score[t] > score[best]) best = t
        }
        if (score[best] < CHORD_MATCH || best == current || (current >= 0 && score[best] < score[current] + CHORD_MARGIN)) {
            next = -1
            return
        }
        nextReads = if (best == next) nextReads + 1 else 1
        next = best
        if (nextReads < CHORD_READS) return
        current = best; next = -1
        if (best !in seen) seen.add(best)
        chord = seen.indexOf(best)
    }

    private fun readLead() {
        for (i in 0 until 36) high[i] = strength(short, i + 12)
        var best = 0
        for (i in 0 until 24) {
            lead[i] = high[i] + high[i + 12] / 2
            if (lead[i] > lead[best]) best = i
        }
        var other = 0.0
        for (i in 0 until 24) if (i % 12 != best % 12) other = max(other, lead[i])
        if (lead[best] <= 0.0 || lead[best] < LEAD_RATIO * other) { note = -1; tone = null; return }
        noteReads = if (note >= 0 && best - note in -1..1) noteReads + 1 else 1
        note = best
        if (noteReads < LEAD_READS) { tone = null; return }
        // the range jumps out at once and closes in slowly
        val v = best.toFloat()
        if (hi < lo) { lo = v; hi = v }
        val k = 1 - exp(-HOP * DOWN / (rate * RANGE_S))
        hi = if (v > hi) v else hi + (v - hi) * k
        lo = if (v < lo) v else lo + (v - lo) * k
        val span = max(hi - lo, MIN_SPAN)
        tone = ((v - (hi + lo - span) / 2) / span).coerceIn(0f, 1f)
    }
}
