# Music Patterns Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Patterns style in Music that plays the controller's patterns to the song.

**Architecture:** A pure class, `PatternSync`, turns each audio frame into "send this pattern / brightness / speed, or nothing". `AutoDj` picks the patterns from a second table. The existing sync loop in `Runner` runs it when the Patterns style is selected.

**Tech Stack:** Kotlin 2.1.0, Jetpack Compose, JUnit 4. No new dependency.

**Spec:** `docs/superpowers/specs/2026-12-23-music-patterns-design.md`

## Global Constraints

- Built by a Sonnet subagent, in the background, only after Gray says go.
- **Never run Gradle, tests or a build in the container.** Write the test, then the code; GitHub Actions runs them.
- Commit each task locally and **push once, at the end**: every push that passes CI publishes a "latest" release.
- Branch `claude/gifted-knuth-9z2syv`. No pull request.
- Nothing may be sent for 400 ms after a pattern command.
- `PatternSync.kt` has no Android imports.
- Existing shared UI components only; British spelling.

## Before starting

**Blocked.** The first memory check came back "still dim"; the deciding test in the spec is pending. Bright: build as written. Dim: remove the beat pulse from the spec and this plan first.

## Review Focus

- **Switching from Patterns to Pulse mid-song when the colour equals the last one sent:** the colour is sent anyway and the pattern ends. (Task 2, `last = -1` and `posted = -1`; device check)
- **Bluetooth drops and returns mid-song:** the pattern comes back, not a static colour. (Task 1 test on `reset`)
- **Tapping a pattern in Effects during Patterns sync:** nothing is queued after the pattern. (Task 2, `sendSaved` order; device check)
- **A saved custom style already named "Patterns":** it is renamed "Patterns (mine)" and still works. (Task 1 test on `unclash`)
- **User brightness very low (1%):** never 0, never above the setting. (Task 1 test)

---

### Task 1: Pattern choice and timing

**Files:**
- Create: `app/src/main/java/com/gray/lantern/PatternSync.kt`
- Modify: `Smart.kt` (`AutoDj`), `SyncModes.kt` (same folder)
- Test: create `PatternSyncTest.kt`; modify `SyncModesTest.kt`

**Interfaces — produces:**
- `val PATTERN_STYLE: SyncMode` in `SyncModes.kt`, name `"Patterns"`, `builtin = true`, other fields as Beat flash. `pickableModes` = Auto, Patterns, then `allSyncModes`. It is **not** in `PRESETS`: Auto must never pick it.
- `class AutoDj(rnd: Random = Random.Default, private val suited: Map<Section, List<String>> = SUITED)`. The fallback pool becomes `suited.values.flatten().distinct()`, which for `SUITED` is the same eight styles.
- `val PATTERN_SUITED: Map<Section, List<String>>`: pattern names. Calm = groups Water and Fades; groove = Flow and Tails; build = Running; peak = names ending in ` race`, ` flush` or ` wave`.
- `class Step(val pattern: Int?, val bright: Int?, val speed: Int?, val env: Float)`: null means send nothing.
- `class PatternSync { val quiet: Float; fun frame(now: Long, want: Int?, a: Audio, section: Section, climb: Float?, user: Int, dtMs: Long, trim: Float): Step; fun reset() }`

- [ ] **Step 1: Write the tests.** `soft = Audio(0.2f, 0f, 0f, 0f, false, 0f)`.

```kotlin
class PatternSyncTest {
    private val soft = Audio(0.2f, 0f, 0f, 0f, false, 0f)
    private fun PatternSync.at(now: Long, want: Int? = 0x27, a: Audio = soft, s: Section = Section.GROOVE, climb: Float? = null, user: Int = 80) =
        frame(now, want, a, s, climb, user, 50, 1f)

    @Test fun picksOnlyRealAndGentlePatterns() {
        val names = PATTERN_SUITED.values.flatten()
        assertEquals(Section.entries.toSet(), PATTERN_SUITED.keys)
        assertTrue(PATTERN_SUITED.values.all { it.size >= 3 })
        assertTrue(names.all { n -> PATTERNS.any { it.name == n } })
        assertTrue(names.none { "strobe" in it || "jump" in it || "marquee" in it })
        assertEquals(9, PATTERN_SUITED.getValue(Section.PEAK).size)
    }
    @Test fun nothingFollowsAPatternFor400Ms() {
        val p = PatternSync()
        val first = p.at(1000)
        assertEquals(0x27, first.pattern); assertEquals(80, first.bright); assertNull(first.speed)
        for (t in 1050L..1350L step 50) { val s = p.at(t, a = soft.copy(beat = true)); assertNull(s.pattern); assertNull(s.bright); assertNull(s.speed) }
        assertNotNull(p.at(1400).speed)
    }
    @Test fun noPatternYetSendsNothing() { val s = PatternSync().at(1000, want = null); assertNull(s.pattern); assertNull(s.bright); assertNull(s.speed) }
    @Test fun beatHitsYourSettingThenEases() {
        val p = PatternSync(); p.at(0)
        repeat(20) { p.at(500L + it * 50) } // settled at half
        assertEquals(80, p.at(1600, a = soft.copy(beat = true)).bright)
        var low = 80
        for (t in 1650L..2200L step 50) p.at(t).bright?.let { low = it }
        assertEquals(40, low)
    }
    @Test fun brightnessStaysBetween1AndYourSetting() {
        for (user in listOf(1, 50, 100)) {
            val p = PatternSync()
            for (i in 0..200) p.at(i * 50L, a = Audio(if (i < 100) 0.5f else 0f, 0f, 0f, 0f, i % 10 == 0, 1f), user = user).bright?.let { assertTrue("$it", it in 1..user) }
        }
    }
    @Test fun silenceFadesToOnePercent() {
        val p = PatternSync(); var b = 0
        for (i in 0..100) p.at(i * 50L, a = Audio(0f, 0f, 0f, 0f, false, 0f)).bright?.let { b = it }
        assertEquals(1, b)
    }
    @Test fun speedFollowsTheSong() {
        fun speed(s: Section, bpm: Float = 0f, climb: Float? = null): Int { val p = PatternSync(); p.at(0, s = s); return p.at(2000, a = soft.copy(bpm = bpm), s = s, climb = climb).speed!! }
        assertEquals(25, speed(Section.CALM)); assertEquals(50, speed(Section.GROOVE)); assertEquals(90, speed(Section.PEAK))
        assertEquals(30, speed(Section.GROOVE, 70f)); assertEquals(70, speed(Section.GROOVE, 180f)); assertEquals(70, speed(Section.GROOVE, 220f))
        assertEquals(40, speed(Section.BUILD, climb = 0f)); assertEquals(90, speed(Section.BUILD, climb = 1f))
    }
    @Test fun speedChangesAtMostOnceASecond() {
        val p = PatternSync(); p.at(0, s = Section.BUILD, climb = 0f)
        val sent = (0..160).count { p.at(500L + it * 50, s = Section.BUILD, climb = it / 160f).speed != null } // 8 s
        assertTrue("$sent", sent in 5..9)
    }
    @Test fun resetSendsThePatternAgain() { val p = PatternSync(); p.at(0); p.reset(); assertEquals(0x27, p.at(5000).pattern) }
    @Test fun djPlaysPatterns() {
        val dj = AutoDj(Random(1), PATTERN_SUITED)
        for (t in 0L..30_000L step 50) dj.feed(t, 0.3f, t % 500 == 0L, false)
        assertTrue(dj.changes >= 2); assertTrue(dj.style in PATTERN_SUITED.getValue(dj.section))
    }
}
```

In `SyncModesTest`: `builtInOrder` gains `"Patterns"` after `"Auto"`. Add a test that `unclash` renames a custom style called `Patterns` to `Patterns (mine)`, and moves a selection pointing at it.

- [ ] **Step 2: Write the code.** `frame` works in this order:
  1. Update `quiet`, the silence gain and `flash`. Silence as in `syncFrame`: rms below `QUIET` (make it `internal`), 2 s, then a 0.5 s fade. `flash`: 1 on `a.beat`, otherwise linear to 0 over 400 ms. `env = (0.5 + 0.5 * max(flash, 0.6 * level)) * gain`, with level = `a.level * trim`, capped at 1.
  2. `want` null: send nothing.
  3. `want` differs from the last pattern sent: return that pattern, `bright = user`, `speed = null`, and hold for 400 ms.
  4. During the hold: send nothing.
  5. Otherwise brightness = `user * env` rounded, 1..user, only if it differs from the last sent; speed by the spec's table, rounded to 5, only if it differs and the last speed is at least 1 s old. A pattern change does not reset the last speed.

- [ ] **Step 3: Commit** `Add the pattern picker and timing for music sync`

---

### Task 2: Run it in the sync loop

**Files:** Modify `Runner.kt`, `Store.kt`, `Ble.kt`

**Interfaces**
- Consumes: everything Task 1 produces; `findPattern`, `patternStripes`.
- Produces: `Runner.lock: Int?` (Compose state, private set), `Runner.lockPattern(id: Int?)`, `Store.syncPattern: Int` (prefs key `syncPattern`, -1 = Lantern picks). `autoName` holds the playing pattern's name for this style too.

- [ ] **Step 1: State.** `lock` starts from the store if `findPattern` knows the number, and `reload()` re-reads it. `lockPattern` updates both and ignores unknown numbers.

- [ ] **Step 2: Loop in `startSync`.** `val pat = syncMode.name == PATTERN_STYLE.name`.
  - A second `AutoDj(suited = PATTERN_SUITED)`, fed only when `pat`; the existing one only when `auto`. `sec` and `climb` come from the active one.
  - When `pat`, a drop also sets `beat`, and the white burst is skipped.
  - `want` = `lock`, else the id of the pattern named `dj.style`, else null while `dj.changes == 0`.
  - Frame colour, for the on-screen lamp and live stats only = the pattern's first preview colour scaled by `env`. While `want` is null, use the current `light`.
  - `nm` is the pattern's name; `lt.frame` gets `PatternSync.quiet`.
  - Post to main when the step sends anything or today's condition holds. Inside the same `running == MIC` check: set `light` to the frame colour and send `"b"`, then the pattern under `"c"`, then `"sp"`. Set `last = -1` whenever a pattern is sent. Don't call `push` for this style.
  - The style changed since the previous frame: call `reset()`, set `posted = -1`. When leaving Patterns, also post a small `leavePatterns()`: `last = -1`, send `"sp"` with `store.fspeed`, `"b"` with `store.bright`.

- [ ] **Step 3: Reconnect.** A `@Volatile` flag set in `onConnected`'s running branch; the loop sees it, clears it and calls `reset()`.

- [ ] **Step 4: Stop.** In `stop()`, if sync was running with this style, send `"sp"` with `store.fspeed` **before** `sendSaved()`. `sendSaved()` now sends brightness before the colour too, with a one-line comment: whatever replaces the colour under `"c"` must be last, or a pattern may not start.

- [ ] **Step 5: Log.** `Ble.finish` skips successful `"b"` and `"sp"` writes while `wantFast` is on, for the same reason it skips `"c"`.

- [ ] **Step 6: Commit** `Drive controller patterns from the music`

---

### Task 3: Screen

**Files:** Modify `PatternsPage.kt`, `MusicScreen.kt`, `Parts.kt`, `GlowScreen.kt`

**Interfaces — produces:** `@Composable fun PatternPicker(current: Int?, pick: (Int) -> Unit)`: the group pills, direction switch and tile grid moved out of `PatternsPage`, behaving the same.

- [ ] **Step 1:** Extract `PatternPicker`; `PatternsPage` uses it with `runner.pattern` and `runner::playPattern`.
- [ ] **Step 2: Music main page.** With Patterns selected, show the spec's Pattern block instead of the colour dots, album art and photo controls. Segmented: `Lantern picks` → `lockPattern(null)`; `Locked` → the pattern named `runner.autoName`, else 0x27. Text under it: `Changes with the song`, or the locked name. `Choose` → `go("patterns")`.
- [ ] **Step 3: Choose page.** `MusicScreen` routes `"patterns"` to a page with `PageHead("Choose a pattern", back)`, `T("Tap one to lock it. Previews show the colours, not the movement.", 12, Dim)` and `PatternPicker(runner.lock) { runner.lockPattern(it) }`.
- [ ] **Step 4: Labels.**
  - Blurb: `Multi-colour, moves with the song`.
  - Subtitle while running: `Picked for the ${section label}`, or `Locked pattern`.
  - `nowName` and the Styles page's "Now playing" line cover both Auto and Patterns. Glow subtitle: `Patterns, <section>`.
  - `styleStripes(PATTERN_STYLE)`: the preview stripes of 0x27, 0x93 and 0x4D joined.
- [ ] **Step 5: Commit** `Add the Patterns style to the Music screen`

---

### Task 4: Docs and ship

**Files:** Modify `app/build.gradle.kts`, `README.md`, `handoff-lantern-led.md`

- [ ] **Step 1:** `versionName` `4.2.$run`. README: a Patterns row in the style table and one sentence on locking. Handoff: sections 6, 9, 10 and 11.
- [ ] **Step 2:** Read the whole diff against the spec: imports, every use of `AUTO.name`, every `send` that could land within 400 ms of a pattern.
- [ ] **Step 3: Commit** `Update docs, version 4.2`, push once. CI must pass; on failure fix and push again, never skip a test.
- [ ] **Step 4: Gray checks on the strip**
  1. Every pattern change starts moving; none gets stuck.
  2. The beat pulse looks smooth, not flickery, and the strip isn't too dim.
  3. Fast parts move faster than calm ones.
  4. A drop gives a bright hit and a new pattern.
  5. Lock while playing, choose another, go back to Lantern picks.
  6. Switch Patterns → Pulse → Patterns mid-song.
  7. Stop: your colour and brightness return. A pattern from Effects still runs at your speed.
  8. Bluetooth off and on mid-song: the pattern returns.
  9. Pause the music: the strip fades down, then returns with the sound.
  10. Auto and Pulse work as before.
