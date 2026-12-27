# Lantern 4.5.4 Implementation Plan: the Harmony style

> **For agentic workers:** one Sonnet subagent builds all tasks in order, one commit per task, **no push**. The main session reviews and pushes.

**Goal:** a style that follows the notes. The chord picks the colour, the melody shades it, the beat gives the dip.

**Why:** Gray, 2026-12-27: "It doesnt detect melodic change in notes", then "1 2 in harmony" (chord changes and lead melody working together), then "Build it I will test".

**Approaches:** (a) chord = colour, melody = shade: **chosen**. (b) Colour from the melody alone: flickers and the lead is often unclear. (c) A machine-learning transcriber: too big an app and battery cost.

**Architecture:** new pure file `Harmony.kt` listens all the time and returns the chord and the melody height. `Analyzer` owns one and puts the result in `Audio`. The look lives in `syncFrame` as a built-in style. `Novelty` and `BarClock` keep using the existing `chroma` and do not change.

## Global Constraints
- **Never run Gradle, tests or a build in the container.** Trace tests by hand; re-read for compile errors.
- No new dependency, no new command bytes, no Android import in pure files. Nothing is saved about a song.
- Existing style: short code, one-line why-comments, plain English UI, existing components.
- Change old expected values only where this plan changes behaviour. Never delete, skip or loosen a test to get green.
- Old saved styles, tuned styles, scenes and backups must still load: no new stored field.

## Not in 4.5.4
Harmony inside patterns (their colours are fixed), faster style switching in Auto, sending beats at once, showing chord names.

---

### Task 1: `Harmony.kt` hears chords and the lead note
**Interface:** `class Harmony(rate: Int) { val chord: Int; val tone: Float?; fun feed(b: ShortArray, n: Int, rms: Float) }`
- [ ] Average each 4 samples into one (at 44.1 kHz this puts a null at 11025 Hz, so little folds down) and keep the latest 4096 (371 ms). Carry leftover samples when `n` is not a multiple of 4. Take a reading every 1024 kept samples (about 93 ms), once the buffer is full.
- [ ] Note strength: Goertzel with a Hann window, exact frequencies (`Double`, not rounded). Precompute windows and coefficients. Chord notes C3..B5 over all 4096; lead notes C4..B6 over the latest 2048.
- [ ] Chord: fold into 12 pitch classes, score the 24 major and minor triads by cosine likeness (`(a + b + c) / (sqrt(3) * norm)`; flat noise gives 0.5). A reading counts at 0.68 or more, and only replaces the current chord if it beats the current chord's score by 0.03. The same new chord in 3 readings running is accepted.
- [ ] `chord` is not the chord's name but its order of first appearance (0, 1, 2...), -1 before the first one. It keeps its last value when nothing is clear. A returning chord gets its old number.
- [ ] Lead: for the 24 notes C4..B5, strength plus half the strength one octave up. The strongest is a clear lead if it is at least 1.3 times the strongest other note that is not its octave, and the same (within 1 semitone) in 2 readings running. `tone` is where it sits, 0..1, between the recent lowest and highest lead notes; those bounds jump out at once and close in over about 10 s; a span under 7 semitones is widened around its middle to 7. `tone` is null with no clear lead.
- [ ] `rms < QUIET`: `tone` null, no readings; after 2 s of it forget chords, bounds and buffer (a new song).
- [ ] The thresholds are named constants with a "tune on real music" comment.
- [ ] `HarmonyTest.kt` with sine mixes at 44100 in 1024 blocks: C, Am, F, G for 2 s each, twice, gives 0,1,2,3,0,1,2,3 at the end of each; seeded white noise never sets a chord; a loud lead over a quiet chord rising from C4 to C5 gives a rising non-null `tone`; an equal-strength triad gives null `tone`; 3 s of silence starts numbering again; odd block sizes work.

### Task 2: the Harmony style
- [ ] `Audio` gains `chord: Int = -1` and `tone: Float? = null`; `Analyzer.feed` feeds its `Harmony` every block (short reads too) and fills them.
- [ ] `PRESETS` gains, last: `SyncMode("Harmony", From.PALETTE, Reacts.BEAT, Motion.STEP, 50, true, parts = setOf(Section.CALM, Section.GROOVE))`. For this style `speed` is the **Melody amount**; the beat fade uses 50 whatever it is.
- [ ] Colour: chord k uses `pal[k % size]`; every second time round the palette it is mixed 0.45 with white, so chord 4 of a loop differs from chord 1 on a 3-colour palette. A new chord shows on the next beat, or after 0.6 s without one, eased over 0.15 s. No chord yet: `pal[0]`.
- [ ] Shade: ease `tone` over 0.15 s, and a lead weight to 1 with a tone and to 0 without, over 0.5 s. `d = (tone - 0.5) * 2 * weight * speed / 100`. Hue shifts by `30 * d` degrees (wraps); above 0 mix `0.6 * d` with white; below 0 scale by `1 + 0.3 * d`. With `d == 0` the colour is returned unchanged.
- [ ] Brightness: `onBeat()`, with `s.flash = 1` on a beat.
- [ ] `SyncEngine` never rotates the palette for Harmony, so a chord keeps its colour when Auto comes back to it.
- [ ] `fakeAudio` gets a chord every 2 s (4 in a loop) and a moving tone, so previews and stripes show the style. Check every `styleStripes` / preview path in `Parts.kt` handles it.
- [ ] Tests: same chord same colour; the change waits for the beat, and comes after 0.6 s without one; amount 0 gives the plain chord colour; high is lighter than low; no lead fades back to the plain colour; engine offset ignored. Update `builtInOrder`, `envelopeFloors` (0.65) and the CALM list in `tuningKeepsABuiltInBuiltIn`. `suitedOf(PRESETS)` grows, so trace every seeded-random test in `SmartTest.kt`.

### Task 3: screen, notes, version
- [ ] Blurb: "Colour follows the chords and melody". Tune page: the speed slider reads "Melody amount" for Harmony, with a small line "0 = chords only". Hide "Change colour every" for it.
- [ ] README style table row; `CHANGELOG.md` `### 4.5.4` at the top of `## 4.5`; `versionName` 4.5.4.
