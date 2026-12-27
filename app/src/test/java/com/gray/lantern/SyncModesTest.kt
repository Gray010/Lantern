package com.gray.lantern

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

class SyncModesTest {
    private val pal = listOf(rgbF(255, 0, 0), rgbF(0, 255, 0), rgbF(0, 0, 255))
    private val quiet = Audio(0f, 0f, 0f, 0f, false)
    private fun preset(n: String) = PRESETS.first { it.name == n }
    private val soft = Audio(0.3f, 0f, 0f, 0f, false, level = 0f) // sound, but at the bottom of the envelope

    @Test fun silenceFadesToDarkAfterTwoSeconds() {
        val m = SyncMode("t", From.PALETTE, Reacts.VOLUME, Motion.DRIFT, 50)
        val s = SyncState()
        fun run(frames: Int) = (1..frames).map { syncFrame(m, s, quiet, pal, 50, 1f) }.last()
        assertTrue(run(20).max() > 0f) // 1 s: still lit (drift keeps a floor)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f), run(40), 0f) // 3 s
        val back = syncFrame(m, s, Audio(0.3f, 0f, 0f, 0f, false), pal, 50, 1f)
        assertTrue(back.max() > 0f) // sound resumes at once
    }

    @Test fun beatAdvancesPaletteInStep() {
        val m = preset("Pulse")
        val s = SyncState()
        val loud = Audio(0.5f, 0f, 0f, 0f, false)
        val between = 0.65f + 0.35f * 0.4f * sqrt(0.5f) // level 0.5, bent by trim 2
        assertArrayEquals(scale(pal[0], between), syncFrame(m, s, loud, pal, 50, 2f), 0.1f)
        assertArrayEquals(pal[1], syncFrame(m, s, loud.copy(beat = true), pal, 50, 2f), 0.01f)
        val fading = 0.65f + 0.35f * (1f - 0.05f / 0.26f)
        assertArrayEquals(scale(pal[1], fading), syncFrame(m, s, loud, pal, 50, 2f), 0.1f) // no beat: stays, dimmer
    }

    @Test fun bassHeavySpectrumIsRed() {
        val s = SyncState()
        var c = FloatArray(3)
        repeat(20) { c = syncFrame(preset("Spectrum"), s, Audio(0.3f, 1f, 0.1f, 0.05f, false), pal, 50, 2f) }
        assertTrue(c[0] > c[1] && c[0] > c[2])
    }

    @Test fun autoGainFillsRangeForQuietAndLoudSources() {
        val quietSrc = AutoGain(); val loudSrc = AutoGain()
        var q = 0f; var l = 0f
        for (i in 0 until 50) { q = quietSrc.norm(0.05f, i * 23L); l = loudSrc.norm(0.5f, i * 23L) }
        assertEquals(1f, q, 0.01f) // peak follows the quiet source up
        assertEquals(1f, l, 0.01f)
        assertEquals(0.5f, quietSrc.norm(0.025f, 1200), 0.01f) // half the peak is half the range
    }

    @Test fun autoGainReleasesOverFiveSeconds() {
        val g = AutoGain()
        g.norm(0.5f, 0)
        val soon = g.norm(0.05f, 100)
        val later = g.norm(0.05f, 10_100)
        assertTrue(soon < 0.11f) // just after a loud peak the quiet sound is small
        assertTrue(later > 0.6f) // ten seconds later the peak has released
    }

    @Test fun autoGainFloorKeepsHissDown() = assertTrue(AutoGain().norm(0.002f, 0) < 0.11f)

    @Test fun trimIsPlusMinusTwelveDb() {
        assertEquals(1f, trimOf(50), 0.001f)
        assertEquals(3.98f, trimOf(100), 0.02f)
        assertEquals(0.25f, trimOf(0), 0.02f)
    }

    @Test fun flashPeaksAtOneAndDecaysToGlow() {
        val m = preset("Beat flash")
        val s = SyncState()
        val hit = syncFrame(m, s, Audio(0.5f, 0f, 0f, 0f, true), pal, 50, 1f)
        assertEquals(255f, hit.max(), 0.01f) // full on the beat
        var c = hit
        repeat(8) { c = syncFrame(m, s, Audio(0.5f, 0f, 0f, 0f, false), pal, 50, 1f) } // 400 ms
        assertEquals(0.5f * 255f, c.max(), 0.01f) // never below the 50% floor
    }

    @Test fun flashSpeedLengthensDecay() {
        fun after(speed: Int): Float {
            val s = SyncState()
            val m = SyncMode("t", From.PALETTE, Reacts.BEAT, Motion.FLASH, speed)
            syncFrame(m, s, Audio(0.5f, 0f, 0f, 0f, true), pal, 50, 1f)
            return (1..3).map { syncFrame(m, s, Audio(0.5f, 0f, 0f, 0f, false), pal, 50, 1f) }.last().max()
        }
        assertEquals(0.5f * 255f, after(0), 0.01f) // 150 ms is past the 120 ms decay: back to the floor
        assertTrue(after(100) > 150f) // 400 ms decay still lit
    }

    // Loud, compressed music: rms rises only ~10% on a kick, but the bass band jumps.
    @Test fun compressedKickIsABeat() {
        val rate = 44100; val an = Analyzer(rate); val buf = ShortArray(1024)
        var beats = 0; var t = 0
        for (blk in 0 until 172) { // ~4 s, kick every 500 ms
            val now = blk * 1024L * 1000 / rate
            val kick = now % 500 < 60
            for (i in buf.indices) {
                val x = (t + i).toDouble() / rate
                val v = 0.3 * Math.sin(2 * Math.PI * 1000 * x) + (if (kick) 0.15 else 0.02) * Math.sin(2 * Math.PI * 60 * x)
                buf[i] = (v * 32767).toInt().toShort()
            }
            t += buf.size
            if (an.feed(buf, buf.size, now).beat) beats++
        }
        assertTrue("beats=$beats", beats in 6..9)
    }

    // Decaying kick every 500 ms in silence (the Java onset detector alone, aubio cannot load on the JVM): about one beat per kick.
    @Test fun cleanKicksAreBeats() {
        val rate = 44100; val an = Analyzer(rate); val buf = ShortArray(1024)
        var beats = 0
        for (blk in 0 until 172) { // ~4 s
            val now = blk * 1024L * 1000 / rate
            for (i in buf.indices) {
                val ph = now % 500 / 1000.0 + i / rate.toDouble()
                val v = 0.8 * Math.exp(-ph * 30) * (Math.sin(2 * Math.PI * 100 * ph) + 0.5 * Math.sin(2 * Math.PI * 2000 * ph))
                buf[i] = Math.round(v * 32767).toInt().toShort()
            }
            if (an.feed(buf, buf.size, now).beat) beats++
        }
        assertTrue("beats=$beats", beats in 6..8)
    }

    // Onsets as in cleanKicksAreBeats, plus a tracker that "fires" on the chosen blocks.
    private fun beatsWith(conf: Float, fires: Set<Int>, low: Double = 0.0): Int {
        var blk = 0
        val tracker = object : BeatTracker {
            override fun feed(x: FloatArray) = blk in fires
            override fun bpm() = 0f
            override fun confidence() = conf
        }
        val rate = 44100; val an = Analyzer(rate, tracker); val buf = ShortArray(1024)
        var beats = 0
        while (blk < 172) { // ~4 s, kick every 500 ms
            val now = blk * 1024L * 1000 / rate
            for (i in buf.indices) {
                val ph = now % 500 / 1000.0 + i / rate.toDouble()
                val v = 0.8 * Math.exp(-ph * 30) * (low * Math.sin(2 * Math.PI * 100 * ph) + 0.5 * Math.sin(2 * Math.PI * 2000 * ph))
                buf[i] = Math.round(v * 32767).toInt().toShort()
            }
            if (an.feed(buf, buf.size, now).beat) beats++
            blk++
        }
        return beats
    }

    @Test fun lockedTrackerIgnoresOnsets() {
        // one tracker beat a second, on loud blocks; block 0 is inside the debounce, so three count
        assertEquals(3, beatsWith(0.2f, setOf(0, 44, 87, 130)))
    }

    @Test fun stalledOrUnlockedTrackerFallsBackToOnsets() {
        val stalled = beatsWith(0.2f, setOf(0)) // onsets return after 2 s
        assertTrue("$stalled", stalled in 3..5)
        val unlocked = beatsWith(0f, emptySet())
        assertTrue("$unlocked", unlocked in 6..8)
    }

    @Test fun aKickOverrulesTheTracker() { // tracker locked but off the beat
        val n = beatsWith(0.2f, setOf(10, 54, 97, 140), low = 1.0)
        assertTrue("$n", n in 6..8) // calculated: 7, all on the kick
    }

    // Made-up drums on 20 ms blocks: a 300 Hz bed so it is never silent, kicks at 86 Hz and snares at 1 kHz, three blocks each.
    // Returns the time of every beat and whether it was filled in.
    private fun played(bpm: Float, ms: Long, kick: (Long) -> Boolean, snare: (Long) -> Boolean = { false }): List<Pair<Long, Boolean>> {
        val tracker = object : BeatTracker {
            override fun feed(x: FloatArray) = false
            override fun bpm() = bpm
            override fun confidence() = 0f
        }
        val rate = 44100; val an = Analyzer(rate, tracker); val buf = ShortArray(1024)
        fun burst(t: Long, at: (Long) -> Boolean) = at(t) || (t >= 20 && at(t - 20)) || (t >= 40 && at(t - 40))
        val out = ArrayList<Pair<Long, Boolean>>()
        for (blk in 0 until (ms / 20).toInt()) {
            val now = blk * 20L
            val k = burst(now, kick); val s = burst(now, snare)
            for (i in buf.indices) {
                val x = (blk * 1024 + i).toDouble() / rate
                val v = 0.03 * sin(2 * PI * 300 * x) + (if (k) 0.5 * sin(2 * PI * 86.13 * x) else 0.0) + (if (s) 0.5 * sin(2 * PI * 1000 * x) else 0.0)
                buf[i] = (v * 32767).toInt().toShort()
            }
            val a = an.feed(buf, buf.size, now)
            if (a.beat) out.add(now to a.guess)
        }
        return out
    }

    @Test fun snaresCountAsBeats() {
        val beats = played(150f, 8000, { it % 800 == 0L }, { it % 800 == 400L })
        assertTrue("$beats", beats.size in 19..21) // 2.5 a second, not 1.25
        assertTrue("$beats", beats.none { it.second })
    }

    @Test fun aSnareJustBeforeAKickIsTheSameBeat() {
        val beats = played(150f, 8000, { it % 400 == 0L }, { it % 800 == 360L })
        assertTrue("$beats", beats.size in 19..21) // one per kick, no double step
    }

    @Test fun aSnareOffTheGridIsNoBeat() {
        val beats = played(150f, 8000, { it % 800 == 0L }, { it % 1600 == 600L })
        assertTrue("$beats", beats.none { it.first % 800 in 560L..700L })
    }

    @Test fun aMissingKickIsFilledIn() {
        val beats = played(150f, 8000, { it % 400 == 0L && it != 4000L })
        val filled = beats.filter { it.second }
        assertEquals("$beats", 1, filled.size)
        assertTrue("$beats", filled[0].first in 3940L..4060L)
        assertTrue("$beats", beats.any { it.first == 4400L && !it.second })
    }

    @Test fun atMostFourBeatsAreFilledInAfterTheKicksStop() {
        val beats = played(200f, 4700, { it % 300 == 0L && it < 3000 }) // ends while the kicks still own the flag
        assertEquals("$beats", 4, beats.count { it.second })
    }

    @Test fun noTempoNoFilledInBeats() {
        val beats = played(0f, 16_000, { it % 1600 == 0L }) // too slow for bpmOf()
        assertTrue("$beats", beats.isNotEmpty() && beats.none { it.second })
    }

    // 12 s of synthetic dance music, sampled exactly as the numbers in the plan were. Returns beat times and kick times in ms.
    private fun dance(bpm: Int, kick: Double = 1.0): Pair<List<Long>, List<Long>> {
        val rate = 44100; val an = Analyzer(rate); val buf = ShortArray(1024); val b = 60.0 / bpm
        val lead = intArrayOf(220, 277, 330, 440, 330, 277, 247, 330); val bass = intArrayOf(55, 55, 65, 49)
        fun env(t: Double, p: Double, off: Double, d: Double) = if (t < off) 0.0 else exp(-((t - off) % p) / d)
        var seed = 1L; var prev = 0.0; val beats = ArrayList<Long>(); val kicks = ArrayList<Long>()
        for (blk in 0 until 12 * rate / 1024) {
            for (i in buf.indices) {
                val t = (blk * 1024 + i).toDouble() / rate; val k = t % b
                seed = (seed * 1103515245 + 12345) and 0x7fffffff
                val noise = seed / 1073741824.0 - 1; val hiss = noise - prev; prev = noise
                val v = kick * sin(2 * PI * (50 * k + 6 * (1 - exp(-k / 0.03)))) * exp(-k / 0.13) +
                    hiss * (0.1 * env(t, b / 4, 0.0, 0.02) + 0.12 * env(t, b, b / 2, 0.06)) + 0.25 * noise * env(t, 2 * b, b, 0.07) +
                    0.35 * sign(sin(2 * PI * lead[(t / (b / 4)).toInt() % 8] * t)) * env(t, b / 4, 0.0, 0.08) +
                    0.35 * sign(sin(2 * PI * bass[(t / (b * 4)).toInt() % 4] * t)) * (1 - 0.8 * exp(-k / 0.12))
                buf[i] = (0.9 * tanh(2.2 * v) * 32767).toInt().toShort()
            }
            val now = (blk + 1) * 1024L * 1000 / rate
            val a = an.feed(buf, buf.size, now)
            if (a.beat) beats.add(now)
            if (a.kick) kicks.add(now)
        }
        return beats to kicks
    }

    @Test fun beatsLandOnTheKick() {
        for ((bpm, kick) in listOf(128 to 1.0, 140 to 1.0, 128 to 0.4)) {
            val p = 60_000.0 / bpm
            val beats = dance(bpm, kick).first.filter { it > 2000 }
            val on = beats.count { (it + 20) % p < 120 } / beats.size.toDouble()
            val wanted = generateSequence(ceil(2000 / p) * p) { it + p }.takeWhile { it < 11_800 }.toList()
            val covered = wanted.count { q -> beats.any { it >= q - 20 && it < q + 100 } } / wanted.size.toDouble()
            assertTrue("$bpm/$kick on=$on covered=$covered", on >= 0.8 && covered >= 0.8)
        }
    }

    @Test fun noKickKeepsTheOldBeats() {
        val (beats, kicks) = dance(128, 0.0)
        assertTrue("beats=${beats.size} kicks=${kicks.size}", beats.size >= 12 && kicks.size <= 3)
    }

    @Test fun swingFillsTheRangeOnCompressedMusic() {
        val sw = Swing()
        val out = (1..430).map { sw.norm(if (it / 11 % 2 == 0) 0.2f else 0.16f, it * 23L) }.drop(100) // level 0.8..1.0
        assertTrue("${out.minOrNull()}", out.minOrNull()!! < 0.1f)
        assertTrue("${out.maxOrNull()}", out.maxOrNull()!! > 0.9f)
    }

    @Test fun swingIsOneOnASteadyToneAndZeroInSilence() {
        val sw = Swing()
        var v = 0f
        for (i in 1..100) v = sw.norm(0.3f, i * 23L)
        assertEquals(1f, v, 0.01f)
        assertEquals(0f, sw.norm(0f, 2323), 0f)
        assertEquals(1f, sw.norm(0.3f, 2346), 0.01f) // the pause did not move the range
    }

    @Test fun pulseIsFullOnABeatAndFallsToTheLowPoint() {
        val m = preset("Pulse"); val s = SyncState()
        assertEquals(255f, syncFrame(m, s, soft.copy(beat = true), pal, 50, 1f).max(), 0.01f)
        var c = FloatArray(3)
        repeat(8) { c = syncFrame(m, s, soft, pal, 50, 1f) }
        assertEquals(0.65f * 255f, c.max(), 0.5f)
    }

    private fun steps(l: List<FloatArray>) = l.indices.map { colourStep(l[it], l[(it + 1) % l.size]) }

    @Test fun theDefaultPaletteIsReorderedSoEveryStepShows() {
        val def = listOf(
            rgbF(255, 0, 64), rgbF(255, 138, 0), rgbF(255, 230, 0), rgbF(61, 255, 106),
            rgbF(0, 240, 255), rgbF(58, 91, 255), rgbF(176, 0, 255), rgbF(255, 0, 168),
        )
        val out = beatPalette(def)
        assertEquals(def.map(::packRgb).sorted(), out.map(::packRgb).sorted())
        assertTrue("${steps(out)}", steps(out).all { it >= 0.25f })
    }

    @Test fun coloursTooCloseGetAPaleOrDimPartner() {
        val reds = beatPalette(listOf(rgbF(255, 0, 0), rgbF(255, 10, 0)))
        assertEquals(4, reds.size)
        assertTrue("${steps(reds)}", steps(reds).all { it >= 0.25f })
        val white = beatPalette(listOf(rgbF(255, 255, 255)))
        assertEquals(2, white.size)
        assertArrayEquals(rgbF(255, 255, 255), white[0], 0f)
        assertEquals(127.5f, white[1].max(), 0.5f)
    }

    @Test fun stylesSurviveStorageOldLinesIncluded() {
        val m = SyncMode("Mine", From.PALETTE, Reacts.BEAT, Motion.FLASH, 60, every = 2, dip = 0, parts = setOf(Section.CALM, Section.PEAK))
        assertEquals(m, decodeMode(m.encode()))
        assertEquals(m.copy(parts = emptySet()), decodeMode(m.copy(parts = emptySet()).encode()))
        assertEquals(SyncMode("Mine", From.PALETTE, Reacts.BEAT, Motion.FLASH, 60), decodeMode("Mine|PALETTE|BEAT|FLASH|60"))
    }

    @Test fun tuningKeepsABuiltInBuiltIn() {
        val mine = decodeMode(preset("Pulse").copy(dip = 0, parts = setOf(Section.CALM)).encode())
        val tuned = tunedPresets(listOf(mine))
        assertEquals(preset("Pulse").copy(dip = 0, parts = setOf(Section.CALM)), tuned.first { it.name == "Pulse" })
        assertEquals(listOf("Pulse", "Tempo wash", "Slow beat", "Harmony"), suitedOf(tuned).getValue(Section.CALM))
    }

    @Test fun everySecondBeatStepsTheColour() {
        val m = preset("Pulse").copy(every = 2); val s = SyncState()
        fun hit() = syncFrame(m, s, soft.copy(beat = true), pal, 50, 1f)
        for (i in listOf(1, 1, 2, 2, 0)) assertArrayEquals(pal[i], hit(), 0.01f)
    }

    @Test fun noDipIsFlat() {
        val s = SyncState(); var c = FloatArray(3)
        repeat(10) { c = syncFrame(preset("Pulse").copy(dip = 0), s, soft, pal, 50, 1f) }
        assertEquals(255f, c.max(), 0.01f)
    }

    @Test fun builtInOrder() = assertEquals(
        listOf("Auto", "Patterns", "Pulse", "Kick & snare", "Sparkle", "Tempo wash", "Ember", "Spectrum", "Beat flash", "Smooth flow", "Slow beat", "Harmony"),
        pickableModes(emptyList()).map { it.name },
    )

    @Test fun envelopeFloors() {
        for (m in PRESETS) {
            var c = FloatArray(3)
            repeat(40) { c = syncFrame(m, SyncState(), soft.copy(bass = 1f), pal, 50, 1f) }
            val floor = when (m.name) {
                "Beat flash" -> 0.5f; "Pulse", "Kick & snare", "Harmony" -> 0.65f; "Ember", "Tempo wash", "Smooth flow", "Slow beat" -> 0.55f; else -> 0.45f
            }
            assertEquals(m.name, floor * 255f, c.max(), 0.5f)
        }
    }

    @Test fun kickAndSnareShowPairsAndMoveOnEveryEightKicks() {
        val m = preset("Kick & snare"); val s = SyncState()
        fun f(a: Audio) = syncFrame(m, s, a, pal, 50, 1f)
        val loud = soft.copy(swing = 1f)
        assertArrayEquals(pal[1], f(loud.copy(snare = true)), 0.01f) // full on a hit
        assertArrayEquals(scale(pal[1], 0.65f + 0.35f * (1f - 0.05f / 0.26f)), f(loud), 0.1f) // held, dimmer
        assertArrayEquals(pal[0], f(loud.copy(kick = true, snare = true)), 0.01f)
        repeat(7) { assertArrayEquals(pal[0], f(loud.copy(kick = true)), 0.01f) } // kicks 2..8
        assertArrayEquals(pal[2], f(loud.copy(kick = true)), 0.01f) // 9th: second pair
        assertArrayEquals(pal[0], f(loud.copy(snare = true)), 0.01f) // which wraps round three colours
        assertArrayEquals(pal[0], syncFrame(m, SyncState(), loud.copy(snare = true), listOf(pal[0]), 50, 1f), 0.01f)
    }

    @Test fun sparkleGlintsOnHatsButNotTooOften() {
        val m = preset("Sparkle"); val s = SyncState()
        val loud = soft.copy(swing = 1f, hat = true)
        val glints = (1..40).count { syncFrame(m, s, loud, pal, 50, 1f)[1] > 100f } // 2 s of constant hats
        assertTrue("$glints", glints in 8..10) // 5 glints of 2 frames
        assertArrayEquals(pal[0], syncFrame(m, SyncState(), loud.copy(hat = false), pal, 50, 1f), 0.1f)
        val d = SyncState(); var c = FloatArray(3)
        repeat(160) { c = syncFrame(m, d, loud.copy(hat = false), pal, 50, 1f) } // 8 s: on to the next colour
        assertArrayEquals(pal[1], c, 1f)
    }

    @Test fun tempoWashStepsOneColourPerFourBeats() {
        fun after(bpm: Float, seconds: Int): FloatArray {
            val s = SyncState(); var c = FloatArray(3)
            repeat(seconds * 20) { c = syncFrame(preset("Tempo wash"), s, soft.copy(swing = 1f, bpm = bpm), pal, 50, 1f) }
            return c
        }
        assertArrayEquals(pal[1], after(120f, 2), 1f)
        assertArrayEquals(cyc(pal, 2 * 90f / 240f), after(0f, 2), 1f) // unknown BPM: 90
    }

    @Test fun slowBeatChangesColourEveryFourBeats() {
        val s = SyncState()
        fun f(beat: Boolean) = syncFrame(preset("Slow beat"), s, soft.copy(beat = beat), pal, 50, 1f)
        repeat(3) { f(true); repeat(9) { f(false) } }
        assertArrayEquals(scale(pal[0], 0.55f), f(false), 0.5f) // three beats: the same colour
        f(true)
        var c = FloatArray(3)
        repeat(12) { c = f(false) }
        assertArrayEquals(scale(pal[1], 0.55f), c, 0.5f)
    }

    @Test fun emberStaysWarmAndRisesWithVolume() {
        fun run(level: Float): FloatArray {
            val s = SyncState(); var c = FloatArray(3)
            repeat(100) { c = syncFrame(preset("Ember"), s, soft.copy(swing = level), pal, 50, 1f) }
            return c
        }
        val low = run(0.1f); val high = run(1f)
        assertTrue(high[0] > low[0] && high[1] > low[1])
        assertTrue(high[2] < high[1] && high[1] < high[0])
    }

    private fun heard(chord: Int, tone: Float? = null, beat: Boolean = false) = soft.copy(beat = beat, chord = chord, tone = tone)

    // [frames] of 50 ms, then the colour with the beat envelope taken off (full on a last beat).
    private fun harmony(s: SyncState, a: Audio, frames: Int = 40, amount: Int = 50): FloatArray {
        val m = preset("Harmony").copy(speed = amount, dip = 0)
        return (1..frames).map { syncFrame(m, s, a, pal, 50, 1f) }.last()
    }

    @Test fun harmonyGivesEachChordItsColour() {
        val s = SyncState()
        assertArrayEquals(pal[0], harmony(s, heard(-1)), 0.1f)
        assertArrayEquals(pal[1], harmony(s, heard(1, beat = true)), 0.1f)
        assertArrayEquals(pal[2], harmony(s, heard(2, beat = true)), 0.1f)
        assertArrayEquals(pal[1], harmony(s, heard(1, beat = true)), 0.1f)
        assertArrayEquals(mix(pal[0], rgbF(255, 255, 255), 0.45f), harmony(s, heard(3, beat = true)), 0.1f)
    }

    @Test fun harmonyChangesOnTheBeatOrAfterAWhile() {
        val s = SyncState()
        harmony(s, heard(0))
        assertArrayEquals(pal[0], harmony(s, heard(1), 10), 0.1f) // 0.5 s: still waiting
        assertTrue(harmony(s, heard(1), 4)[1] > 100f) // past 0.6 s
        assertTrue(harmony(s, heard(2, beat = true), 1)[2] > 50f) // a beat: at once
    }

    @Test fun harmonyShadesWithTheMelody() {
        fun run(tone: Float, amount: Int = 100) = harmony(SyncState(), heard(0, tone), amount = amount)
        assertArrayEquals(pal[0], run(1f, amount = 0), 0.1f) // chords only
        val high = run(1f); val low = run(0f)
        assertTrue(high[1] > 100f && high[2] > 100f) // paler
        assertTrue(low[0] < 200f) // deeper
        val s = SyncState()
        harmony(s, heard(0, 1f), amount = 100)
        assertArrayEquals(pal[0], harmony(s, heard(0), 200, 100), 1f) // no lead: back to the plain colour
    }

    @Test fun harmonyKeepsItsColoursWhenTheEngineRotates() {
        val c = SyncEngine().frame(preset("Harmony"), heard(1, beat = true), pal, 2, 50, 1f, false)
        assertArrayEquals(pal[1], c, 0.1f)
    }

    @Test fun modeChangeCrossfadesAndADropCuts() {
        val a = SyncMode("a", From.PALETTE, Reacts.BEAT, Motion.STEP, 50)
        val b = a.copy(name = "b")
        val loud = soft.copy(swing = 1f)
        val e = SyncEngine()
        e.frame(a, loud, pal, 0, 50, 1f, false)
        val env = 0.65f + 0.35f * 0.4f // loud, between beats
        val mid = e.frame(b, loud, pal, 1, 550, 1f, false) // half of 1.1 s
        assertArrayEquals(scale(mix(pal[0], pal[1], 0.5f), env), mid, 1f)
        assertArrayEquals(scale(pal[1], env), e.frame(b, loud, pal, 1, 600, 1f, false), 0.01f)
        assertArrayEquals(scale(pal[2], env), e.frame(a, loud, pal, 2, 50, 1f, true), 0.01f)
    }

    @Test fun savedStylesWithNewBuiltInNamesAreRenamed() {
        val mine = SyncMode("Sparkle", From.PALETTE, Reacts.BEAT, Motion.FLASH, 60)
        val (list, sel) = unclash(listOf(mine), "Sparkle")
        assertEquals("Sparkle (mine)", list[0].name)
        assertEquals("Sparkle (mine)", sel)
        assertEquals("Ember", unclash(listOf(mine), "Ember").second)
    }

    @Test fun savedStyleCalledPatternsIsRenamed() {
        val mine = SyncMode("Patterns", From.PALETTE, Reacts.BEAT, Motion.FLASH, 60)
        val (list, sel) = unclash(listOf(mine), "Patterns")
        assertEquals("Patterns (mine)", list[0].name)
        assertEquals("Patterns (mine)", sel)
    }

    @Test fun bandOnsetsTellKickFromHat() {
        fun hits(freq: Double): Pair<Int, Int> {
            val rate = 44100; val an = Analyzer(rate); val buf = ShortArray(1024)
            var kicks = 0; var hats = 0
            for (blk in 0 until 172) {
                val on = blk * 1024L * 1000 / rate % 500 < 60
                for (i in buf.indices) buf[i] = (if (on) 0.5 * Math.sin(2 * Math.PI * freq * (blk * 1024 + i) / rate) * 32767 else 0.0).toInt().toShort()
                val a = an.feed(buf, buf.size, blk * 1024L * 1000 / rate)
                if (a.kick) kicks++
                if (a.hat) hats++
            }
            return kicks to hats
        }
        val low = hits(60.0); val high = hits(8000.0)
        assertTrue("$low $high", low.first in 6..9 && low.second == 0)
        assertTrue("$low $high", high.second in 6..9 && high.first == 0)
    }

    @Test fun engineReportsSilence() {
        val e = SyncEngine()
        val pal = listOf(rgbF(255, 0, 0), rgbF(0, 0, 255))
        repeat(20) { e.frame(PRESETS[0], Audio(0f, 0f, 0f, 0f, false), pal, 0, 50, 1f, true) }
        assertEquals(1f, e.quiet, 0.01f)
    }
}
