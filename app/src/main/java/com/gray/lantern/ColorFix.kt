package com.gray.lantern

import kotlin.math.roundToInt

// Per-colour correction so the strip matches the screen. Table = 7 anchors x (r,g,b) gains:
// white, then red 0, yellow 60, green 120, cyan 180, blue 240, magenta 300 degrees.
object ColorFix {
    const val ANCHORS = 7
    val IDENTITY = FloatArray(ANCHORS * 3) { 1f }
    @Volatile var table: FloatArray = IDENTITY // set by Store; read on every colour sent

    fun parse(s: String?): FloatArray =
        s?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == ANCHORS * 3 }?.toFloatArray() ?: IDENTITY.copyOf()

    fun nudge(t: FloatArray, anchor: Int, ch: Int, steps: Int): FloatArray =
        t.copyOf().also { it[anchor * 3 + ch] = (it[anchor * 3 + ch] + 0.05f * steps).coerceIn(0.5f, 1.5f) }

    // Gain at a hue/saturation: interpolate the two neighbouring hue anchors, blend to white as saturation drops.
    fun gains(t: FloatArray, hue: Float, sat: Float): FloatArray {
        val pos = (hue % 360f + 360f) % 360f / 60f
        val i = pos.toInt() % 6; val f = pos - pos.toInt(); val j = (i + 1) % 6
        return FloatArray(3) { ch ->
            val hueGain = t[(1 + i) * 3 + ch] * (1 - f) + t[(1 + j) * 3 + ch] * f
            t[ch] * (1 - sat) + hueGain * sat
        }
    }

    fun apply(r: Int, g: Int, b: Int, t: FloatArray = table): IntArray {
        val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
        if (mx == 0) return intArrayOf(r, g, b)
        val sat = (mx - mn).toFloat() / mx
        val hue = if (mx == mn) 0f else when (mx) {
            r -> 60f * (g - b) / (mx - mn)
            g -> 60f * (2 + (b - r).toFloat() / (mx - mn))
            else -> 60f * (4 + (r - g).toFloat() / (mx - mn))
        }
        val k = gains(t, hue, sat)
        return intArrayOf((r * k[0]).roundToInt().coerceIn(0, 255), (g * k[1]).roundToInt().coerceIn(0, 255), (b * k[2]).roundToInt().coerceIn(0, 255))
    }
}

// The one place every UI/mode colour becomes a command; Lab's raw test colours skip it on purpose.
fun fixedColor(r: Int, g: Int, b: Int): ByteArray = ColorFix.apply(r, g, b).let { Cmd.color(it[0], it[1], it[2]) }

// Colour pad: x = saturation 0..1 (left to right), y = strip brightness 100 (top) to 1 (bottom).
fun padSat(fx: Float) = fx.coerceIn(0f, 1f)
fun padBright(fy: Float) = (100 - 99 * fy.coerceIn(0f, 1f)).roundToInt()
fun padY(bright: Int) = (100 - bright) / 99f
