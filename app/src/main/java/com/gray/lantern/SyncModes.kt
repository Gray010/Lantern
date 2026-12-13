package com.gray.lantern

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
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
data class Audio(
    val rms: Float, val bass: Float, val mid: Float, val treble: Float, val beat: Boolean, val level: Float = rms,
    val tempo: Float = 0f, val stability: Float = 0f, // PLP: BPM once locked (else 0), 0..1
)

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

// Lawson's exponential filter: moves towards the new value at the rise rate going up, the decay rate going down.
class ExpFilter(private val decay: Float, private val rise: Float, var value: Float = 0f) {
    fun update(x: Float): Float { value += (if (x > value) rise else decay) * (x - value); return value }
}

private const val WIN = 2 * HOP
private const val BANDS = 24 // mel, 40 Hz..12 kHz
private const val NOV_BINS = 9 // novelty from bins 0..8 (< 390 Hz): kick and bass, so hats and vocals cannot steal the phase
private const val QUIET = 0.004f // rms below this counts as silence
private val WLED_RISE = 1 - 0.25f.pow(FRAME_MS / 23f) // WLED's 0.75 / 0.17 are per ~23 ms cycle; ours is 11.6 ms
private val WLED_FALL = 1 - 0.83f.pow(FRAME_MS / 23f)
private val WLED_GATE = 0.85f.pow(FRAME_MS / 23f)

private fun melOf(f: Double) = 2595 * log10(1 + f / 700)
private fun hzOf(m: Double) = 700 * (10.0.pow(m / 2595) - 1)

// Audio in, [Audio] out once per 512-sample hop: mel bands (Lawson gain, WLED smoothing, squelch gate), bass/mid/treble
// with the common-mode floor removed, and PLP beats. The window is 1024 samples (two hops), Hann.
class Analyzer {
    val gain = AutoGain()
    var lookahead = 0 // frames, see lookFrames()
    private val track = BeatTracker()
    private val hop = ShortArray(HOP); private var fill = 0
    private val buf = DoubleArray(WIN)
    private val re = DoubleArray(WIN); private val im = DoubleArray(WIN)
    private val hann = DoubleArray(WIN) { 0.5 - 0.5 * cos(2 * PI * it / WIN) }
    private val norm = 2 / hann.sum() // |X| of a sine = its amplitude
    private val spec = DoubleArray(WIN / 2 + 1)
    private val prevY = DoubleArray(NOV_BINS)
    private var steps = 0
    private val novHist = ArrayDeque<Double>()
    private val rmsHist = ArrayDeque<Float>()
    private val bandW = Array(BANDS) { DoubleArray(WIN / 2 + 1) } // triangular filters, each summing to 1
    private val mel = FloatArray(BANDS)
    private val smooth = FloatArray(BANDS)
    private val melGain = ExpFilter(0.01f, 0.99f, 1e-6f)
    private val common = Array(3) { ExpFilter(0.99f, 0.01f) } // common mode: tracks the quiet floor of each group
    private val out = Array(3) { ExpFilter(0.2f, 0.99f) }

    init {
        val lo = melOf(40.0); val step = (melOf(12000.0) - lo) / (BANDS + 1)
        val edge = DoubleArray(BANDS + 2) { hzOf(lo + step * it) }
        for (b in 0 until BANDS) {
            for (k in bandW[b].indices) {
                val f = k * AUDIO_RATE.toDouble() / WIN
                bandW[b][k] = when {
                    f <= edge[b] || f >= edge[b + 2] -> 0.0
                    f <= edge[b + 1] -> (f - edge[b]) / (edge[b + 1] - edge[b])
                    else -> (edge[b + 2] - f) / (edge[b + 2] - edge[b + 1])
                }
            }
            val sum = bandW[b].sum()
            if (sum > 0) for (k in bandW[b].indices) bandW[b][k] /= sum
        }
    }

    // Null until a full hop of 512 samples has arrived; then the analysis of the last completed hop, beat flag included.
    fun feed(b: ShortArray, n: Int, now: Long): Audio? {
        var a: Audio? = null
        var beat = false
        for (i in 0 until n) {
            hop[fill++] = b[i]
            if (fill == HOP) { fill = 0; a = step(now); beat = beat || a.beat }
        }
        return a?.copy(beat = beat)
    }

    private fun step(now: Long): Audio {
        System.arraycopy(buf, HOP, buf, 0, HOP)
        var s = 0.0
        for (i in 0 until HOP) { val x = hop[i] / 32768.0; buf[HOP + i] = x; s += x * x }
        val r = sqrt(s / HOP).toFloat()
        for (i in 0 until WIN) { re[i] = buf[i] * hann[i]; im[i] = 0.0 }
        fft(re, im)
        for (k in spec.indices) spec[k] = sqrt(re[k] * re[k] + im[k] * im[k]) * norm
        steps++

        // novelty: log-compressed (gamma 1000) half-wave-rectified spectral flux, minus the mean of the last 10 frames
        var nov = 0.0
        for (k in 0 until NOV_BINS) { val y = ln(1 + 1000 * spec[k]); if (steps > 2) nov += max(0.0, y - prevY[k]); prevY[k] = y }
        val la = if (novHist.isEmpty()) 0.0 else novHist.average()
        novHist.addLast(nov); if (novHist.size > 10) novHist.removeFirst()
        rmsHist.addLast(r); if (rmsHist.size > 22) rmsHist.removeFirst() // 250 ms hold so a quiet bar is not silence
        val open = rmsHist.max() >= QUIET
        val beat = if (open) track.feed(max(0.0, nov - la), lookahead) else { track.reset(); novHist.clear(); false }

        for (b in 0 until BANDS) { var m = 0.0; for (k in spec.indices) m += bandW[b][k] * spec[k]; mel[b] = (m * m).toFloat() }
        if (open) melGain.update(mel.max())
        for (b in 0 until BANDS) {
            val v = mel[b] / max(melGain.value, 1e-9f)
            smooth[b] = if (!open) smooth[b] * WLED_GATE else smooth[b] + (if (v > smooth[b]) WLED_RISE else WLED_FALL) * (v - smooth[b])
        }
        fun group(from: Int, to: Int, g: Int): Float { // loudest band of the group, so wide groups are not diluted
            var m = 0f
            for (b in from until to) m = max(m, smooth[b])
            common[g].update(m)
            return out[g].update(max(0f, m - common[g].value)).coerceAtMost(1f)
        }
        return Audio(r, group(0, 4, 0), group(4, 14, 1), group(14, BANDS, 2), beat, gain.norm(r, now), track.tempo, track.stability)
    }
}

class SyncState {
    var target = 0f // palette position: +1 per beat, or grows with volume
    var phase = 0f // eased towards target for DRIFT
    var flash = 0f
    var quiet = 0f // seconds of silence
    var gain = 1f // 1 = normal, 0 = dark after long silence
    val bands = FloatArray(3)
    var env = 0f // pulse 0..1: Runner sends it as strip brightness, so the hue on the LEDs stays pure
}

// Pure colour (0..255) for one frame; the pulse is left in [SyncState.env]. dtMs since the previous frame; trim scales the auto-gained level.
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
        Motion.FLASH -> s.flash
        Motion.DRIFT -> 0.4f + 0.6f * lvl
    }
    val base = if (m.from == From.SPECTRUM) {
        val k = if (m.motion == Motion.DRIFT) ease else 1f
        s.bands[0] += (a.bass - s.bands[0]) * k; s.bands[1] += (a.mid - s.bands[1]) * k; s.bands[2] += (a.treble - s.bands[2]) * k
        val mx = max(s.bands.max(), 0.1f) // floor: a flat sound leaves the bands near zero, do not blow noise up to full colour
        FloatArray(3) { s.bands[it] / mx * 255f } // strongest band at full, others relative
    } else if (m.motion == Motion.DRIFT) cyc(pal, s.phase)
    else pal[Math.floorMod(floor(s.target).toInt(), pal.size)]
    s.env = env * s.gain
    return base
}
