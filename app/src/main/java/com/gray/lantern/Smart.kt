package com.gray.lantern

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// Pure logic for drop detection, the Auto mode picker and colour extraction (no Android imports so SmartTest can run on the JVM).

// A drop = energy has been rising for 4-8 s, then the bass jumps. Works on 250 ms windows of the auto-gained level and the bass band.
class DropDetector {
    private val lvl = ArrayDeque<Float>() // newest last, up to 32 windows = 8 s
    private val bass = ArrayDeque<Float>()
    private var accL = 0f; private var accB = 0f; private var n = 0
    private var winStart = -1L
    private var lastDrop = -COOLDOWN

    fun feed(now: Long, level: Float, bassAmp: Float): Boolean {
        if (winStart < 0) winStart = now
        accL += level; accB += bassAmp; n++
        if (now - winStart < 250) return false
        val l = accL / n; val b = accB / n
        accL = 0f; accB = 0f; n = 0; winStart = now
        val drop = now - lastDrop >= COOLDOWN && isDrop(l, b)
        lvl.addLast(l); bass.addLast(b)
        if (lvl.size > 32) { lvl.removeFirst(); bass.removeFirst() }
        if (drop) { lastDrop = now; lvl.clear(); bass.clear() } // the next build-up starts from scratch
        return drop
    }

    private fun isDrop(l: Float, b: Float): Boolean {
        if (lvl.size < 16) return false // need at least 4 s of history
        val h = lvl.toList()
        val older = h.take(h.size / 2).average()
        val newer = h.drop(h.size / 2).average()
        val rising = newer > older * 1.25 && newer > 0.15
        val recentBass = bass.toList().takeLast(8).average()
        return rising && b > recentBass * 1.8 && b > 0.02f && l > 0.2f
    }

    private companion object { const val COOLDOWN = 15_000L }
}

private fun clamp01(v: Float) = v.coerceIn(0f, 1f)

// How well each preset suits the music: bpm (0 = unknown), energy 0..1, bass and treble as shares of the three bands.
fun autoScores(bpm: Int, energy: Float, bass: Float, treble: Float): Map<String, Float> {
    val b = if (bpm == 0) 100 else bpm
    return mapOf(
        "Smooth flow" to 0.6f * (1 - energy) + 0.4f * clamp01((110 - b) / 40f), // calm and slow
        "Beat flash" to 0.5f * clamp01((b - 100) / 40f) + 0.5f * energy, // fast and punchy
        "Pulse" to 0.6f * bass + 0.4f * (1 - clamp01(abs(b - 110) / 30f)), // bass-heavy, mid tempo
        "Spectrum" to 0.7f * clamp01(treble * 2.5f) + 0.3f * (1 - bass), // bright, wide
    )
}

// Switches only when another preset beats the current one by a clear margin, the music itself changed a lot (tempo
// or energy since the last switch) and the current preset has run for at least 16 s, so Auto does not flap.
class AutoPicker(var current: String = "Pulse") {
    private var changedAt = -HOLD
    private var refBpm = 0
    private var refEnergy = -1f

    fun pick(bpm: Int, energy: Float, bass: Float, treble: Float, nowMs: Long = 0): String {
        if (nowMs - changedAt < HOLD) return current
        val big = refEnergy < 0 || abs(energy - refEnergy) >= 0.25f || (bpm > 0 && refBpm > 0 && abs(bpm - refBpm) >= 15)
        val s = autoScores(bpm, energy, bass, treble)
        val best = s.maxBy { it.value }
        if (big && best.key != current && best.value > (s[current] ?: 0f) + 0.15f) {
            current = best.key; changedAt = nowMs; refBpm = bpm; refEnergy = energy
        } else if (refEnergy < 0) { refBpm = bpm; refEnergy = energy } // first look: remember what the music was like
        return current
    }

    private companion object { const val HOLD = 16_000L }
}

// hue 0..360, s and v 0..1
fun rgbToHsv(rgb: Int): FloatArray {
    val r = (rgb shr 16 and 255) / 255f; val g = (rgb shr 8 and 255) / 255f; val b = (rgb and 255) / 255f
    val mx = max(r, max(g, b)); val d = mx - min(r, min(g, b))
    val h = when {
        d == 0f -> 0f
        mx == r -> 60f * (((g - b) / d + 6) % 6)
        mx == g -> 60f * ((b - r) / d + 2)
        else -> 60f * ((r - g) / d + 4)
    }
    return floatArrayOf(h, if (mx == 0f) 0f else d / mx, mx)
}

fun hsvToRgb(h: Float, s: Float, v: Float): Int {
    fun ch(n: Int): Int {
        val k = (n + h / 60f) % 6
        return ((v - v * s * max(0f, min(min(k, 4 - k), 1f))) * 255f + 0.5f).toInt()
    }
    return (ch(5) shl 16) or (ch(3) shl 8) or ch(1)
}

// Up to n vivid colours (0xRRGGBB) from a small ARGB pixel array (the caller scales the image to 32 x 32).
// Hues go into 24 buckets of 15 degrees; dull and dark pixels are skipped; buckets rank by total saturation (frequent and vivid).
fun extractPalette(px: IntArray, n: Int = 6): List<Int> {
    val cnt = IntArray(24); val sat = FloatArray(24); val hue = FloatArray(24)
    for (p in px) {
        if (p ushr 24 < 128) continue
        val c = rgbToHsv(p)
        if (c[1] < 0.35f || c[2] < 0.3f) continue
        val k = min((c[0] / 15f).toInt(), 23)
        cnt[k]++; sat[k] += c[1]; hue[k] += c[0]
    }
    val ranked = (0 until 24).filter { cnt[it] > 0 }.sortedByDescending { sat[it] }
    val chosen = ArrayList<Int>()
    for (gap in intArrayOf(2, 1)) // first keep hues 30 degrees apart; only if that leaves too few, allow neighbours
        for (k in ranked) if (chosen.size < n && k !in chosen && chosen.all { min(abs(it - k), 24 - abs(it - k)) >= gap }) chosen.add(k)
    return chosen.map { hsvToRgb(hue[it] / cnt[it], max(0.8f, sat[it] / cnt[it]), 1f) }
}

// Average of ARGB pixels with a saturation boost (video is often washed out), as 0..255 floats.
fun screenColor(px: IntArray, boost: Float = 1.5f): FloatArray {
    if (px.isEmpty()) return FloatArray(3)
    var r = 0L; var g = 0L; var b = 0L
    for (p in px) { r += p shr 16 and 255; g += p shr 8 and 255; b += p and 255 }
    val avg = ((r / px.size).toInt() shl 16) or ((g / px.size).toInt() shl 8) or (b / px.size).toInt()
    val c = rgbToHsv(avg)
    val o = hsvToRgb(c[0], min(1f, c[1] * boost), c[2])
    return rgbF(o shr 16 and 255, o shr 8 and 255, o and 255)
}
