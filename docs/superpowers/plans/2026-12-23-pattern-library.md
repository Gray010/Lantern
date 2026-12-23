# Pattern Library Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Browse and play the controller's 213 built-in patterns by name from the Effects tab.

**Architecture:** A pure Kotlin table (`Patterns.kt`) holds the patterns. `Runner` gains a persisted `pattern` beside `running`; `sendSaved()` resends it. A Patterns sub-page uses the same `page` / `go` / `back` navigation as Music and Settings.

**Tech Stack:** Kotlin 2.1.0, Jetpack Compose (BOM 2026.06.01), JUnit 4. No new dependency.

**Spec:** `docs/superpowers/specs/2026-12-23-pattern-library-design.md`

## Global Constraints

- Built by a Sonnet subagent, in the background, only after Gray says go.
- **Never run Gradle, tests or a build in the container.** GitHub Actions does it. So there is no local red/green step: write the test, then the code.
- **Commit each task locally and push once, at the end.** Every push that passes CI publishes a new "latest" release, so a half-built app must not be pushed.
- Branch: `claude/gifted-knuth-9z2syv`. No pull request.
- Never send `Cmd.speed` from code that also sends a pattern; only the slider sends it.
- Spacing 4/8/12/16/24, margin 20 dp, existing shared components only.
- UI copy in British spelling ("colour").

## Before starting

The spec's colour check must have a result. If it is "rotated", Task 1 uses the rotated `COLOURS` map given there. If it is still pending, stop.

## Review Focus

- **App killed and reopened while a pattern plays:** the pattern comes back, not the saved colour. (Task 2, persisted; device check)
- **Tapping quickly between a colour and a pattern:** the last tap wins. Colour and pattern share queue key `"c"`. (Task 2, `QueueTest`)
- **Scene or stored value with an unknown pattern number** (edited backup): shows the scene's colour, no crash. (Task 1 tests)
- **Direction flipped while a one-way pattern plays** (e.g. Red strobe): nothing is resent. (Task 1 test on `inDirection`)
- **Pattern tapped while music sync runs:** sync stops and no late sync colour replaces the pattern. Already safe: sync posts to the main thread and checks `running`. (device check)

---

### Task 1: Pattern table

**Files:**
- Create: `app/src/main/java/com/gray/lantern/Patterns.kt` (no Android imports)
- Test: `app/src/test/java/com/gray/lantern/PatternsTest.kt`, `CmdTest.kt`

**Interfaces — produces:**
- `class Pattern(val id: Int, val back: Int?, val name: String, val group: String, val cols: String)`
- `val PATTERNS: List<Pattern>`, `val PATTERN_GROUPS: List<String>`
- `fun findPattern(id: Int): Pattern?` matches `id` or `back`
- `fun Pattern.inDirection(reverse: Boolean): Int` = `if (reverse) back ?: id else id`
- `fun scenePattern(mode: String): Int?` turns `"pattern:39"` into 39; null for anything else or an unknown number
- `fun patternStripes(p: Pattern): List<FloatArray>`

- [ ] **Step 1: Write the tests**

```kotlin
class PatternsTest {
    @Test fun everyNumberOnce() {
        assertEquals(117, PATTERNS.size)
        assertEquals((0..0xD4).toList(), PATTERNS.flatMap { listOfNotNull(it.id, it.back) }.sorted())
    }
    @Test fun namesAreUnique() = assertEquals(117, PATTERNS.map { it.name }.toSet().size)
    @Test fun groupsMatch() = assertEquals(PATTERN_GROUPS.toSet(), PATTERNS.map { it.group }.toSet())
    @Test fun knownNumbers() {
        assertEquals("7-colour water", findPattern(0x27)!!.name)
        assertEquals(0x27, findPattern(0x28)!!.id)
        assertEquals("White water", findPattern(0x38)!!.name)
        assertEquals("7-colour energy", findPattern(0xD4)!!.name)
    }
    @Test fun relaxingGroupsHaveNoStrobes() =
        assertTrue(PATTERNS.filter { "strobe" in it.name || "jump" in it.name }.all { it.group == "More" })
    @Test fun direction() {
        assertEquals(0x28, findPattern(0x27)!!.inDirection(true))
        assertEquals(0xC4, findPattern(0xC4)!!.inDirection(true)) // one-way
    }
    @Test fun sceneText() {
        assertEquals(39, scenePattern("pattern:39"))
        listOf("", "evening:Candle", "pattern:", "pattern:x", "pattern:213", "pattern:-1").forEach { assertNull(scenePattern(it)) }
    }
    @Test fun everyPatternHasAPreview() = assertTrue(PATTERNS.all { patternStripes(it).isNotEmpty() })
}
```

In `CmdTest`: `@Test fun patternCommand() = eq("7E05032706FFFF00EF", Cmd.effect(0x27))` (skip it if the same assertion already exists).

- [ ] **Step 2: Write `Patterns.kt`** from this table. It is the spec's data: copy it exactly.

`pairs(group, first, suffix, cols...)`: item `i` has id `first + 2*i`, back = id + 1. `singles(...)`: id `first + i`, back null. Name = `label(cols) + " " + suffix`.

```kotlin
val PATTERN_GROUPS = listOf("Water", "Flow", "Tails", "Running", "Fades", "Open & close", "More")

pairs("Water", 0x27, "water", "7", "RGB", "YCP", "RG", "GB", "YB", "YC", "CP", "W")
pairs("Flow", 0x8F, "flow", "WRW", "WGW", "WBW", "WYW", "WCW", "WPW", "RWR", "GWG", "BWB", "YWY", "CWC", "PWP")
pairs("Tails", 0x17, "tail", "7", "R", "G", "B", "Y", "C", "P", "W")
pairs("Running", 0x59, "running", "R", "G", "B", "Y", "C", "P", "W", "7", "RGB", "YCP", "BPCY", "BGCY")
dots("Running", 0x71, "RW", "GR", "BG", "YB", "CY", "PC", "WP", "WR")       // dot colour, then background
dots("Running", 0x81, "7R", "7G", "7B", "7Y", "7C", "7P", "7W")
dots("Running", 0xA7, "GB", "GR", "RB", "CY", "YP", "WY", "YW")
pairs("Fades", 0x03, "fade", "7", "RGB", "YCP")
fadeTo("Fades", 0x09, "R", "G", "B", "C", "Y", "P", "W")
singles("Fades", 0xC7, "gradual", "7", "RY", "RP", "GC", "GY", "BP")
pairs("Open & close", 0x39, "open/close", "7", "RGB", "YCP", "R", "G", "B", "Y", "C", "P", "W")
pairs("Open & close", 0xBB, "flush open/close", "7", "RGB", "YCP")
// More
Pattern(0x00, null, "Auto play", "More", "7")
Pattern(0x01, 0x02, "Magic", "More", "7")
pairs("More", 0x4D, "race", "7", "RGB", "YCP")
pairs("More", 0x53, "wave", "7", "RGB", "YCP")
pairs("More", 0xB5, "flush", "7", "RGB", "YCP")
singles("More", 0xC1, "jump", "7", "RGB", "YCP")
singles("More", 0xC4, "strobe", "7", "RGB", "YCP")
singles("More", 0xCD, "marquee", "R", "G", "B", "Y", "C", "P", "W")
singles("More", 0xD4, "energy", "7")
```

- `label`: `"7"` → `7-colour`; otherwise the colour words joined with `-`, first letter capital (`RGB` → `Red-green-blue`, `W` → `White`).
- `dots` works like `pairs`; name = `Red dot in white`, or `7-colour in red` when the first letter is `7`. `GR` and `CY` occur twice: the 0xA9 and 0xAD ones get ` 2` on the end.
- `fadeTo` works like `pairs`; name = `6-colour to red`; cols = `7` + the letter.
- `patternStripes`: one stripe per letter, `7` expands to `RYGCBPW`; a dot pattern shows background, dot, background.
- `COLOURS` maps each letter to its word and RGB. Names right: R red 255,0,0 · G green 0,255,0 · B blue 0,0,255 · Y yellow 255,255,0 · C cyan 0,255,255 · P purple 255,0,255 · W white 255,255,255.
- **Rotated:** the letters keep their meaning in the table above, but the map becomes R→green, G→blue, B→red, Y→cyan, C→purple, P→yellow, W→white (words and RGB). Add a one-line comment saying why. No test above names a rotated colour, so the tests stay as they are.
- Top of file, one comment: numbers and names from lotus-lamp-rs, MIT, Copyright (c) 2026 bombpersons.

- [ ] **Step 3: Commit** `Add the controller's pattern table`

---

### Task 2: Play, stop and remember a pattern

**Files:**
- Modify: `Store.kt`, `Runner.kt`, `Parts.kt` (`nowName`), `GlowScreen.kt` (all in `app/src/main/java/com/gray/lantern/`)
- Test: `app/src/test/java/com/gray/lantern/QueueTest.kt`

**Interfaces**
- Consumes: `findPattern`, `patternStripes`.
- Produces: `Runner.pattern: Int?` (Compose state, private set, holds the exact number sent), `Runner.playPattern(id: Int)`, `Store.pattern: Int` (-1 = none).

- [ ] **Step 1: Add the queue test**: with a write in flight, add colour under `"c"`, brightness under `"b"`, then a pattern under `"c"`. Assert only two values remain and the `"c"` one is the pattern.

- [ ] **Step 2: `Store`**: `var pattern: Int`, prefs key `pattern`, default -1, same one-line style as `fx`.

- [ ] **Step 3: `Runner`**
  - `pattern` starts as `store.pattern` if `findPattern` knows it, else null. One private setter function updates both the state and the store.
  - `playPattern(id)`: unknown number → return. If `running != null` call `stop()`. Set the pattern, set `light` to the pattern's first preview colour, `setPower(true)` if not powered, then `ble.send("c", Cmd.effect(id))`. No brightness, no speed. Don't call `stop()` when only another pattern was playing: it would flash the saved colour.
  - Key `"c"` is deliberate, with a one-line comment: colour and pattern replace each other in the queue, so the last tap wins.
  - `sendSaved()`: with a pattern set, send brightness, then the pattern under `"c"`, set `light` as above, and return. Otherwise unchanged. This covers reconnect, restart and the Settings re-push.
  - `begin()`: clear the pattern.
  - `stop()`: the block now runs when `running != null || pattern != null`, and clears the pattern **before** its `sendSaved()`.
  - `reload()`: call `stop()` as now, but read `store.pattern` **before** it (stop clears the restored value) and put it back afterwards.
  - `modeId()`: with nothing running and a pattern set, return `"pattern:$pattern"`. Update the comments here and on `Store.scenes` that list the formats.

- [ ] **Step 4: Labels**: `nowName` returns the pattern's name when nothing is running and a pattern is set. In `GlowScreen` the subtitle is `Controller pattern` and Stop also shows for a pattern.

- [ ] **Step 5: Commit** `Play, stop and restore controller patterns`

---

### Task 3: Patterns page

**Files:**
- Create: `app/src/main/java/com/gray/lantern/PatternsPage.kt`
- Modify: `EffectsScreen.kt`, `MainActivity.kt`

**Interfaces**
- Consumes: Task 1 and Task 2 names; `Store.fspeed`, `Cmd.speed`.
- Produces: `@Composable fun PatternsPage(ble: Ble, store: Store, runner: Runner, back: () -> Unit)`; `EffectsScreen(ble, store, runner, ui, page: String, go: (String) -> Unit, back: () -> Unit, openGlow)`.

- [ ] **Step 1: Navigation**: `MainActivity` passes `ble, p, go, back` to `EffectsScreen` and the `page` comment mentions Effects. `EffectsScreen` shows `PatternsPage` when `page == "patterns"`, otherwise today's screen (split like `MusicScreen` does).

- [ ] **Step 2: `PatternsPage`**, top to bottom:
  - `PageHead("Patterns", back)` with a `Stop` pill while a pattern plays.
  - `T("The controller runs these itself. Previews show the colours, not the movement.", 12, Dim)`
  - `Labeled("Speed", "$fspeed")` with `GSlider` 0–100, saving `store.fspeed` and sending `Cmd.speed` under `"sp"`, as Lab does.
  - Group pills in a `FlowRow`. The starting group is the playing pattern's, else Water. Keep it in `rememberSaveable`.
  - `Segmented` direction: Forward / Back, or Close / Open in Open & close. Starts on Back if the playing number is a `back`. On change, if the playing pattern's `inDirection(new)` differs from `runner.pattern`, play it.
  - Two-column `StripeTile` grid, as in `StylesPage`, including the `Spacer` for an odd last row. A tile is on when `findPattern(runner.pattern)` is that pattern. Tap: `runner.playPattern(p.inDirection(reverse))`.

- [ ] **Step 3: Effects screen**: title, subtitle and Stop also cover a pattern (subtitle `Controller pattern`). Under the header, before Speed, add `SectionHead("Patterns", "See all") { go("patterns") }` and `T("Multi-colour patterns the controller runs itself.", 12, Dim)`. The evening Speed slider's label becomes `Effect speed`, so the two speeds aren't confused.

- [ ] **Step 4: Commit** `Add the Patterns page`

---

### Task 4: Scenes, docs, ship

**Files:**
- Modify: `HomeScreen.kt`, `app/build.gradle*`, `README.md`, `docs/protocol.md`, `handoff-lantern-led.md`

**Interfaces — consumes:** `scenePattern`, `patternStripes`, `findPattern`, `Runner.playPattern`.

- [ ] **Step 1: Scenes**: in `applyScene`, a non-null `scenePattern(sc.mode)` plays that pattern after the brightness is set; an unknown number falls through to the scene's colour, as now. The tile preview uses `patternStripes`.
- [ ] **Step 2: Version and docs**: `versionName` `4.1.$run`. README: a Patterns paragraph under Effects, and lotus-lamp-rs (MIT, Copyright (c) 2026 bombpersons) in Credits. `docs/protocol.md`: patterns 0x00–0xD4, the per-pixel finding, and "do not send" command bytes `0x87` (factory reset) and `0x24` (protect code). Handoff: sections 6, 8, 10 and 11.
- [ ] **Step 3: Read the whole diff** against the spec: imports, unused code, every `running == null` check.
- [ ] **Step 4: Commit** `Save patterns in scenes, update docs, version 4.1`, then push the branch once. CI must pass `testDebugUnitTest assembleRelease`. If it fails, fix and push again; never skip a test.
- [ ] **Step 5: Gray checks on the strip**
  1. Red, green and blue tails match their names.
  2. Speed and brightness change a playing pattern.
  3. Close the app fully, reopen: the pattern is back.
  4. Leave the app for 6 minutes: the pattern keeps running.
  5. Power off and on: does the pattern return?
  6. Start music sync, then tap a pattern: it plays and stays.
  7. Save a scene with a pattern, pick a colour, tap the scene.
  8. Candle and music sync work as before.
