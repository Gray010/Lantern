package com.gray.lantern

import be.tarsos.dsp.AudioEvent
import be.tarsos.dsp.io.TarsosDSPAudioFormat
import be.tarsos.dsp.onsets.ComplexOnsetDetector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

// Pure maths for music sync (no Android imports so SyncModesTest can run on the JVM).
enum class From { PALETTE, SPECTRUM }
enum class Reacts { BEAT, VOLUME }
enum class Motion { STEP, FLASH, DRIFT }

data class SyncMode(
    val name: String, val from: From, val reacts: Reacts, val motion: Motion, val speed: Int, val builtin: Boolean = false,
    val every: Int = 1, // beats per colour step
    val dip: Int = 50, // how far the brightness falls between hits: 0 none, 50 as designed, 100 twice as far
    val parts: Set<Section> = emptySet(), // the parts of a song Auto may use it in
)

val PRESETS = listOf(
    SyncMode("Pulse", From.PALETTE, Reacts.BEAT, Motion.STEP, 50, true, parts = setOf(Section.GROOVE, Section.BUILD, Section.PEAK)),
    SyncMode("Kick & snare", From.PALETTE, Reacts.BEAT, Motion.STEP, 50, true, parts = setOf(Section.GROOVE, Section.PEAK)),
    SyncMode("Sparkle", From.PALETTE, Reacts.VOLUME, Motion.STEP, 50, true),
    SyncMode("Tempo wash", From.PALETTE, Reacts.VOLUME, Motion.DRIFT, 50, true, parts = setOf(Section.CALM, Section.BUILD)),
    SyncMode("Ember", From.PALETTE, Reacts.VOLUME, Motion.DRIFT, 30, true),
    SyncMode("Spectrum", From.SPECTRUM, Reacts.VOLUME, Motion.DRIFT, 50, true),
    SyncMode("Beat flash", From.PALETTE, Reacts.BEAT, Motion.FLASH, 10, true, parts = setOf(Section.PEAK)),
    SyncMode("Smooth flow", From.PALETTE, Reacts.VOLUME, Motion.DRIFT, 30, true),
    SyncMode("Slow beat", From.PALETTE, Reacts.BEAT, Motion.STEP, 50, true, every = 4, parts = setOf(Section.CALM)),
    SyncMode("Harmony", From.PALETTE, Reacts.BEAT, Motion.STEP, 50, true, parts = setOf(Section.CALM, Section.GROOVE)), // speed = melody amount
)

// The built-ins with the user's Tune settings.
fun tunedPresets(tuned: List<SyncMode>): List<SyncMode> = PRESETS.map { p ->
    tuned.firstOrNull { it.name == p.name }?.let { p.copy(speed = it.speed, every = it.every, dip = it.dip, parts = it.parts) } ?: p
}

// What Auto may use in each part of a song; a part with nothing ticked gets Pulse.
fun suitedOf(all: List<SyncMode>): Map<Section, List<String>> =
    Section.entries.associateWith { s -> all.filter { s in it.parts }.map { it.name }.ifEmpty { listOf("Pulse") } }

// Not a real mode: Runner swaps in a preset as the music changes (see AutoDj).
val AUTO = SyncMode("Auto", From.PALETTE, Reacts.BEAT, Motion.STEP, 50, true)

// The controller's own patterns played to the music (see PatternSync). Not in PRESETS: Auto must never pick it.
val PATTERN_STYLE = SyncMode("Patterns", From.PALETTE, Reacts.BEAT, Motion.FLASH, 10, true)

fun pickableModes(custom: List<SyncMode>, tuned: List<SyncMode> = emptyList()) = listOf(AUTO, PATTERN_STYLE) + tunedPresets(tuned) + custom

// A saved style whose name is now built in is renamed, and a selection pointing at it follows.
fun unclash(custom: List<SyncMode>, sel: String): Pair<List<SyncMode>, String> {
    val taken = pickableModes(emptyList()).map { it.name }.toSet()
    fun free(n: String) = if (n in taken) "$n (mine)" else n
    return custom.map { it.copy(name = free(it.name)) } to (if (custom.any { it.name == sel }) free(sel) else sel)
}

// Follows the chords: each keeps its own colour, and speed is the melody amount.
val SyncMode.harmony get() = builtin && name == "Harmony"

// Styles that jump from colour to colour on the beat; glide and volume styles keep the user's order.
val SyncMode.jumps get() = reacts == Reacts.BEAT && motion != Motion.DRIFT

// How different two colours look: hue (as far as both are saturated) plus saturation. Brightness is the envelope's job.
fun colourStep(a: FloatArray, b: FloatArray): Float {
    val x = rgbToHsv(packRgb(a)); val y = rgbToHsv(packRgb(b))
    val h = abs(x[0] - y[0]).let { min(it, 360 - it) }
    return h / 180 * min(x[1], y[1]) + abs(x[1] - y[1])
}

// The palette in an order where every change shows; if some step still cannot, each colour is paired with a paler or dimmer self.
fun beatPalette(pal: List<FloatArray>): List<FloatArray> {
    if (pal.isEmpty()) return pal
    fun smallest(l: List<FloatArray>) = l.indices.minOf { colourStep(l[it], l[(it + 1) % l.size]) }
    val order = pal.indices.map { start ->
        val rest = pal.toMutableList()
        val out = mutableListOf(rest.removeAt(start))
        while (rest.isNotEmpty()) {
            val next = rest.indices.maxBy { colourStep(out.last(), rest[it]) }
            out.add(rest.removeAt(next))
        }
        out
    }.maxBy { smallest(it) }
    if (order.size > 1 && smallest(order) >= 0.25f) return order
    return order.flatMap { listOf(it, if (rgbToHsv(packRgb(it))[1] < 0.4f) scale(it, 0.5f) else mix(it, GLINT, 0.55f)) }
}

// Stored as "name|from|reacts|motion|speed|every|dip|parts"; lines from before 4.5.1 stop after speed. The UI strips '|' from names.
fun SyncMode.encode() = "$name|${from.name}|${reacts.name}|${motion.name}|$speed|$every|$dip|${parts.joinToString(",") { it.name }}"
fun decodeMode(s: String) = s.split("|").let { f ->
    SyncMode(
        f[0], From.valueOf(f[1]), Reacts.valueOf(f[2]), Motion.valueOf(f[3]), f[4].toInt(),
        every = f.getOrNull(5)?.toInt()?.coerceAtLeast(1) ?: 1,
        dip = f.getOrNull(6)?.toInt() ?: 50,
        parts = f.getOrNull(7).orEmpty().split(",").filter { it.isNotEmpty() }.map { Section.valueOf(it) }.toSet(),
    )
}

// One analysed block of audio: overall rms, three band levels (tilted so treble is visible), a beat flag and the
// auto-gained level (rms / running peak, 0..1) that drives the colours.
data class Audio(
    val rms: Float, val bass: Float, val mid: Float, val treble: Float, val beat: Boolean, val level: Float = rms,
    val kick: Boolean = false, val snare: Boolean = false, val hat: Boolean = false, val bpm: Float = 0f, // band onsets; bpm 0 = unknown
    val swing: Float = level, // loudness against the song's own recent range (see Swing), 0..1
    val chroma: FloatArray? = null, // 12 pitch classes, only on a beat (see BarClock)
    val guess: Boolean = false, // this beat was filled in, not heard ([beat] is also true)
    val chord: Int = -1, val tone: Float? = null, // see Harmony
)

// An onset in one band: well above its recent average, at most 4 a second.
private class Rise {
    private var avg = 0f
    private var last = -1000L
    fun hit(v: Float, floor: Float, now: Long): Boolean {
        val h = v > floor && v > avg * 1.7f && now - last >= 250
        avg += (v - avg) * 0.2f
        if (h) last = now
        return h
    }
}

// A kick: the lowest bands rise far more than they have lately. Rises, not levels, so a sustained bass does not hide it.
private class Kick {
    private val prev = FloatArray(3)
    private var avg = 0f
    private var top = 0f
    private var last = -1000L
    fun hit(m: FloatArray, floor: Float, now: Long): Boolean {
        var rise = 0f
        for (i in 0..2) { rise += max(0f, m[i] - prev[i]); prev[i] = m[i] }
        val h = rise > floor && rise > avg * 2 && rise > top * 0.4f && now - last > 250
        avg += (rise - avg) * 0.1f
        top = max(rise, top * 0.99229f) // 3 s release at 23 ms a block
        if (h) last = now
        return h
    }
}

// Running peak of rms: instant attack, ~5 s release, so quiet and loud sources both reach the full 0..1 range.
class AutoGain {
    var peak = FLOOR; private set
    private var last = 0L

    fun norm(rms: Float, now: Long): Float {
        val dt = if (last == 0L) 0f else (now - last) / 1000f
        last = now
        peak = max(rms, max(FLOOR, peak * exp(-dt / 5f))) // floor stops hiss being boosted to full scale
        return (rms / peak).coerceIn(0f, 1f)
    }

    companion object { const val FLOOR = 0.02f }
}

// Where the loudness sits between the song's own recent low and high, so compressed music still moves the lights.
// hi jumps up and releases over ~6 s, lo is the mirror image.
class Swing {
    private var hi = 0f
    private var lo = 0f
    private var last = 0L

    fun norm(rms: Float, now: Long): Float {
        val k = if (last == 0L) 0f else 1 - exp(-(now - last) / 6000f)
        last = now
        if (rms < QUIET) return 0f // and leave the range alone, or a pause would drag lo to zero
        if (hi == 0f) { hi = rms; lo = rms }
        hi = if (rms > hi) rms else hi + (rms - hi) * k
        lo = if (rms < lo) rms else lo + (rms - lo) * k
        val floor = min(lo, hi - 0.15f * hi) // a steady tone reads 1, not amplified noise
        return ((rms - floor) / (hi - floor)).coerceIn(0f, 1f) * min(1f, hi / AutoGain.FLOOR) // quiet hiss stays low
    }
}

// The sensitivity slider (1..100) is a trim of +-12 dB on top of the auto-gain.
fun trimOf(psens: Int) = 10f.pow((psens - 50) / 50f * 12f / 20f)

// Beat/tempo tracker fed the same float blocks as the Analyzer (AubioTempo is the real one; null in JVM tests).
interface BeatTracker { fun feed(x: FloatArray): Boolean; fun bpm(): Float; fun confidence(): Float } // confidence 0 = not locked

private const val FRAME = 1024 // samples per analysed block
private const val LONG = 4096 // samples kept for the pitch classes
private val NOTES = IntArray(24) { (261.63 * 2.0.pow(it / 12.0)).roundToInt() } // C4..B5

class Analyzer(private val rate: Int, private val tempo: BeatTracker? = null) {
    private var lastBeat = 0L // or where a filled-in beat was expected
    private val heard = ArrayDeque<Long>() // times of the last 12 beats that were heard
    private var guesses = 0 // filled-in beats in a row
    private var soft = false // the last beat was not a kick
    private var lastTracked = -10_000L
    private var seen = 0L
    private var onset = false
    private var lastKick = -10_000L
    private val low = Kick(); private val midR = Rise(); private val high = Rise()
    private val x = FloatArray(FRAME)
    private val long = ShortArray(LONG) // the latest samples, newest last
    private val ev = AudioEvent(TarsosDSPAudioFormat(rate.toFloat(), 16, 1, true, false)).also { it.floatBuffer = x }
    // 0.3 = TarsosDSP's default peak threshold; it keeps the compressed-kick test at 8 beats in 4 s (7 at 0.5, 12 at 0.2)
    private val onsets = ComplexOnsetDetector(FRAME, 0.3).also { d -> d.setHandler { _, _ -> onset = true } }
    val gain = AutoGain()
    private val swing = Swing()
    private val harmony = Harmony(rate)

    // BPM from aubio, 0 until it has locked on (or when it is not available).
    fun bpm() = tempo?.bpm() ?: 0f

    fun feed(b: ShortArray, n: Int, now: Long): Audio {
        var s = 0.0
        for (i in 0 until n) { val v = b[i] / 32768.0; s += v * v }
        val r = sqrt(s / n).toFloat()
        val keep = min(n, LONG)
        long.copyInto(long, 0, keep, LONG)
        b.copyInto(long, LONG - keep, n - keep, n)
        fun band(k: Float, vararg f: Int) = k * f.sumOf { goertzel(b, n, it).toDouble() }.toFloat()
        val bass = band(1f, 60, 120, 200)
        harmony.feed(b, n, r)
        // Both detectors want whole blocks and must see every one, so a short read is skipped.
        var hit = false
        if (n == FRAME) {
            for (i in 0 until n) x[i] = b[i] / 32768f
            seen += n
            ev.setBytesProcessed(seen * 2) // 16-bit mono; the detector's inter-onset check reads the time stamp
            onset = false
            onsets.process(ev)
            val tracked = tempo?.feed(x) == true
            if (tracked) lastTracked = now
            // A locked tracker alone, so stray onsets cannot mask its beats; one that stalls for 2 s falls back to onsets.
            val locked = tempo != null && tempo.confidence() > 0f && now - lastTracked <= 2000
            hit = tracked || (onset && !locked)
        }
        val mid = band(2f, 500, 1000, 2000); val treble = band(4f, 4000, 8000, 12000)
        val level = gain.norm(r, now)
        val kick = n == FRAME && low.hit(
            floatArrayOf(goertzel(b, n, 43), goertzel(b, n, 86), goertzel(b, n, 129)),
            if (r > 0.01f) gain.peak * 0.5f else Float.MAX_VALUE, now,
        )
        if (kick) lastKick = now
        val floor = if (r > 0.01f) gain.peak * 0.15f else Float.MAX_VALUE
        val body = midR.hit(mid, floor, now); val hat = high.hit(treble, floor, now)
        val bpm = bpm().takeIf { it > 0f } ?: bpmOf(heard.toList()).toFloat()
        val p = if (bpm > 0f) (60_000f / bpm).toLong() else 0L // beat period, 0 = unknown
        val since = now - lastBeat
        // a kick just after a filled-in beat or a snare is that same beat: it only corrects the timing
        val late = kick && soft && since < p / 4
        // While kicks are present they own the flag, so a hat just before one cannot hide it; a snare on the grid counts too.
        var beat = !late && r > 0.01f &&
            if (now - lastKick < 2000) kick || (body && since > 250 && onGrid(since, p)) else hit && since > 250
        var guess = false
        if (beat || late) {
            if (late && guesses == 0) heard.removeLast() // the snare and this kick are one beat
            lastBeat = now; guesses = 0; soft = !kick
            heard.addLast(now); if (heard.size > 12) heard.removeFirst()
        } else if (r > 0.01f && guesses < 4 && p in 300L..1000L && since >= p + p / 10 && since < 2 * p && regular(p)) {
            // a beat buried in the mix: fill it in. Past 2 periods the grid is lost (e.g. after a pause).
            beat = true; guess = true; guesses++; soft = true; lastBeat += p
        }
        return Audio(r, bass, mid, treble, beat, level, kick, body, hat, swing = swing.norm(r, now), chroma = if (beat) chroma() else null, guess = guess, chord = harmony.chord, tone = harmony.tone)
    }

    // Within 20% of one period after the last beat, or of half a period when that is slow enough to hold a beat.
    private fun onGrid(since: Long, p: Long) = p > 0 && (abs(since - p) <= p / 5 || (p >= 600 && abs(since - p / 2) <= p / 10))

    // At least 6 of the last 8 heard gaps are close to a whole number of periods.
    private fun regular(p: Long) = heard.zipWithNext { a, b -> b - a }.takeLast(8).count { g ->
        val k = (g + p / 2) / p
        k >= 1 && abs(g - k * p) <= p * 3 / 25 // 12%
    } >= 6

    // How much of each of the 12 notes is in the last LONG samples, adding to 1.
    private fun chroma(): FloatArray {
        val c = FloatArray(12)
        NOTES.forEachIndexed { i, f -> c[i % 12] += goertzel(long, LONG, f) }
        val sum = c.sum()
        if (sum > 0f) for (i in c.indices) c[i] /= sum
        return c
    }

    // Amplitude of a single frequency in the block.
    private fun goertzel(b: ShortArray, n: Int, f: Int): Float {
        val c = 2 * cos(2 * PI * f / rate)
        var s1 = 0.0; var s2 = 0.0
        for (i in 0 until n) { val s = b[i] / 32768.0 + c * s1 - s2; s2 = s1; s1 = s }
        return (sqrt(max(0.0, s1 * s1 + s2 * s2 - c * s1 * s2)) * 2 / n).toFloat()
    }
}

class SyncState {
    var target = 0f // palette position: +1 per beat, or grows with volume
    var phase = 0f // eased towards target for DRIFT
    var flash = 0f
    var quiet = 0f // seconds of silence
    var gain = 1f // 1 = normal, 0 = dark after long silence
    val bands = FloatArray(3)
    var lvl = 0f // swing with instant attack and ~150 ms release
    var slow = 0f // and eased ~400 ms both ways, for the gentle styles
    var beatNo = 0 // beats seen, for [SyncMode.every]
    var drum = 0 // Kick & snare: 0 = kick, 1 = snare
    var kicks = 0 // Kick & snare: moves to the next colour pair every 8
    var glint = 0f // Sparkle: seconds of white left
    var sinceGlint = 1f
    var ember = 0f
    var chord = -1 // Harmony: the chord shown,
    var waited = 0f // how long a new one has waited for a beat,
    var colour: FloatArray? = null // and its eased colour
    var tone = 0.5f
    var lead = 0f // how much the melody shades, 0..1
}

const val QUIET = 0.004f // rms below this counts as silence
// Brightness floors: the low point of each envelope, 1 = full.
private const val LOW = 0.45f // volume styles
private const val BEAT_LOW = 0.65f // beat styles: colour carries the beat, brightness only dips
private const val GENTLE_LOW = 0.55f // Ember, Tempo wash, drifting palette
private const val FLASH_LOW = 0.5f // Flash motion
private const val BEAT_LVL = 0.4f // how much loudness lifts a beat style between beats
private val DEEP_ORANGE = rgbF(255, 60, 0)
private val AMBER = rgbF(255, 150, 30)
private val GLINT = rgbF(255, 255, 255)

// Melody shade, d -1..1: the hue turns up to 30 degrees, high notes go paler and low ones deeper.
private fun shade(c: FloatArray, d: Float): FloatArray {
    if (d == 0f) return c
    val hsv = rgbToHsv(packRgb(c))
    val o = hsvToRgb((hsv[0] + 30 * d + 360) % 360, hsv[1], hsv[2])
    val turned = rgbF(o shr 16 and 255, o shr 8 and 255, o and 255)
    return if (d > 0) mix(turned, GLINT, 0.6f * d) else scale(turned, 1 + 0.3f * d)
}

// Colour (0..255) for one frame; brightness is the strip's own setting. dtMs since the previous frame; trim bends the loudness curve.
fun syncFrame(m: SyncMode, s: SyncState, a: Audio, pal: List<FloatArray>, dtMs: Long, trim: Float): FloatArray {
    val dt = dtMs / 1000f
    s.quiet = if (a.rms < QUIET) s.quiet + dt else 0f
    s.gain = if (s.quiet >= 2f) max(0f, s.gain - dt * 2) else 1f // fade out over 0.5 s after 2 s of silence; back at once with sound
    val raw = a.swing.pow(1f / trim) // sensitivity bends the curve, so it never clips
    s.lvl = if (raw >= s.lvl) raw else s.lvl + (raw - s.lvl) * min(1f, dt / 0.15f)
    s.slow += (raw - s.slow) * min(1f, dt / 0.4f)
    val lvl = s.lvl
    s.flash = max(0f, s.flash - dt / (0.12f + (if (m.harmony) 50 else m.speed) * 0.0028f)) // linear to fully dark: 120 ms at speed 0, 400 ms at 100
    fun low(floor: Float) = max(0.1f, 1 - (1 - floor) * m.dip / 50f) // the style's own brightness dip
    fun onBeat() = low(BEAT_LOW).let { it + (1 - it) * max(s.flash, BEAT_LVL * lvl) } * s.gain
    val loud = low(LOW).let { it + (1 - it) * lvl } * s.gain
    val gentle = low(GENTLE_LOW).let { it + (1 - it) * s.slow } * s.gain
    if (m.builtin) when (m.name) {
        "Kick & snare" -> {
            if (a.kick) { s.drum = 0; s.kicks++ } else if (a.snare) s.drum = 1
            if (a.kick || a.snare) s.flash = 1f
            val pair = max(0, s.kicks - 1) / 8
            return scale(pal[(2 * pair + s.drum) % pal.size], onBeat())
        }
        "Sparkle" -> {
            s.glint = max(0f, s.glint - dt); s.sinceGlint += dt
            if (a.hat && s.sinceGlint >= 0.4f) { s.glint = 0.1f; s.sinceGlint = 0f } // at most 2.5 glints a second
            s.target += dt / 8f // one colour per 8 s
            val c = cyc(pal, s.target)
            return if (s.glint > 0f) scale(mix(c, GLINT, 0.8f), s.gain) else scale(c, loud)
        }
        "Tempo wash" -> {
            s.target += dt * (if (a.bpm in 40f..220f) a.bpm else 90f) / 240f // one colour per 4 beats
            return scale(cyc(pal, s.target), gentle)
        }
        "Slow beat" -> {
            if (a.beat) s.target += 1f / m.every // glides on to the next colour every [every] beats
            s.phase = min(floor(s.target), s.phase + dt / 0.5f) // eased over 0.5 s
            return scale(cyc(pal, s.phase), gentle)
        }
        "Harmony" -> {
            if (a.beat) s.flash = 1f
            // a new chord shows on the next beat, or after 0.6 s without one
            s.waited = if (a.chord == s.chord) 0f else s.waited + dt
            if (s.colour == null || a.beat || s.waited >= 0.6f) s.chord = a.chord
            val k = max(0, s.chord)
            val own = pal[k % pal.size]
            val want = if (k / pal.size % 2 == 1) mix(own, GLINT, 0.45f) else own // paler every second time round
            val colour = s.colour?.let { mix(it, want, min(1f, dt / 0.15f)) } ?: want
            s.colour = colour
            a.tone?.let { s.tone += (it - s.tone) * min(1f, dt / 0.15f) }
            s.lead += ((if (a.tone != null) 1f else 0f) - s.lead) * min(1f, dt / 0.5f)
            return scale(shade(colour, (s.tone - 0.5f) * 2 * s.lead * m.speed / 100), onBeat())
        }
        "Ember" -> {
            s.ember += (lvl - s.ember) * min(1f, dt * 1.5f)
            return scale(mix(DEEP_ORANGE, AMBER, s.ember), gentle)
        }
    }
    if (m.reacts == Reacts.BEAT) {
        if (a.beat) { if (s.beatNo++ % m.every == 0) s.target += 1; s.flash = 1f } // the hit is on every beat
    } else {
        s.target += dt * (0.3f + m.speed / 25f) * lvl
        s.flash = max(s.flash, lvl)
    }
    val ease = min(1f, dt * (1 + m.speed / 10f))
    s.phase += (s.target - s.phase) * ease
    val env = when {
        m.motion == Motion.FLASH -> low(FLASH_LOW).let { it + (1 - it) * s.flash } * s.gain
        m.reacts == Reacts.BEAT -> onBeat()
        m.from == From.PALETTE && m.motion == Motion.DRIFT -> gentle
        else -> loud
    }
    val base = if (m.from == From.SPECTRUM) {
        val k = if (m.motion == Motion.DRIFT) ease else 1f
        s.bands[0] += (a.bass - s.bands[0]) * k; s.bands[1] += (a.mid - s.bands[1]) * k; s.bands[2] += (a.treble - s.bands[2]) * k
        val mx = max(s.bands.max(), 1e-6f)
        FloatArray(3) { s.bands[it] / mx * 255f } // strongest band at full, others relative
    } else if (m.motion == Motion.DRIFT) cyc(pal, s.phase)
    else pal[Math.floorMod(floor(s.target).toInt(), pal.size)]
    return scale(base, env)
}

const val CROSSFADE_S = 1.1f

// Plays one mode at a time; a change of mode blends the old one out over CROSSFADE_S unless it is a cut.
class SyncEngine {
    private var mode: SyncMode? = null
    private var state = SyncState()
    private var off = 0
    private var old: Triple<SyncMode, SyncState, Int>? = null
    private var fade = 0f
    val quiet get() = state.quiet // seconds of silence, for the live stats

    // [offset] rotates the starting palette colour.
    fun frame(
        m: SyncMode, a: Audio, pal: List<FloatArray>, offset: Int, dtMs: Long, trim: Float, cut: Boolean, beatPal: List<FloatArray> = pal,
    ): FloatArray {
        val prev = mode
        if (prev != null && prev.name != m.name) {
            old = if (cut) null else Triple(prev, state, off)
            state = SyncState().also { it.quiet = state.quiet; it.gain = state.gain; it.lvl = state.lvl; it.slow = state.slow }
            fade = 0f
        }
        mode = m; off = offset
        fun rot(of: SyncMode, k: Int) = (if (of.jumps) beatPal else pal).let { p ->
            val from = if (of.harmony) 0 else k // a chord keeps its colour when Auto comes back to it
            List(p.size) { p[(it + from) % p.size] }
        }
        val c = syncFrame(m, state, a, rot(m, offset), dtMs, trim)
        val o = old ?: return c
        fade += dtMs / 1000f / CROSSFADE_S
        if (fade >= 1f) { old = null; return c }
        return mix(syncFrame(o.first, o.second, a, rot(o.first, o.third), dtMs, trim), c, fade)
    }
}
