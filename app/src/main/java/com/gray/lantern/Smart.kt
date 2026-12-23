package com.gray.lantern

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

// Pure logic for drop detection, the Auto mode and colour extraction (no Android imports so SmartTest can run on the JVM).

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

enum class Section(val label: String) { CALM("calm part"), GROOVE("groove"), BUILD("build-up"), PEAK("peak") }

val SUITED = mapOf(
    Section.CALM to listOf("Ember", "Smooth flow", "Tempo wash"),
    Section.GROOVE to listOf("Pulse", "Kick & snare", "Spectrum"),
    Section.BUILD to listOf("Sparkle", "Tempo wash"),
    Section.PEAK to listOf("Beat flash", "Kick & snare", "Pulse"),
)

private fun patternNames(keep: (Pattern) -> Boolean) = PATTERNS.filter(keep).map { it.name }

// The Patterns style's table: no strobes, jumps, marquees, energy, Magic or Auto play.
val PATTERN_SUITED = mapOf(
    Section.CALM to patternNames { it.group == "Water" || it.group == "Fades" },
    Section.GROOVE to patternNames { it.group == "Flow" || it.group == "Tails" },
    Section.BUILD to patternNames { it.group == "Running" },
    Section.PEAK to patternNames { it.name.endsWith(" race") || it.name.endsWith(" flush") || it.name.endsWith(" wave") },
)

// The Auto mode: compares the last ~2 s of loudness with the last ~12 s and picks a suited preset (or pattern).
class AutoDj(private val rnd: Random = Random.Default, private val suited: Map<Section, List<String>> = SUITED) {
    var style = "Pulse"; private set
    var section = Section.GROOVE; private set
    var changes = 0; private set
    var cut = false; private set // the last change was a drop: no crossfade
    private val loud = ArrayDeque<Pair<Long, Float>>() // (time, rms), 12 s
    private val beats = ArrayDeque<Long>() // last 4 s
    private var start = -1L
    private var since = 0L
    private var candidate = Section.GROOVE
    private var candidateAt = 0L
    private var buildAt = 0L
    private var peakRef = 0f
    private var recent = listOf<String>()

    fun feed(now: Long, rms: Float, beat: Boolean, drop: Boolean) {
        if (start < 0) start = now
        loud.addLast(now to rms)
        while (loud.first().first < now - 12_000) loud.removeFirst()
        if (beat) beats.addLast(now)
        while (beats.isNotEmpty() && beats.first() < now - 4000) beats.removeFirst()
        if (drop) {
            section = Section.PEAK; candidate = Section.PEAK; candidateAt = now; peakRef = 0f
            change(now, true)
            return
        }
        val seen = classify(now)
        if (seen != candidate) { candidate = seen; candidateAt = now }
        if (seen != section && now - candidateAt >= 750) { section = seen; if (seen == Section.BUILD) buildAt = now }
        // 27 s leaves 1 s to find a beat, so no style lasts over 28 s
        val due = changes == 0 || now - since >= 27_000 || (style !in suited.getValue(section) && now - since >= 4000)
        if (due && (beat || now - (beats.lastOrNull() ?: start) >= 1000)) change(now, false)
    }

    // 0..1 through a build-up (about 8 s), null outside one.
    fun climb(now: Long) = if (section == Section.BUILD) ((now - buildAt) / 8000f).coerceIn(0f, 1f) else null

    private fun classify(now: Long): Section {
        if (now - start < 2000) return Section.GROOVE
        fun mean(from: Int, to: Int): Float? {
            var s = 0f; var n = 0
            for ((t, v) in loud) if (t > now - to && t <= now - from) { s += v; n++ }
            return if (n == 0) null else s / n
        }
        val short = mean(0, 2000) ?: return Section.GROOVE
        val long = mean(0, 12_000) ?: return Section.GROOVE
        val before = mean(2000, 4000)
        val earlier = mean(4000, 6000)
        if (short < 0.65f * long || beats.isEmpty()) return Section.CALM
        val jump = before != null && short > before * 1.4f
        if (before != null && earlier != null && !jump && short > before * 1.06f && before > earlier * 1.06f) return Section.BUILD
        if (jump && short > long * 1.15f) { peakRef = short; return Section.PEAK }
        if (section == Section.PEAK && short >= peakRef * 0.9f) return Section.PEAK
        return Section.GROOVE
    }

    private fun change(now: Long, drop: Boolean) {
        var pool = suited.getValue(section) - recent.toSet()
        if (pool.isEmpty()) pool = suited.values.flatten().distinct() - recent.toSet()
        style = pool[rnd.nextInt(pool.size)]
        recent = (recent + style).takeLast(2)
        since = now; changes++; cut = drop
    }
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
