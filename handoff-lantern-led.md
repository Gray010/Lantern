# active-memory handoff: Lantern LED controller

**Handoff #2** · 2026-12-12 · Lineage: #1 (2026-12-12): protocol reverse-engineered via nRF Connect + btsnoop capture, Lantern web page built; hosting undecided; #2 (2026-12-12): switched to native Android app (Kotlin + Compose, built by GitHub Actions); pin order found rotated and fixed; v1 + v2 (evening modes, phone mic sync, screen-off service) merged to main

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

## 2. About the user (as relevant to this work)
- Call him **Gray**. Doctor (ultrasonologist); hobbyist builder of apps/tools; intermediate tech level.
- Phone: **Samsung**, Android 14 or newer. Has nRF Connect, can do Bluetooth HCI (btsnoop) captures.
- Has GitHub: repo `gray010/lantern` (private). Also a Windows laptop (not used for building).

## 3. Style & communication
- **Language:** English (reply in whatever language he writes in).
- **Tone:** direct and blunt but friendly, light humour fine, state confidence levels (%), push back hard when disagreeing. He calls Claude "dingo" when it slips; own it, no grovelling.
- **Reply length:** concise; long replies get a TL;DR at top; bold key points.
- **Formatting:** bullets/tables fine; code: show only the changed part. **Never use the thumbs-up emoji.**
- **Working style:** investigate problems with him first, **one question at a time**, option cards (AskUserQuestion) preferred; then options plus Claude's own pick. Teach the why. Collect all bugs first, then propose one build. End with a plain approval question before any build.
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

## 9. People, terms & names
- **People:** Gray (user).
- **Terms & nicknames:** Magic Lantern = official app; "dingo" = Gray's jab when Claude errs; RGBIC = multi-colour addressable strip; "ML format" = 07/10.
- **Names in use:** repo `gray010/lantern`, branch `claude/sleepy-volta-ldhofk`, package `com.gray.lantern`, prefs `lantern.v1`; files `Cmd.kt`, `Ble.kt`, `MainActivity.kt`, `LanternApp.kt`, `Runner.kt`, `LanternService.kt`, `Modes.kt`, `Store.kt`, `CmdTest.kt`, `ModesTest.kt`, `.github/workflows/build.yml`, `docs/protocol.md`; APK `lantern.apk` at github.com/Gray010/Lantern/releases/latest.

## 10. Work state
| Item | Status | Version / location | Notes |
|---|---|---|---|
| v1 core + Tests tab + Colour lab + pin remap | done, works on strip | main | — |
| v2 evening modes + phone mic sync + screen-off service | built, CI green, **untested on device** | build-9, commit `9491b32`, merged to main | known: Stop button enabled when idle; On/Off button can go stale after Sunset ends |
| `docs/protocol.md` | done | main | update with new findings |
| Old web page `index.html` | retired | not in repo | mode maths ported to `Modes.kt`/`Runner.kt` |
| Effect ID map | not started | — | use Tests tab explorer |
| Screen colour matching | idea only | — | v3 candidate |

## 11. Next steps
1. **Next action:** Gray installs build-9 and tests v2: each evening mode, sunset end, mic sync, screen-off running, notification Stop, permission prompts; collect bugs one at a time before any fix build.
2. Fix v2 bugs (incl. Stop button idle state, stale On/Off after Sunset) in one Sonnet build.
3. Decide on screen colour matching (v3).
4. Map effect IDs 0–255, confirm 144; save favourites.
5. Read the Pixels setting; per-LED control if wanted.

## 12. Open questions ⚠️
- Screen colour matching (v3): worth it? Blocker: DRM apps (Netflix, Prime, Disney+, Hotstar) capture as black; works for YouTube, games, photos. Candidate answers: build as v3 / skip.
- Did 07/10 vs 00/00 mixes look different in the Colour lab? (Gray said "Everything works"; app stays on 00/00.)
- Pixels setting value (not yet read).

## 13. Re-attach checklist
- [ ] `btsnoop_hci.log` (optional): only if re-decoding commands
- Code lives in the repo `gray010/lantern` (main); nothing else to attach.

---
<sub>Audit: 13/13 sections · 10 rules · 10 corrections · 34 data points · secrets removed: none found (signing passwords are deliberate, private repo) · generated by active-memory</sub>
