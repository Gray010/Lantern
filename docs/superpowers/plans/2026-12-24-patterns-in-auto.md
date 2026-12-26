# Patterns in Auto (Lantern 4.4): design and plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Auto also picks the controller's patterns, matched to the sync colours, with a button to leave them out.

**Approved by Gray 2026-12-24** (design in chat; he added "give a button for including patterns").

## Design

- **Mix:** each time Auto changes, half the time it takes a pattern, if one fits. Never the same pick twice running. Timing, sections and drops stay as in 4.3.
- **Colour match:** every colour of a pattern must be within 35 degrees of hue of a sync colour (or album-art colour), so orange counts as red and yellow. White is always allowed beside another colour; all-white patterns only if the palette has a pale colour. 7-colour patterns only when the palette covers all six hues, as the default does.
- **Sections:** `PATTERN_SUITED`, so no strobes or jumps. No peak pattern fits: a running one. Nothing fits: a normal style.
- **Button:** "Include patterns" on the Music screen, shown only with Auto selected. On by default. Turned off, or when the colours change so that the playing pattern no longer fits, Auto leaves it on the next beat.
- **Beat and speed:** `PatternSync`, exactly as the Patterns style.
- **Limit:** a pattern cannot be crossfaded, so going in or out is a hard cut on a beat.

**Approaches:** (picked) `AutoDj` gets an optional second table and flips a coin; or patterns as entries in `PRESETS`, which would show them as styles everywhere; or a second `AutoDj` alternating with the first, which doubles the section logic.

## Global Constraints

- Built by a Sonnet subagent in the background. **Never run Gradle, tests or a build in the container.**
- Branch `claude/hopeful-rubin-6pn1sg`. Commit locally, do not push; the main session reviews and pushes once.
- No new files or dependencies. `Smart.kt`, `Patterns.kt`, `PatternSync.kt` have no Android imports. British spelling. Existing tests stay as they are.
- Never send command byte `0x87` or `0x24`.

## Review Focus

- **Silence:** Auto keeps changing style in a silent room. A pattern starting then must stay dark, and so must a style that follows a pattern. (`PatternSync` and `SyncEngine` both keep running while the other is on the strip.)
- **Leaving:** brightness and pattern speed go back to Gray's settings on every way out: next style, another mode, stop, stop within the light delay.
- **Drop burst:** never a white colour command while a pattern plays; it would end the pattern.
- **Button off:** Auto behaves exactly as in 4.3, including the random sequence in the tests.

---

### Task 1: Choosing (`Smart.kt`, `SmartTest.kt`, `PatternSyncTest.kt`)

- [ ] **Tests** (`SmartTest`; reuse `play`)

```kotlin
private val everyHue = listOf(rgbF(255, 0, 64), rgbF(255, 138, 0), rgbF(255, 230, 0), rgbF(61, 255, 106), rgbF(0, 240, 255), rgbF(58, 91, 255), rgbF(176, 0, 255), rgbF(255, 0, 168)) // the default sync palette
private fun colsOf(n: String) = PATTERNS.first { it.name == n }.cols

@Test fun patternsMatchThePalette() {
    val m = patternsFor(listOf(rgbF(255, 0, 0), rgbF(0, 0, 255)))
    assertTrue(m.values.flatten().all { n -> colsOf(n).all { it in "RBW" } && colsOf(n) != "W" })
    assertTrue(m.getValue(Section.GROOVE).isNotEmpty() && m.getValue(Section.CALM).isEmpty())
    assertTrue(m.getValue(Section.PEAK).isNotEmpty()) // no peak pattern fits, so running ones
    assertEquals(m.getValue(Section.BUILD), m.getValue(Section.PEAK))
}
@Test fun orangeIsRedAndYellow() =
    assertTrue("Red-yellow gradual" in patternsFor(listOf(rgbF(255, 128, 0))).getValue(Section.CALM))
@Test fun rainbowsNeedEveryHue() {
    assertEquals(9, patternsFor(everyHue).getValue(Section.PEAK).size)
    assertTrue(patternsFor(everyHue.take(4)).values.flatten().none { '7' in colsOf(it) })
}
@Test fun autoMixesPatternsAboutHalfTheTime() {
    val dj = AutoDj(Random(9)).also { it.patterns = patternsFor(everyHue) }
    val s = play(dj, 0, 600_000) { 0.3f }.map { it.second }
    val share = s.count { n -> PRESETS.none { it.name == n } } / s.size.toDouble()
    assertTrue("$share", share in 0.3..0.7)
    s.zipWithNext { a, b -> assertTrue(a != b) }
}
@Test fun aPatternThatNoLongerFitsIsLeftOnTheNextBeat() {
    val dj = AutoDj(Random(9)).also { it.patterns = patternsFor(everyHue) }
    var t = 0L
    while (PRESETS.any { it.name == dj.style } && t < 300_000) { play(dj, t, 500) { 0.3f }; t += 500 }
    assertTrue(PRESETS.none { it.name == dj.style })
    dj.patterns = emptyMap()
    play(dj, t, 550) { 0.3f }
    assertTrue(PRESETS.any { it.name == dj.style })
}
```

In `PatternSyncTest`:

```kotlin
@Test fun aPatternStartingAfterSilenceElsewhereStaysDark() { // Auto was on a normal style: no pattern wanted
    val p = PatternSync(); val silent = Audio(0f, 0f, 0f, 0f, false, 0f)
    for (i in 0..100) p.at(i * 50L, want = null, a = silent)
    assertEquals(1, p.at(5050, a = silent).bright)
}
```

- [ ] **`patternsFor`,** beside `PATTERN_SUITED`:

```kotlin
private val HUES = mapOf('R' to 0f, 'Y' to 60f, 'G' to 120f, 'C' to 180f, 'B' to 240f, 'P' to 300f)

// The patterns Auto may mix in: their colours are fixed, so each must be close to a palette colour (orange is red and yellow). White goes with anything.
fun patternsFor(pal: List<FloatArray>): Map<Section, List<String>> {
    val hsv = pal.map { rgbToHsv(packRgb(it)) }
    val have = HUES.filterValues { h -> hsv.any { c -> c[1] >= 0.4f && abs(c[0] - h).let { min(it, 360 - it) } <= 35f } }.keys
    val pale = hsv.any { it[1] < 0.4f }
    fun fits(p: Pattern) =
        if (p.cols.all { it == 'W' }) pale else p.cols.all { it == 'W' || it in have || (it == '7' && have.size == HUES.size) }
    val m = PATTERN_SUITED.mapValues { (_, names) -> names.filter { n -> fits(PATTERNS.first { it.name == n }) } }
    return m + (Section.PEAK to m.getValue(Section.PEAK).ifEmpty { m.getValue(Section.BUILD) })
}
```

- [ ] **`AutoDj`:** `var patterns: Map<Section, List<String>> = emptyMap()` (public set; "patterns Auto may mix in, by section").
  - In `change`: `val pats = patterns[section].orEmpty() - style`, then `val pool = if (pats.isNotEmpty() && rnd.nextBoolean()) pats else suited.getValue(section) - style`. The coin is tossed only when there are patterns, so existing seeds give the same sequence.
  - In `feed`: a change is also due when `style !in suited.getValue(shown) && style !in patterns[shown].orEmpty()`, still waiting for a beat (or 1 s without one).
- [ ] Commit `Let Auto choose patterns that match the colours`.

### Task 2: Playing (`Runner.kt`, `Store.kt`)

- [ ] **`Store`:** `var autoPatterns: Boolean`, pref `autoPatterns`, default `true`, beside `artPal`.
- [ ] **`Runner` state:**
  - `var autoPatterns by mutableStateOf(store.autoPatterns); private set`
  - `@Volatile private var autoPats: Map<Section, List<String>> = emptyMap()`, set at the end of `refreshPal()`: `if (autoPatterns) patternsFor(palRgb) else emptyMap()`. Call `refreshPal()` first thing in `init` (both properties must be declared above it).
  - `fun useAutoPatterns(on: Boolean) { store.autoPatterns = on; autoPatterns = on; refreshPal() }`. `reload()` re-reads `store.autoPatterns` before its `refreshPal()`.
- [ ] **`patterned` replaces `onPatterns()`** (delete it): `private var patterned = false // a sync pattern is on the strip; main thread only`.
  - True when `sendStep` sends a pattern; false in `leavePatterns()`, `begin()` and `stop()`.
  - `begin()` and `stop()` send the speed when `patterned`, before clearing it. `changeBright` skips its own send when `patterned`.
  - This also fixes the 4.3 bug: stopping within the light delay after leaving Patterns kept the sync's pattern speed.
- [ ] **Sync loop:**
  - Set `dj.patterns = autoPats` before `dj.feed`.
  - After both feeds: `val djPat = if (auto) PATTERNS.firstOrNull { it.name == dj.style } else null` and `val onPat = pat || djPat != null`. Move the white-burst line below them with `!onPat`; the "drop is a full-brightness hit" rule (`beat = true`) uses `onPat`.
  - `var wasPat = false` replaces the `PATTERN_STYLE` check on leaving: `if (wasPat && !onPat) post { leavePatterns() }`; when `onPat != wasPat`, `ps.reset(); posted = -1`. A style change still sets `posted = -1`. Patterns to Auto-with-a-pattern stays "on pattern", so nothing is reset.
  - `want` = `djPat.id` in Auto; the Patterns style is unchanged.
  - **Run both engines every frame,** so silence and fades carry over: `ps.frame(...)` always (with `want = null` when not `onPat`), its step used only when `onPat`; `engine.frame(...)` always, its colour used only when not `onPat`. While Auto is on a pattern, or in the Patterns style, the engine gets `PRESETS[0]`. Its `cut` is also true on the first frame after a pattern (`wasPat` before it is updated): nothing visible to crossfade from.
  - `nm`, the lamp colour, `quiet` and `sendStep`/`push` follow `onPat` instead of `pat`. `act` and `sec` stay on `pat`.
- [ ] Commit `Play patterns inside Auto`.

### Task 3: Button, docs, version (`MusicScreen.kt`, `README.md`, `build.gradle.kts`, `handoff-lantern-led.md`)

- [ ] **`MainPage`,** only when `auto`, after the album-art block (inside the same `else`):

```kotlin
if (auto) {
    Pill("Include patterns", runner.autoPatterns, { runner.useAutoPatterns(!runner.autoPatterns) }, Modifier.fillMaxWidth())
    T("Auto mixes in moving patterns that match your colours.", 12, Dim)
}
```

- [ ] `versionName` `4.4.$run`. README, Auto paragraph: the mix and the button. Fix the comment on `PATTERN_STYLE` if it no longer holds (Auto never picks that *style*, but does pick patterns).
- [ ] Handoff: decision row (design above, the button), work-state row for 4.4 ("built, CI not run yet, untested on the strip") replacing the "Colour-matched patterns in Auto" idea row, drop the known bug from the 4.3 row (fixed in 4.4), section 11 (next: CI, then strip checks below together with 4.3's; the item on designing patterns in Auto goes), section 7 "after 4.3" note.
- [ ] Commit `Add the Include patterns button, version 4.4`.

**Strip checks for Gray** (after 4.3's checks 0-7; style Auto, two or three songs):
1. Do patterns turn up about half the time, in colours like his?
2. Do the hard cuts look fine?
3. Button off while a pattern plays: gone on the next beat, and none after?
4. Pause the music during a pattern: does it fade to dark and stay dark for 30 s?
5. After a pattern: is the next style at normal brightness?
