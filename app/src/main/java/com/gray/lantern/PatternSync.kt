package com.gray.lantern

import kotlin.math.max
import kotlin.math.roundToInt

// Turns audio frames into commands for the Patterns style (no Android imports so PatternSyncTest can run on the JVM).

// What to send for one frame; null = nothing. [env] is the brightness share, also used for the on-screen lamp.
class Step(val pattern: Int?, val bright: Int?, val speed: Int?, val env: Float)

private const val HOLD_MS = 400L // a pattern did not play when speed followed straight on; tune on the strip

class PatternSync {
    var quiet = 0f; private set // seconds of silence
    private var gain = 1f
    private var flash = 0f
    private var sinceBeat = 9999L
    private var sent: Int? = null
    private var holdUntil = 0L
    private var sentBright = -1
    private var sentSpeed = -1
    private var speedAt = -1000L

    // The strip lost its state or was used for something else: send everything again (a running hold still counts).
    fun reset() { sent = null; sentBright = -1; sentSpeed = -1 }

    fun frame(now: Long, want: Int?, a: Audio, section: Section, climb: Float?, user: Int, dtMs: Long, trim: Float): Step {
        val dt = dtMs / 1000f
        quiet = if (a.rms < QUIET) quiet + dt else 0f
        gain = if (quiet >= 2f) max(0f, gain - dt * 2) else 1f // as syncFrame()
        flash = if (a.beat) 1f else max(0f, flash - dtMs / 300f)
        sinceBeat = if (a.beat) 0L else sinceBeat + dtMs
        val share = 0.25f + 0.45f * ((sinceBeat - 1000) / 1000f).coerceIn(0f, 1f) // rests brighter once beats stop for 1-2 s
        val env = (0.3f + 0.7f * max(flash, share * (a.level * trim).coerceIn(0f, 1f))) * gain
        if (want == null || now < holdUntil) return Step(null, null, null, env) // hold first: not even another pattern
        val top = max(1, user)
        val bright = (top * env).roundToInt().coerceIn(1, top)
        if (want != sent) {
            val start = if (gain < 1f) bright else top // no full flash in a silent room
            sent = want; sentBright = start; holdUntil = now + HOLD_MS
            return Step(want, start, null, env)
        }
        val speed = (when (section) {
            Section.CALM -> 25f
            Section.GROOVE -> if (a.bpm > 0f) (30f + (a.bpm - 70f) / 110f * 40f).coerceIn(30f, 70f) else 50f
            Section.BUILD -> 40f + 50f * (climb ?: 0f)
            Section.PEAK -> 90f
        } / 5f).roundToInt() * 5
        return Step(
            null,
            bright.takeIf { it != sentBright }?.also { sentBright = it },
            speed.takeIf { it != sentSpeed && now - speedAt >= 1000 }?.also { sentSpeed = it; speedAt = now },
            env,
        )
    }
}
