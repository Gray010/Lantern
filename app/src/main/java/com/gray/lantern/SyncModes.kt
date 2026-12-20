package com.gray.lantern

import be.tarsos.dsp.AudioEvent
import be.tarsos.dsp.io.TarsosDSPAudioFormat
import be.tarsos.dsp.onsets.ComplexOnsetDetector
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

// Pure maths for music sync (no Android imports so SyncModesTest can run on the JVM).
enum class From { PALETTE, SPECTRUM }
enum class Reacts { BEAT, VOLUME }
enum class Motion { STEP, FLASH, DRIFT }

data class SyncMode(val name: String, val from: From, val reacts: Reacts, val motion: Motion, val speed: Int, val builtin: Boolean = false)

val PRESETS = listOf(
    SyncMode("Pulse", From.PALETTE, Reacts.BEAT, Motion.STEP, 50, true),
    SyncMode("Spectrum", From.SPECTRUM, Reacts.VOLUME, Motion.DRIFT, 50, true),
    SyncMode("Beat flash", From.PALETTE, Reacts.BEAT, Motion.FLASH, 10, true),
    SyncMode("Smooth flow", From.PALETTE, Reacts.VOLUME, Motion.DRIFT, 30, true),
)

fun allSyncModes(custom: List<SyncMode>) = PRESETS + custom

// Not a real mode: Runner swaps in a preset every ~8 s (see AutoPicker).
val AUTO = SyncMode("Auto", From.PALETTE, Reacts.BEAT, Motion.STEP, 50, true)

fun pickableModes(custom: List<SyncMode>) = allSyncModes(custom) + AUTO

// Stored as "name|from|reacts|motion|speed"; the UI strips '|' from names.
fun SyncMode.encode() = "$name|${from.name}|${reacts.name}|${motion.name}|$speed"
fun decodeMode(s: String) = s.split("|").let { SyncMode(it[0], From.valueOf(it[1]), Reacts.valueOf(it[2]), Motion.valueOf(it[3]), it[4].toInt()) }

// One analysed block of audio: overall rms, three band levels (tilted so treble is visible), a beat flag and the
// auto-gained level (rms / running peak, 0..1) that drives the colours.
data class Audio(val rms: Float, val bass: Float, val mid: Float, val treble: Float, val beat: Boolean, val level: Float = rms)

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

// The sensitivity slider (1..100) is a trim of +-12 dB on top of the auto-gain.
fun trimOf(psens: Int) = 10f.pow((psens - 50) / 50f * 12f / 20f)

// Beat/tempo tracker fed the same float blocks as the Analyzer (AubioTempo is the real one; null in JVM tests).
interface BeatTracker { fun feed(x: FloatArray): Boolean; fun bpm(): Float }

private const val FRAME = 1024 // samples per analysed block

class Analyzer(private val rate: Int, private val tempo: BeatTracker? = null) {
    private var lastBeat = 0L
    private var seen = 0L
    private var onset = false
    private val x = FloatArray(FRAME)
    private val ev = AudioEvent(TarsosDSPAudioFormat(rate.toFloat(), 16, 1, true, false)).also { it.floatBuffer = x }
    // 0.3 = TarsosDSP's default peak threshold; it keeps the compressed-kick test at 8 beats in 4 s (7 at 0.5, 12 at 0.2)
    private val onsets = ComplexOnsetDetector(FRAME, 0.3).also { d -> d.setHandler { _, _ -> onset = true } }
    val gain = AutoGain()

    // BPM from aubio, 0 until it has locked on (or when it is not available).
    fun bpm() = tempo?.bpm() ?: 0f

    fun feed(b: ShortArray, n: Int, now: Long): Audio {
        var s = 0.0
        for (i in 0 until n) { val v = b[i] / 32768.0; s += v * v }
        val r = sqrt(s / n).toFloat()
        fun band(k: Float, vararg f: Int) = k * f.sumOf { goertzel(b, n, it).toDouble() }.toFloat()
        val bass = band(1f, 60, 120, 200)
        // Both detectors want whole blocks and must see every one, so a short read is skipped.
        var hit = false
        if (n == FRAME) {
            for (i in 0 until n) x[i] = b[i] / 32768f
            seen += n
            ev.setBytesProcessed(seen * 2) // 16-bit mono; the detector's inter-onset check reads the time stamp
            onset = false
            onsets.process(ev)
            hit = onset
            if (tempo?.feed(x) == true) hit = true
        }
        val beat = hit && now - lastBeat > 250 && r > 0.01f
        if (beat) lastBeat = now
        return Audio(r, bass, band(2f, 500, 1000, 2000), band(4f, 4000, 8000, 12000), beat, gain.norm(r, now))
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
}

private const val QUIET = 0.004f // rms below this counts as silence

// Colour (0..255) for one frame; brightness is the strip's own setting. dtMs since the previous frame; trim scales the auto-gained level.
fun syncFrame(m: SyncMode, s: SyncState, a: Audio, pal: List<FloatArray>, dtMs: Long, trim: Float): FloatArray {
    val dt = dtMs / 1000f
    s.quiet = if (a.rms < QUIET) s.quiet + dt else 0f
    s.gain = if (s.quiet >= 2f) max(0f, s.gain - dt * 2) else 1f // fade out over 0.5 s after 2 s of silence; back at once with sound
    val lvl = (a.level * trim).coerceIn(0f, 1f)
    s.flash = max(0f, s.flash - dt / (0.12f + m.speed * 0.0028f)) // linear to fully dark: 120 ms at speed 0, 400 ms at 100
    if (m.reacts == Reacts.BEAT) {
        if (a.beat) { s.target += 1; s.flash = 1f }
    } else {
        s.target += dt * (0.3f + m.speed / 25f) * lvl
        s.flash = max(s.flash, lvl)
    }
    val ease = min(1f, dt * (1 + m.speed / 10f))
    s.phase += (s.target - s.phase) * ease
    val env = when (m.motion) {
        Motion.STEP -> 0.45f + 0.55f * lvl
        Motion.FLASH -> max(s.flash, 0.15f * lvl) // dim glow between beats, so playing music never leaves the strip black
        Motion.DRIFT -> 0.4f + 0.6f * lvl
    }
    val base = if (m.from == From.SPECTRUM) {
        val k = if (m.motion == Motion.DRIFT) ease else 1f
        s.bands[0] += (a.bass - s.bands[0]) * k; s.bands[1] += (a.mid - s.bands[1]) * k; s.bands[2] += (a.treble - s.bands[2]) * k
        val mx = max(s.bands.max(), 1e-6f)
        FloatArray(3) { s.bands[it] / mx * 255f } // strongest band at full, others relative
    } else if (m.motion == Motion.DRIFT) cyc(pal, s.phase)
    else pal[Math.floorMod(floor(s.target).toInt(), pal.size)]
    return scale(base, env * s.gain)
}
