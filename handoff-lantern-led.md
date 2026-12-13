# active-memory handoff: Lantern LED controller

**Handoff #3** · 2026-12-13 · Lineage: #1 (2026-12-12): protocol reverse-engineered via nRF Connect + btsnoop capture, Lantern web page built; hosting undecided; #2 (2026-12-12): switched to native Android app (Kotlin + Compose, built by GitHub Actions); pin order found rotated and fixed; v1 + v2 (evening modes, phone mic sync, screen-off service) merged to main; #3 (2026-12-13): "App sucks" deep-dive on v3.2: Gray's pain points collected, WLED / Lawson / real-time PLP source read, build plan B+ written to `docs/build-plan-b-plus.md`, not built

## 0. Instructions for Claude (read first)

You are continuing work from a previous chat. That chat is gone; this file is the complete context and the source of truth.

1. Read this whole file before replying.
2. Follow sections 3 (Style), 4 (Hard rules) and 5 (Corrections) in every reply, for the rest of this chat. They override your defaults.
3. Use the values in section 8 exactly. Never round, re-estimate, or "correct" them.
4. Do not suggest anything listed in section 7 (Changed / rejected) again unless the user brings it up.
5. Code word: None active. If the user types /amcodeword, start every reply with the phrase they choose (default "Yes Boss!").
6. Your first reply: at most 5 lines covering the goal, the current state, and the next step (section 11). Mention any files from section 13 that were not attached. Ask the questions in section 12 if there are any. End with "Ready to continue with <next step>?" Then wait for the user's go.

## 1. Mission
- **Goal:** Lantern, a private native Android app controlling Gray's Bluetooth RGBIC LED strip (controller MELK-OA10), replacing the Magic Lantern app, with extra custom modes.
- **Done looks like:** runs on his Samsung (Android 14+), connects reliably, commands never ignored, settings remembered, evening modes + music sync work, colours match.
- **Why it matters / context:** Magic Lantern is "chaotic and not reliable", its phone mic mode doesn't work, he has "trust issues" with it. Used for **evening relaxing time**.
- **Current focus (#3):** Gray: "App sucks" and "Music sync sucks very bad". Build B+ fixes sync, the Home colour picker, colour matching and tap lag.

## 2. About the user (as relevant to this work)
- Call him **Gray**. Doctor (ultrasonologist); hobbyist builder of apps/tools; intermediate tech level.
- Phone: **Samsung**, Android 14 or newer. Has nRF Connect, can do Bluetooth HCI (btsnoop) captures.
- Has GitHub: repo `gray010/lantern` (private). Also a Windows laptop (not used for building).
- What he uses in the evening (his answers, 2026-12-13): **Music sync** and **all extras** (screen colour, scenes, QS tile / notification controls, effects / Auto / Lab). He did not pick "Basics" (on/off, presets, brightness) or "Evening modes", yet he complains about the Home colour picker, so he does use it.
- Plays music in **every setup**: phone → Bluetooth speaker, phone speaker, and mic listening to another device.

## 3. Style & communication
- **Language:** English (reply in whatever language he writes in).
- **Tone:** direct and blunt but friendly, light humour fine, state confidence levels (%), push back hard when disagreeing. He calls Claude "dingo" when it slips; own it, no grovelling.
- **Reply length:** concise; long replies get a TL;DR at top; bold key points.
- **Formatting:** bullets/tables fine; code: show only the changed part. **Never use the thumbs-up emoji.**
- **Working style:** investigate problems with him first, **one question at a time**, option cards (AskUserQuestion) preferred, with Claude's pick marked; then options plus Claude's own pick. Teach the why. Collect all bugs first, then propose one build. End with a plain approval question before any build.
- **Research:** read the actual source code, not search summaries ("don't do half hearted stuff"). Cite sources with links.
- **Avoid:** guessing, assuming, building before asking, sloppy hex, asking him to type hex on the phone.

## 4. Hard rules (word for word)
1. "ask before creating scripts"
2. "ask every time before starting to build or create outputs (docs, articles, files); check details first rather than diving in"
3. "ask before assuming things (e.g. format, missing details) instead of guessing"
4. "always ask before doing things that use up the usage limit (e.g. heavy research, many searches, big builds)"
5. "never use the thumbs-up emoji with him"
6. "skills: use relevant installed skills automatically and tell him which one is being used"
7. "stop making mistakes" (verify every byte before sending him commands)
8. "Build commands you understand, we will find what works ourselves" (no guessed commands; unknown effects found by experiment)
9. "use Sonnet for building" (builds go to a Sonnet subagent, run in background)
10. Do not compile/run Gradle or tests in the cloud container ("Who told you to run it here anyway?"); GitHub Actions builds and tests.
11. "Read the source, don't do half hearted stuff" (when researching, read the real code, not search-result summaries)

## 5. Corrections log
| # | Claude did | The user wanted |
|---|---|---|
| 1 | Gave "blue" command `7E000503000000FFEF` | Correct commands, 9 bytes, verified |
| 2 | Gave 8-byte brightness `7E000132000000EF` | All commands exactly 9 bytes: `7E00013200000000EF` |
| 3 | Proposed build plan too early | "No, plan better first" |
| 4 | Assumed strip is single-colour | "It can tho, ask me its features dingo" — it's RGBIC |
| 5 | Built the page, then revealed hosting blocks mic/Bluetooth | Raise blockers BEFORE building |
| 6 | Started running tests locally in the container unasked | Not asked for; GitHub Actions only |
| 7 | Asked him to type hex commands in Raw hex | "I can't type Hexes.. I dont have a list" → tap buttons / tap-to-fill list |
| 8 | Proposed building fixes after the first bug | "No first discuss other things then build" |
| 9 | Planned colour tests before pin order | "Dont we need to find and match rgb Pin first ?" → pin check first |
| 10 | Handoff #1 recorded "red/blue hand-tested worked" | "It wasnt correct to begin with" — pins were always rotated |
| 11 | Answered "find music syncing ability online" with web-search summaries | "Read the source, don't do half hearted stuff" → cloned and read WLED, Lawson and PLP code |

## 6. Decisions
| Decision | Why |
|---|---|
| Native Android app (Kotlin + Jetpack Compose), not web page | user's call ("Android app instead") |
| APK built by GitHub Actions, published to GitHub Releases as plain `lantern.apk` | no zip; repo stays private |
| Signing key `app/lantern.jks` committed (passwords "lantern") | private repo; updates keep settings |
| Android BLE API, no library; direct connect to MAC, no scan; only BLUETOOTH_CONNECT for v1 | minimal, no Location |
| minSdk 33 (plan said 31) | uses API-33 BLE write methods; he's on 14+ |
| Write queue: one in flight, latest per key wins, 1 retry, 1 s timeout | reliability |
| Pin remap: colour (r,g,b) sent as slots (g,b,r) | verified pin check |
| Lantern tab colour format `00/00` | both formats work; tested |
| Effects sent alone (no speed after); ◀ ▶ play immediately | effects didn't play with speed sent right after |
| Tests tab kept (Colour lab, write type, send rate, effects, controller mic, raw hex with tap-to-fill list, copyable log) | experiments for next builds |
| v2 = evening modes + phone mic sync + foreground service (screen off) | user's picks |
| Modes 10 sends/s, mic sync 20/s | send-rate test: 179/179 confirmed at 20/s |
| No internet permission; audio analysed live, never saved | trust issues |
| Skill pack commit kept, merged to main | user's call |
| Home colour picker → **square pad + hue bar** | user's pick (2026-12-13) over swatches + 2 strips and fixed ring |
| Colour mismatch → measured per-strip **Match wizard** (7 anchors, ◀ ▶ nudges), not a formula | "everything a bit off", no pattern |
| Nothing gets cut for clutter; it is a layout problem | he uses all extras |
| Build B+ plan = `docs/build-plan-b-plus.md`; start in a new session | user's call ("Write and handoff build plan to start in another session") |

## 7. Changed / rejected
- Web page / hosting (GitHub Pages, Netlify) → native Android app
- WebView wrap of the web page ❌ (Android WebView lacks Web Bluetooth)
- Android Studio on laptop ❌ → GitHub Actions
- Artifact zip download → GitHub Release `lantern.apk`
- Making repo public ❌ (not needed; would expose signing key)
- Gamma-curve theory for wrong colours ❌ (Magic Lantern sends raw RGB and looked right)
- "Command format 07/10 fixes colours" ❌ → cause was pin rotation
- Play sends effect + speed → effect only
- Earlier "init" wake-up commands → not needed
- ❌ Thunderstorm mode (not relaxing)
- Home colour ring → square pad + hue bar (ring fiddly, fights page scroll, hidden saturation, looks bad)
- ❌ Swatches + 2 strips picker (Claude's pick, Gray chose the square pad)
- Sync-only build → B+ (Gray: "Add more to this build, colour picker on home screen sucks")
- Option A (sync fixes without tempo lock) → B with PLP tempo lock
- ❌ TarsosDSP (GPL, heavy) and ❌ Superpowered SDK (paid) → port PLP ideas, own FFT, no new dependency
- ❌ Cutting features for clutter (he uses every extra)

## 8. Data & facts (exact)
- Device: **MELK-OA10**, MAC `BE:69:D7:21:C3:03`, service **0xFFF0**, write characteristic **0xFFF3** (ATT handle 0x0018); official app uses Write Command (no response).
- Every command = 9 bytes, starts `7E`, ends `EF`. Source of truth: `Cmd.kt` + `CmdTest.kt`, `docs/protocol.md`.
- **Pin order (verified on strip):** slot 4 lights **green**, slot 5 **blue**, slot 6 **red**, in both formats.

| Function | Command | Status |
|---|---|---|
| Red / Green / Blue (00/00) | `7E0005030000FF00EF` / `7E000503FF000000EF` / `7E00050300FF0000EF` | verified |
| Colour raw | `7E b1 0503 s4 s5 s6 b7 EF`; formats 00/00 (ours), 07/10 (official picker), 07/20 (official phone-mic stream) | verified |
| Brightness 0–100 | `7E0001VV00000000EF` | works |
| On / Off | `7E0404F00001FF00EF` / `7E0404000000FF00EF` | works |
| Built-in effect | `7E0503ID06FFFF00EF` | works when sent alone |
| Effect speed 0–100 | `7E0402SSFFFFFF00EF` | capture |
| Controller mic on / off | `7E040701FFFFFF00EF` / `7E040700FFFFFF00EF` | capture |
| Mic effect 0x80–0x87 | `7E0703ID04FFFF00EF` | capture |
| Mic sensitivity | `7E0406SSFFFFFF00EF` | capture |
| Clock sync | `7E0783HHMMSSWDFFEF` | capture, not needed |

- Effect IDs: Water 1–3 = 0x27–0x29 (39–41); 0x90 (144) probably Curtain 1, unconfirmed.
- Capture colour examples: `7E070503FFFC0D10EF`, `7E070503FF00FF20EF`.
- Send-rate test: "20/s for 10 s: asked 179, written 179, confirmed 179, failed 0, avg 4 ms".
- Presets: Candle `#ff7a1a`, Amber `#ffb347`, Dusk `#ff5e62`, Lavender `#9b7bff`, Warm white `#ffd6a0`. Default fade palette `#ff7a1a`, `#ff3d5e`, `#9b5cff`, `#ffb347`.
- Build stack: AGP 8.7.3, Kotlin 2.1.0, Gradle 8.11.1 (CI setup-gradle, no wrapper), Compose BOM 2024.12.01, activity-compose 1.9.3, compileSdk/targetSdk 35, minSdk 33.
- v2 manifest permissions: BLUETOOTH_CONNECT, FOREGROUND_SERVICE, FOREGROUND_SERVICE_CONNECTED_DEVICE, FOREGROUND_SERVICE_MICROPHONE, POST_NOTIFICATIONS, RECORD_AUDIO. Service `.LanternService` type `connectedDevice|microphone`.
- **Current sync engine (v3.2, to be replaced):** AudioRecord 44100 Hz, buffer 1024 shorts; beat = rms > avg×1.5 and > 0.01, avg α 0.04, lockout 250 ms; Goertzel at 60/120/200, 500/1000/2000, 4000/8000/12000 Hz, band weights 1/2/4; AutoGain FLOOR 0.02, ~5 s release; QUIET 0.004; trim ±12 dB; send gate 50 ms; Auto re-pick every 8000 ms; colour pulse by RGB scale env 0.45–1.0.
- **Reference algorithm numbers** (PLP N=1024 H=512 γ=1000 M=10, 6 s tempogram, 60–180 BPM; Lawson filters; WLED rise 0.75 / fall 0.17): exact list in `docs/build-plan-b-plus.md`.
- 1 PLP frame at 44.1 kHz / H=512 = ~11.6 ms; delay slider range −300…+300 ms.

## 9. People, terms & names
- **People:** Gray (user).
- **Terms & nicknames:** Magic Lantern = official app; "dingo" = Gray's jab when Claude errs; RGBIC = multi-colour addressable strip; "ML format" = 07/10; **PLP** = Predominant Local Pulse real-time beat tracker (Meier, Chiu, Müller, TISMIR 2024); **B+** = the planned v3.3 build; **Match wizard** = planned colour calibration screen; "common mode" = Lawson's slow floor subtracted from bands.
- **Names in use:** repo `gray010/lantern`, package `com.gray.lantern`, prefs `lantern.v1`; files `Cmd.kt`, `Ble.kt`, `MainActivity.kt`, `LanternApp.kt`, `Runner.kt`, `LanternService.kt`, `Modes.kt`, `Store.kt`, `SyncModes.kt`, `Smart.kt` (DropDetector, AutoPicker), `Live.kt` (LiveTracker), `HomeScreen.kt` (ColorRing), `MusicScreen.kt`, `LabScreen.kt`, `EffectsScreen.kt`, `Theme.kt`, `LanternTile.kt`, `AutoSync.kt`, `Art.kt`; tests `CmdTest.kt`, `SyncModesTest.kt`, `SmartTest.kt`; `.github/workflows/build.yml`, `docs/protocol.md`, `docs/build-plan-b-plus.md`; APK `lantern.apk` at github.com/Gray010/Lantern/releases/latest.
- Branches: #2 used `claude/sleepy-volta-ldhofk`; #3 used `claude/intelligent-curie-3gcabi` (plan + this handoff pushed there). Each new session gets its own branch name from its system prompt.

## 10. Work state
| Item | Status | Version / location | Notes |
|---|---|---|---|
| v1 core + Tests tab + Colour lab + pin remap | done, works on strip | main | — |
| v2 evening modes + phone mic sync + screen-off service | built | `9491b32` | device test results never recorded |
| v3 phone-audio sync, sync mode builder, silence fade | built | `f27748f` | — |
| v3.1 restore on stop, auto-gain, real brightness, live panel, mode preview, Liquid Glass UI | built | `5c94436` (+ fixes `476aabe`, `25a2f0a`) | — |
| v3.2 drop detection, Auto mode, QS tile, notification controls, auto-start sync, album art + photo palettes, scenes, screen colour, pixel probe | built, in use | `c886aa8` + fix `91dd725` (HEAD of main) | Gray: "App sucks" |
| Build plan B+ (v3.3) | **planned, approved to start in new session** | `docs/build-plan-b-plus.md` on branch `claude/intelligent-curie-3gcabi` | 16 items + CI tests; pad y-axis unconfirmed |
| Idle lag | parked | — | needs Gray's Tests-tab log |
| Layout / clutter rework (sync-first Home, extras on More) | idea, not in B+ | — | after B+ |
| `docs/protocol.md` | done | main | update with new findings |
| Effect ID map | not started | — | use Tests tab explorer |

B+ in one breath: FFT + mel bands (Lawson common-mode, WLED rise/fall, squelch) → PLP tempo lock with confidence fallback → delay slider (lookahead) → beat-timed sends → hue pure, pulse via strip brightness → calmer Auto; square pad (x sat, y strip brightness) + hue bar with scroll lock; no `runner.stop()` on colour pick; Match wizard (7 anchors, per-channel ◀ ▶, central correction, `Cmd.color` unchanged); taps pause mode frames ~1 s; brightness throttled.

## 11. Next steps
1. **Next action:** confirm the open question in section 12 with Gray (pad y-axis), then hand `docs/build-plan-b-plus.md` to one Sonnet subagent in the background to build B+ on the new session's branch; CI (GitHub Actions) compiles and runs the tests.
2. Fix CI failures if any (Sonnet), then Gray installs and runs the "On-strip check" at the end of the plan; collect all bugs one at a time before any fix build.
3. Get the idle-lag log from Gray (Tests tab: nothing running, tap 5 colours fast, copy log).
4. Layout rework: sync-first Home, extras grouped on a More screen.
5. Later: map effect IDs 0–255 (confirm 144), read the Pixels setting / per-LED control.

## 12. Open questions ⚠️
- Square pad y-axis: **strip's real brightness command** (Claude's pick; also replaces the separate brightness slider) vs. dimming the colour itself (RGB value). Gray has not confirmed.
- Did v2–v3.2 features each work on the strip? Never reported feature by feature; only "App sucks" plus the pain points in the plan.
- Pixels setting value (not yet read).

## 13. Re-attach checklist
- Code and plan live in repo `gray010/lantern`: branch `claude/intelligent-curie-3gcabi` (has `docs/build-plan-b-plus.md` and this file). Start the new session on that branch, or merge it to main first. Nothing else to attach.
- [ ] `btsnoop_hci.log` (optional): only if re-decoding commands

---
<sub>Audit: 13/13 sections · 11 rules · 11 corrections · 52 data points · secrets removed: none found (signing passwords are deliberate, private repo) · generated by active-memory</sub>
