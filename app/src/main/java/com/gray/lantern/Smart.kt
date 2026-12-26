package com.gray.lantern

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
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

// Which beat of the bar is beat 1: bass accents and chord changes usually land there.
class BarClock {
    private val score = FloatArray(4); private val weight = FloatArray(4) // per beat position
    private var pos = 3 // of the latest beat
    private var last = -1
    private var count = 0
    private var mean = 0f // running bass
    private var prev: FloatArray? = null

    fun skip(beats: Int) { pos = (pos + beats) % 4 } // beats that were not heard

    fun beat(bass: Float, chroma: FloatArray?) {
        pos = (pos + 1) % 4; count++
        mean = if (count == 1) bass else mean + (bass - mean) * 0.1f
        score[pos] = score[pos] * 0.97f + (if (mean > 0f) bass / mean else 1f)
        weight[pos] = weight[pos] * 0.97f + 1f
        val p = prev
        // each window ends as its beat starts, so a chord change shows one beat late: it counts, doubled, for the previous beat
        if (chroma != null && p != null) score[last] += chroma.indices.sumOf { abs(chroma[it] - p[it]).toDouble() }.toFloat()
        prev = chroma; last = pos
    }

    // Is this beat beat 1? null = not sure yet.
    val one: Boolean? get() = position?.let { it == 0 }

    // Where the latest beat falls in the bar, 0 = beat 1; null = not sure yet.
    val position: Int?
        get() {
            if (count < 16 || weight.any { it == 0f }) return null
            val avg = FloatArray(4) { score[it] / weight[it] }
            val best = avg.indices.maxBy { avg[it] }
            return if (avg[best] >= 1.25f * (avg.sum() - avg[best]) / 3) (pos - best + 4) % 4 else null
        }
}

// Has the music itself changed? Compares the notes and the bass/mid/treble balance of the last 8 beats with the 16 before.
class Novelty {
    private val hist = ArrayDeque<FloatArray>() // 12 notes + 3 band shares per beat, last 24
    private val past = ArrayDeque<Float>() // last 64 differences: what is normal for this song

    // One call per heard beat; [near] a phrase boundary it takes less to count as new.
    fun beat(a: Audio, near: Boolean): Boolean {
        val sum = a.bass + a.mid + a.treble
        val v = FloatArray(15)
        a.chroma?.copyInto(v)
        if (sum > 0f) { v[12] = a.bass / sum; v[13] = a.mid / sum; v[14] = a.treble / sum }
        hist.addLast(v); if (hist.size > 24) hist.removeFirst()
        if (hist.size < 24) return false
        var d = 0f
        for (i in 0 until 15) {
            var new = 0f; var old = 0f
            hist.forEachIndexed { j, x -> if (j < 16) old += x[i] else new += x[i] }
            d += abs(new / 8 - old / 16) / 2
        }
        val mean = if (past.isEmpty()) 0f else past.sum() / past.size
        val dev = if (past.isEmpty()) 0f else sqrt(past.sumOf { ((it - mean) * (it - mean)).toDouble() }.toFloat() / past.size)
        // 16 earlier values first, or the chord loop a song opens with would pass for a change
        val fresh = past.size >= 16 && d > 0.12f && d > mean + (if (near) 1.7f else 2.5f) * dev
        past.addLast(d); if (past.size > 64) past.removeFirst()
        if (fresh) hist.clear() // so one change cannot fire twice
        return fresh
    }
}

enum class Section(val label: String) { CALM("calm part"), GROOVE("groove"), BUILD("build-up"), PEAK("peak") }

private fun patternNames(keep: (Pattern) -> Boolean) = PATTERNS.filter(keep).map { it.name }

private val PEAK_MOVES = setOf("running", "race", "wave", "flush")
val FLASHY_MOVES = setOf("jump", "strobe", "marquee", "7-colour energy", "Magic", "Auto play")

// The patterns that suit each part of a song; the flashing ones only at peaks, and only if [flashy].
fun patternSuited(flashy: Boolean) = mapOf(
    Section.CALM to patternNames { it.group == "Water" || it.group == "Fades" },
    Section.GROOVE to patternNames { it.group == "Flow" || it.group == "Tails" },
    Section.BUILD to patternNames { it.group == "Running" },
    Section.PEAK to patternNames { it.group == "Tails" || it.group == "Open & close" || it.move in PEAK_MOVES || (flashy && it.move in FLASHY_MOVES) },
)

private val HUES = mapOf('R' to 0f, 'Y' to 60f, 'G' to 120f, 'C' to 180f, 'B' to 240f, 'P' to 300f)

// The patterns Auto may mix in: their colours are fixed, so each must be close to a palette colour (orange is red and yellow). White goes with anything.
fun patternsFor(pal: List<FloatArray>, flashy: Boolean): Map<Section, List<String>> {
    val hsv = pal.map { rgbToHsv(packRgb(it)) }
    val have = HUES.filterValues { h -> hsv.any { c -> c[1] >= 0.4f && abs(c[0] - h).let { min(it, 360 - it) } <= 35f } }.keys
    val pale = hsv.any { it[1] < 0.4f }
    fun fits(p: Pattern) =
        if (p.cols.all { it == 'W' }) pale else p.cols.all { it == 'W' || it in have || (it == '7' && have.size == HUES.size) }
    val m = patternSuited(flashy).mapValues { (_, names) -> names.filter { n -> fits(PATTERNS.first { it.name == n }) } }
    return m + (Section.PEAK to m.getValue(Section.PEAK).ifEmpty { m.getValue(Section.BUILD) })
}

// The Auto mode: kicks, drum hits and bass say which part of the song this is (loudness only as a fallback), then it picks a suited preset (or pattern).
class AutoDj(private val rnd: Random = Random.Default, var suited: Map<Section, List<String>> = suitedOf(PRESETS)) {
    var own: Set<String> = emptySet() // style names: they win over a pattern of the same name
    var style = "Pulse"; private set
    var patterns: Map<Section, List<String>> = emptyMap() // patterns Auto may mix in, by section
    var section = Section.GROOVE; private set
    var changes = 0; private set
    var cut = false; private set // the last change was a drop: no crossfade
    var reverse = false; private set // the pattern runs backwards
    private var sinceFlip = 0 // beats since it last turned round
    var hold = false // "Keep this": no style change, drops included; colours, speed and direction go on
    private val bins = ArrayDeque<Float>() // mean rms per 250 ms, newest last, 20 s
    private var acc = 0f; private var n = 0; private var binStart = 0L
    private val beats = ArrayDeque<Long>() // last 4 s
    private val kicks = ArrayDeque<Long>() // last 4 s
    private val hits = ArrayDeque<Long>() // snare or hat, last 4 s
    private val snares = ArrayDeque<Long>() // last 4 s
    private var steadyUntil = -1L // kicks evenly spaced until here
    private var steadyAt = -1L // last time they were, -1 = never in this run
    private var steadyGap = 0L // their spacing then
    private var lastKick = -1L
    private val bass = ArrayDeque<Float>() // mean bass per 250 ms, last 1 s
    private var accBass = 0f
    private var bassRef = 0f // highest 1 s bass, fading over about 30 s
    var energy = 50 // 0..100: higher reaches peak more easily
    private val bar = BarClock()
    private var lastBeat = -1L
    private var sinceBeats = 0 // since the last change
    private var waited = 0 // beats spent waiting for beat 1 after a section or sound change
    private val novelty = Novelty()
    private var fresh = false // the sound changed and the style has not followed yet
    var pace = 1 // pattern colour changes: 0 slower, 1 normal, 2 faster
    var lock: Pattern? = null // Patterns style: keep this movement, only the colour steps
        set(v) { if (v != null && v !== field) { style = v.name; reverse = false }; field = v }
    private var sinceColour = 0 // beats since the pattern or its colour changed
    private var colourAt = -1000L
    private var filled = false // a drum fill since the last colour change
    // The beat grid colour changes land on: beats counted (unheard ones too), and the number beat 1 falls on
    private var beatNo = 0
    private var offset = 0
    private var aligned = false // the bar clock has been sure once
    private var other = 0 // a different offset it now says,
    private var agreed = 0 // for this many beats in a row
    private var start = -1L
    private var since = 0L
    private var shown = Section.GROOVE // the section the current style was picked in
    private var candidate = Section.GROOVE
    private var candidateAt = 0L
    private var buildAt = 0L
    private var peakAt = 0L
    private var noPeakUntil = 0L
    private var peakRef = 0f
    private var dropAt = -1L // a drop whose peak loudness is still being measured

    fun feed(now: Long, a: Audio, drop: Boolean) {
        if (start < 0) { start = now; binStart = now }
        acc += a.rms; accBass += a.bass; n++
        val binDone = now - binStart >= 250
        if (binDone) {
            bins.addLast(acc / n); if (bins.size > 80) bins.removeFirst()
            bass.addLast(accBass / n); if (bass.size > 4) bass.removeFirst()
            bassRef = max(bass.sum() / bass.size, bassRef * 0.9917f) // 30 s at 4 bins a second
            acc = 0f; accBass = 0f; n = 0; binStart = now
        }
        var step = 1 // beats this one stands for: a long gap hides some
        val period = if (a.bpm > 0f) 60_000f / a.bpm else 0f
        // a second beat within half a period (a kick right after its snare) is not another beat of the bar
        val counted = a.beat && !(period > 0f && lastBeat >= 0 && now - lastBeat < period / 2)
        if (counted) {
            if (lastBeat >= 0 && period > 0f && now - lastBeat > 1.6f * period) step = ((now - lastBeat) / period).roundToInt()
            bar.skip(step - 1); bar.beat(a.bass, a.chroma)
            beatNo += step; align()
            sinceBeats += step; sinceColour += step; sinceFlip += step; lastBeat = now
        }
        // within a beat of 8, 16, 24... beats since the last change: where songs tend to turn
        val near = sinceBeats % 8 in listOf(7, 0, 1)
        if (counted && !a.guess && novelty.beat(a, near)) fresh = true
        if (hold) fresh = false // a new sound while held is not saved up
        if (a.beat && !a.guess) beats.addLast(now) // filled-in beats never keep a section alive
        if (a.snare || a.hat) hits.addLast(now)
        if (a.snare && !a.guess) snares.addLast(now)
        if (a.kick) { kicks.addLast(now); lastKick = now }
        for (q in listOf(beats, hits, snares, kicks)) while (q.isNotEmpty() && q.first() < now - 4000) q.removeFirst()
        if ((a.kick || a.snare) && fill(now, period)) filled = true
        if (a.kick) steady(now)
        if (now < steadyUntil) steadyAt = now
        if (drop) {
            section = Section.PEAK; candidate = Section.PEAK; candidateAt = now; peakAt = now; noPeakUntil = 0; dropAt = now
            if (lock == null && (!hold || changes == 0)) change(now, true) else if (counted) recolour(now, period, step)
            return
        }
        if (binDone) {
            if (dropAt >= 0 && now - dropAt >= 2000) { peakRef = mean(0, 8) ?: 0f; dropAt = -1 } // the 2 s after the drop
            val seen = classify(now)
            if (seen != candidate) { candidate = seen; candidateAt = now }
            if (seen != section && now - candidateAt >= (if (near) 250 else 500)) {
                section = seen
                if (seen == Section.BUILD) buildAt = now
                if (seen == Section.PEAK) { peakAt = now; peakRef = mean(0, 8) ?: 0f; dropAt = -1 }
            }
        }
        // A style changes only for a musical reason: a new section or a new sound, on beat 1 when that is close.
        val moved = section != shown
        val due = moved || fresh
        if (!due) waited = 0
        val gone = style !in suited.getValue(shown) && style !in patterns[shown].orEmpty() // a pattern no longer allowed
        val go = if (a.beat) {
            changes == 0 || gone || due && ((moved && section == Section.PEAK) || bar.one != false || waited++ >= 3)
        } else {
            now - (if (lastBeat < 0) start else lastBeat) >= 1000 && // no beat to wait for
                (changes == 0 || gone || (moved && now - since >= 2_000))
        }
        if (go && lock == null && (!hold || changes == 0)) change(now, false) else if (counted) recolour(now, period, step)
    }

    // The first sure bar clock sets the grid; after that it takes 4 beats in a row to move it.
    private fun align() {
        val o = bar.position?.let { (beatNo - it).mod(4) }
        if (o == null || (aligned && o == offset)) { agreed = 0; return }
        agreed = if (o == other) agreed + 1 else 1
        other = o
        if (!aligned || agreed >= 4) { offset = o; aligned = true; agreed = 0 }
    }

    // The same movement in its next allowed colour, on the beat grid, and now and then the other way. Not a style change.
    private fun recolour(now: Long, period: Float, step: Int) {
        val cur = patternOf(style) ?: return
        val every = when (pace) { 0 -> 4; 1 -> 2; else -> if (period < 450f) 2 else 1 } // period 0 = unknown
        // due when this beat, or one not heard just before it, is on the grid
        val due = (beatNo - offset).floorDiv(every) > (beatNo - step - offset).floorDiv(every)
        if (!due || sinceColour < every || now - colourAt < 420) return // 420: just past PatternSync's hold
        // it turns round only with a colour step, so two commands never share a hold; never when calm or building up
        val wait = when (section) { Section.PEAK -> if (filled) 4 else 8; Section.GROOVE -> 16; else -> null }
        if (cur.back != null && wait != null && sinceFlip >= wait) { reverse = !reverse; sinceFlip = 0 }
        sinceColour = 0; colourAt = now; filled = false
        val allowed = patterns[shown]?.takeIf { style in it } ?: suited.getValue(shown)
        val pool = PATTERNS.filter { it.move == cur.move && (lock != null || it.name in allowed) }.map { it.name } // a lock takes every colour
        if (pool.isNotEmpty()) style = pool[(pool.indexOf(style) + 1) % pool.size]
    }

    // 3 or more kicks and snares within one beat, at least twice the usual rate of the last 4 s.
    private fun fill(now: Long, period: Float): Boolean {
        if (period <= 0f) return false
        val n = kicks.count { it > now - period } + snares.count { it > now - period }
        return n >= 3 && n >= 2 * (kicks.size + snares.size) * period / 4000
    }

    private fun patternOf(name: String) = if (name in own) null else PATTERNS.firstOrNull { it.name == name }

    // 0..1 through a build-up (about 8 s), null outside one.
    fun climb(now: Long) = if (section == Section.BUILD) ((now - buildAt) / 8000f).coerceIn(0f, 1f) else null

    // Mean of [len] bins ending [ago] bins back, null if there is nothing that old.
    private fun mean(ago: Int, len: Int): Float? {
        val to = bins.size - ago
        if (to <= 0) return null
        val from = max(0, to - len)
        var s = 0f
        for (i in from until to) s += bins[i]
        return s / (to - from)
    }

    // Seven evenly spaced kicks start it; after that, three at the same spacing are enough (a short break). It ends 3 gaps after the last kick.
    private fun steady(now: Long) {
        val gaps = kicks.zipWithNext { a, b -> b - a }
        fun near(g: Long, to: Long) = abs(g - to) <= to * 0.15
        if (kicks.size >= 7) {
            val mid = gaps.sorted()[gaps.size / 2]
            if (gaps.count { near(it, mid) } >= gaps.size * 0.7) { steadyGap = mid; steadyUntil = now + 3 * mid; return }
        }
        if (recentSteady(now) && gaps.size >= 2 && gaps.takeLast(2).all { near(it, steadyGap) })
            steadyUntil = now + 3 * steadyGap
    }

    private fun recentSteady(now: Long) = steadyAt >= 0 && now - steadyAt < 30_000

    private fun classify(now: Long): Section {
        if (bins.size < 8) return Section.GROOVE
        val short = mean(0, 8)!! // last 2 s
        val before = mean(8, 8)
        val earlier = mean(16, 8)
        val loud = bins.filter { it >= QUIET }.sorted()
        val median = if (loud.isEmpty()) 0f else loud[loud.size / 2]
        val had = recentSteady(now)
        // a song with a kick has to get much quieter: its claps and hats swing the loudness
        if (beats.isEmpty() || short < (if (had) 0.6f else 0.75f) * median) return Section.CALM
        if (dropAt >= 0) return Section.PEAK
        val rising = mean(0, 4)!! > mean(4, 4)!! * 1.04f
        val jump = before != null && short > before * 1.4f
        val build = rising && !jump && before != null && earlier != null && short > before * 1.06f && before > earlier * 1.06f
        if (had && now - lastKick >= 2000) { // the kick dropped out
            val late = hits.count { it > now - 2000 }
            return if (late >= hits.size - late + 2 || build) Section.BUILD else Section.CALM
        }
        if (build) return Section.BUILD
        val steady = now < steadyUntil
        if (steady || kicks.size >= 4) {
            if (steady) peakRef = Float.MAX_VALUE // so the hold below cannot keep the peak once the kicks stop
            // fast, uneven drums are a peak by how much is hit, evenly spaced or not
            val drive = kicks.size + snares.size + (if (steady) 2 else 0)
            val need = (14 - energy / 10f).roundToInt() - (if (section == Section.PEAK) 2 else 0)
            val heavy = bass.sum() / bass.size >= (0.9f - 0.4f * energy / 100f) * bassRef
            return if (drive >= need && heavy) Section.PEAK else Section.GROOVE
        }
        // hardly any kick to go by: loudness
        if (section == Section.PEAK && now - peakAt >= 45_000) noPeakUntil = now + 10_000 // had its turn: stay out a while
        val peakOk = now >= noPeakUntil
        if (section == Section.PEAK && peakOk && short >= peakRef * 0.9f) return Section.PEAK
        if (peakOk && (!rising || jump) && short > median * 1.15f) return Section.PEAK
        return Section.GROOVE
    }

    private fun change(now: Long, drop: Boolean) {
        val move = patternOf(style)?.move
        // a new movement if there is one, else at least another pattern
        fun fresh(l: List<String>) = (l - style).let { rest -> rest.filter { n -> move == null || patternOf(n)?.move != move }.ifEmpty { rest } }
        val pats = fresh(patterns[section].orEmpty() - own)
        // never the same style twice running; no coin without patterns, so the sequence is then unchanged
        // a part with one style keeps it
        val pool = if (pats.isNotEmpty() && rnd.nextBoolean()) pats else fresh(suited.getValue(section)).ifEmpty { suited.getValue(section) }
        style = pool[rnd.nextInt(pool.size)]
        shown = section; since = now; sinceBeats = 0; waited = 0; fresh = false; sinceColour = 0; reverse = false; sinceFlip = 0; colourAt = now; filled = false; changes++; cut = drop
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
