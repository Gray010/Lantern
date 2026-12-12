package com.gray.lantern

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// Pure maths for music sync (no Android imports so SyncModesTest can run on the JVM).
enum class From { PALETTE, SPECTRUM }
enum class Reacts { BEAT, VOLUME }
enum class Motion { STEP, FLASH, DRIFT }

data class SyncMode(val name: String, val from: From, val reacts: Reacts, val motion: Motion, val speed: Int, val builtin: Boolean = false)

val PRESETS = listOf(
    SyncMode("Pulse", From.PALETTE, Reacts.BEAT, Motion.STEP, 50, true),
    SyncMode("Spectrum", From.SPECTRUM, Reacts.VOLUME, Motion.DRIFT, 50, true),
    SyncMode("Beat flash", From.PALETTE, Reacts.BEAT, Motion.FLASH, 50, true),
    SyncMode("Smooth flow", From.PALETTE, Reacts.VOLUME, Motion.DRIFT, 30, true),
)

fun allSyncModes(custom: List<SyncMode>) = PRESETS + custom

// Stored as "name|from|reacts|motion|speed"; the UI strips '|' from names.
fun SyncMode.encode() = "$name|${from.name}|${reacts.name}|${motion.name}|$speed"
fun decodeMode(s: String) = s.split("|").let { SyncMode(it[0], From.valueOf(it[1]), Reacts.valueOf(it[2]), Motion.valueOf(it[3]), it[4].toInt()) }

// One analysed block of audio: overall level, three band levels (tilted so treble is visible) and a beat flag.
data class Audio(val rms: Float, val bass: Float, val mid: Float, val treble: Float, val beat: Boolean)

class Analyzer(private val rate: Int) {
    private var avg = 0.01f
    private var lastBeat = 0L

    fun feed(b: ShortArray, n: Int, now: Long): Audio {
        var s = 0.0
        for (i in 0 until n) { val x = b[i] / 32768.0; s += x * x }
        val r = sqrt(s / n).toFloat()
        avg = avg * 0.96f + r * 0.04f
        val beat = r > avg * 1.5f && r > 0.01f && now - lastBeat > 250
        if (beat) lastBeat = now
        fun band(k: Float, vararg f: Int) = k * f.sumOf { goertzel(b, n, it).toDouble() }.toFloat()
        return Audio(r, band(1f, 60, 120, 200), band(2f, 500, 1000, 2000), band(4f, 4000, 8000, 12000), beat)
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

// Colour (0..255) for one frame, before the user's brightness. dtMs since the previous frame; sens scales rms to 0..1.
fun syncFrame(m: SyncMode, s: SyncState, a: Audio, pal: List<FloatArray>, dtMs: Long, sens: Float): FloatArray {
    val dt = dtMs / 1000f
    s.quiet = if (a.rms < QUIET) s.quiet + dt else 0f
    s.gain = if (s.quiet >= 2f) max(0f, s.gain - dt * 2) else 1f // fade out over 0.5 s after 2 s of silence; back at once with sound
    val lvl = (a.rms * sens).coerceIn(0f, 1f)
    if (m.reacts == Reacts.BEAT) {
        if (a.beat) { s.target += 1; s.flash = 1f }
    } else {
        s.target += dt * (0.3f + m.speed / 25f) * lvl
        s.flash = max(s.flash, lvl)
    }
    s.flash *= exp(-dt / (0.5f - m.speed * 0.004f)) // 0.5 s decay at speed 0, 0.1 s at 100
    val ease = min(1f, dt * (1 + m.speed / 10f))
    s.phase += (s.target - s.phase) * ease
    val env = when (m.motion) {
        Motion.STEP -> lvl
        Motion.FLASH -> 0.1f + 0.9f * s.flash
        Motion.DRIFT -> 0.25f + 0.75f * lvl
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
