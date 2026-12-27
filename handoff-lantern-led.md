# active-memory handoff: Lantern LED controller

**Handoff #6** · 2026-12-27 · Lineage: #1 (2026-12-12): protocol reverse-engineered via nRF Connect + btsnoop capture, Lantern web page built; hosting undecided; #2 (2026-12-12): switched to native Android app (Kotlin + Compose, built by GitHub Actions); pin order found rotated and fixed; v1 + v2 (evening modes, phone mic sync, screen-off service) merged to main; #3 (2026-12-20): v3–v3.2 shipped (phone audio, sync builder, glass UI, scenes, QS tile, screen colour, album art); optimisation pass (battery/reliability, release build, companion pairing + saved strip, Compose bump), Sunset removed; merged to main; #4 (2026-12-23): per-LED control ruled out; 4.1 pattern library and 4.2 Patterns music style built and checked on the strip; beat and section detection found wrong, 4.3 plan written, not built (v4.0 redesign merged 2026-12-22 in between); #5 (2026-12-26): 4.3 built with build 57 merged in (`build-60`), 4.4 patterns in Auto built (`build-61`), both untested on the strip; 4.1-4.4 merged to main; 4.5 (patterns change colour on the beat) designed; later on 2026-12-26 approved and built, 4.5 to 4.5.3 merged to main 2026-12-27; #6 (2026-12-27): asked why there is no look-ahead for beats and Auto; beat-grid plan shelved; found that nothing follows the melody; Harmony style designed and built as 4.5.4 (`build-67`), not tested, not merged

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
- Has GitHub: repo `gray010/lantern` (**public** when checked 2026-12-26, see section 12). Also a Windows laptop (not used for building).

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
| 11 | Session 2026-12-20: did not read this handoff; ran Gradle builds/tests in the container, built on Opus not a Sonnet subagent, installed the Android SDK there and saved it as the "lantern" environment setup script | Rules 9 and 10: read the handoff first; CI builds; Sonnet subagent builds |
| 12 | Asked for a second test of whether the controller saves brightness | "bruh move on": skip it, build, and don't ask again |
| 13 | Said Auto leaves patterns out "by design" because their colours are fixed | "shouldnt auto also pick pick patterns with similar colors?" Yes: patterns that match the sync colours belong in Auto |
| 15 | Gave long signing-key guides (PowerShell, then Termux) | "Too much work": keep the current key, keep his part to a few taps on the phone |
| 14 | Left patterns out of Auto in 4.3 and said so only in one "Skipped" line | "wait auto still doont use patterns" → patterns in Auto (4.4). Say plainly, before the build, what it will not include |
| 16 | Explained a detector that flashes on every kick as the fix for beats | "That Is dumb way for beat detection": it has no sense of rhythm. Think in beats, not single drum hits |
| 17 | Planned a beat grid on 4.4 code while another session had already built 4.5 to 4.5.3, and suggested song memory he had rejected; he had to say "Check the updated project and app state" | `git fetch` and read the newest handoff on every active branch before planning |

## 6. Decisions
| Decision | Why |
|---|---|
| "lantern" cloud env keeps dl.google.com, no SDK setup script | version checks yes, local builds no (rule 10) |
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
| Internet permission only for the GitHub updater (v4.5, Gray asked for it); audio analysed live, never saved | trust issues |
| Skill pack commit kept, merged to main | user's call |
| CI ships an R8 **release** APK (same `lantern` key) instead of debug | Compose much faster without debuggable; installs over old build |
| Pairing via Android CompanionDeviceManager; chosen MAC saved in prefs (`mac`), connect goes straight to it; old MAC is the default | any strip, no scan/location permission, fast reconnect |
| "Connect when the app opens" toggle (default on) | user asked for fast reconnect to saved strip |
| Reconnect via `autoConnect=true` (no 5-retry limit) + Bluetooth on/off receiver | OS handles reconnect cheaply |
| Partial wake lock (12 h cap) only while an evening mode runs | modes froze with screen off |
| BLE link dropped after 5 min idle (app not visible, nothing running); QS tile shows last known on/off | battery |
| Connection priority HIGH during music/screen sync, BALANCED otherwise | latency vs radio time |
| BLE log skips successful colour (`c`) and rate-test writes | 20/s log churn |
| Beat flag (v4.3): a kick detector (rise at 43, 86 and 129 Hz) owns the flag for 2 s after each kick; otherwise, while aubio is locked (`confidence() > 0` and a tracker beat in the last 2 s) only aubio beats count, else TarsosDSP `ComplexOnsetDetector` (vendored Java, GPL-3.0, `app/src/main/java/be/tarsos/dsp`, peak threshold 0.3) OR aubio beat; 250 ms debounce, rms > 0.01. `Audio.kick` comes from the same detector | hats before the kick hid it, and the old kick flag hardly fired under a sustained bass; user is fine with GPL |
| BPM for Auto mode from aubio `aubio_tempo` (native, vendored 0.4.9 in `app/src/main/cpp`, built by CMake/NDK, arm64-v8a + armeabi-v7a); `LiveTracker` median gap is the fallback | real tempo tracker; `AubioTempo.create` returns null if the library will not load, so the Java path still runs |
| Compose BOM 2026.06.01 (newest on AGP 8); not 2026.08+ | 2026.08+ needs AGP 9 + compileSdk 37 = toolchain migration |
| UI (PR #2): AMOLED true-black background (`Void` = black, `Raised` #121214 for dialogs), springs/haptics/cross-fade polish; app icon = vector adaptive glowing lantern (cyan→indigo→magenta glass, flame) with monochrome themed layer | user asked for Apple-design polish, AMOLED and an icon |
| Sync envelopes (v4.1): driven by `swing` (loudness against the song's own ~6 s range), sensitivity bends the curve. Beat styles `0.45 + 0.55*max(flash, 0.4*lvl)`, volume `0.45 + 0.55*lvl`, Ember / Tempo wash / volume palette drift `0.55 + 0.45*slow`, Flash motion floor 35%; default brightness 80 for new installs only | strip looked flat |
| Light delay: phone audio only, default 150 ms, 0..400, slider on Music screen (`lightDelay`) | phone audio is captured before the Bluetooth speaker plays it |
| Built-in styles: Auto, Patterns, Pulse, Kick & snare, Sparkle, Tempo wash, Ember, Spectrum, Beat flash, Smooth flow; a saved custom style with a new built-in name is renamed "<name> (mine)" ; Kick & snare shows colour pairs (kick / snare, next pair every 8 kicks), Sparkle drifts through the palette | approved redesign, v4.1 |
| Auto (`AutoDj`, v4.3): last 2 s vs 20 s median → calm / groove / build-up / peak; steady kicks (7+ in 4 s, 70% of gaps within 15% of the median) are a peak for as long as they last, otherwise peak max 45 s; peak styles are Beat flash, Kick & snare, Pulse; never repeats the last style; changes on the next beat after a section change (2 s, peak 1 s), else every 32 beats (8..15 s, 16 s cap); 1.1 s crossfade; a drop cuts at once. The 0.6 s white burst follows the Drop detection setting (off by default) | Auto barely changed; beat-heavy EDM read as groove |
| 4.3 combines build 57 and build 59 (Gray's choice, 2026-12-23), because Light delay was missing from 58/59 | phone audio is captured before the Bluetooth speaker plays it, so without the delay the lights run early |
| Redesign: true black, lamp header + full-screen glow, pale pill buttons, striped previews, Styles gallery and editor pages, Settings sub-pages, music stats in Lab; margin 20 dp, spacing 4/8/12/16/24; his values: 24 drawn LEDs, title 47 sp, tile corners 20 dp, preview 25 dp / 11 dp, tile padding 4 dp, Music hero 320 dp | approved mock + his tweaks |
| Patterns: `Runner.pattern` is kept beside `running` (which stays null); colour and pattern share queue key `"c"`; speed is sent only by its slider | survives reconnect and restart; idle disconnect still applies; last tap wins |
| Patterns with music (4.2): its own Music style, not part of Auto; Lantern picks by section or Gray locks one (`lock` kept in prefs `syncPattern`); brightness is a share of his setting; 400 ms with nothing sent after a pattern; no white drop burst | approved by Gray 2026-12-23; design in `docs/superpowers/specs/2026-12-23-music-patterns-design.md` |
| Fix beats and sections (4.3) before adding patterns to Auto | Auto would inherit both faults; done in that order (4.3, then 4.4) |
| Patterns in Auto (4.4): about half of Auto's changes take a pattern, if one fits, never the same twice running; every colour within 35 degrees of hue of a sync or album-art colour, white beside another colour, all-white only with a pale colour, 7-colour only with all six hues; `PATTERN_SUITED` only, no fitting peak pattern means a running one, nothing fitting means a normal style; "Include patterns" button on the Music screen (Auto only, on by default, prefs `autoPatterns`); hard cut in and out on a beat | approved by Gray 2026-12-24, he added the button ("give a button for including patterns"); design in `docs/superpowers/plans/2026-12-24-patterns-in-auto.md` |
| v4.5 style choice (`AutoDj.classify`): steady kicks + drum hits + bass choose the part, loudness only when there is no kick to go by; Auto uses only beat styles in groove and peak; switches at 16/32 beats, on beat 1 when `BarClock` is sure | Auto's choices were "totally off"; loudness hardly moves in mastered music |
| v4.5 brightness is a shallow dip (beat styles from 65%, Flash 50%, patterns 60%), colour carries the beat | Gray: "Dont rely to much on Brightness" |
| v4.5 controls: Pattern colour changes, Energy, Flashing patterns at peaks (on by default); a locked pattern keeps its movement and changes colour | Gray's picks 2026-12-26 |
| v4.5.1 Auto has no timer: a style changes on a drop, a new part, or a new sound (`Novelty`: notes and band balance of the last 8 beats against the 16 before), on beat 1 when known; nothing new = it stays | Gray: "Instead of changing every 8 secs it need to follow beat, melody and music" |
| v4.5.1 peak = kicks + snares in 4 s against a need set by Energy, steady or not; snares on the beat grid count as beats; up to 4 buried beats are filled in | Gray on fast music: "misses faster beat detections", "It keeps on grooving" |
| v4.5.1 patterns reverse with a colour change (peak 8 beats, groove 16), "Keep this" holds the style (drops too), beat styles use the palette in a clearly different order (`beatPalette`), Tune page per style | Gray: "Some beats fit reverse"; "use so same colours"; "remove them from auto, or be able to fine tune them" |
| v4.5.2, moving patterns only: colour every 4 / 2 / 1 beats (Slower / Normal / Faster) whatever the part, on a grid lined up with beat 1 when known; steady brightness, no beat pulse; reversals only with a colour change | Gray on a locked pattern in build 63: "Its a bit off", "Random timing". The old count depended on the part, and brightness fell 0.4 s after each change |
| Song memory / caching rejected 2026-12-26; only tempo and phrase prediction, nothing saved | Gray: "No, saving songs won't work na" |
| v4.5.4 Harmony style: chord = colour (numbered by first appearance, forgotten after 2 s of silence), melody = shade, beat = dip; "Melody amount" in Tune (stored in `speed`); in Auto for calm and groove | Gray 2026-12-27: "It doesnt detect melodic change in notes", "1 2 in harmony", "Build it I will test" |
| Signing key stays the committed one (Gray, 2026-12-26) | a new key was too much work; updates install over the old app |
| Branch builds are pre-releases, only main is `latest`, which is what the in-app updater offers; notes come from the newest `## ` section of `app/src/main/assets/CHANGELOG.md` (add each version there; the app shows the same file in Settings > Updates) | the updater must not offer test builds; the repo must stay public for it |
| Per-LED control: not on this controller. Build a **pattern library** instead (Patterns page in Effects, 213 numbers on 117 tiles) | no per-LED screen in Magic Lantern; lotus-lamp-rs found the DIY commands dead on a MELK-OA10. Gray chose patterns over an ESP32 swap (2026-12-23) |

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
- ❌ Sunset mode (removed 2026-12-20; old scenes with it are ignored, not crashed)
- Hard-coded MAC only → companion pairing + saved strip (old MAC kept as default)
- Debug APK in CI → release APK
- Auto picking one of 4 presets every ~8 s by BPM/energy scores (`AutoPicker`) → section-based `AutoDj`
- Colour ring on Home → hue + saturation sliders (approved redesign)
- Patterns kept out of Auto (4.2) → colour-matched patterns in Auto (4.4; built before the 4.3 strip checks)
- ❌ Per-LED control on this controller (no working command)
- ❌ Using the existing `Audio.kick` flag for beats (it hardly fires under a sustained bass)
- ❌ Asking again for the brightness memory test
- Saving slider values only on drag end ❌ (SharedPreferences already coalesces apply())

- Restarting a pattern on the kick by sending it again → colour change on the beat (a resend has no effect on the strip; the colour change is Gray's idea)
- Timing laps to match a pattern's speed to the BPM → not needed for the colour-change design
- Full beat grid (score every tempo from 60 to 200 BPM against the last 6 s of kicks and snares; shown 2026-12-26, never approved) → shelved: 4.5.1 and 4.5.2 cover most of it and he said "beats are good". Left over, not approved: see section 11 step 3
- ❌ Song memory (rejected 2026-12-26, see section 6)
- Harmony alternatives not chosen: colour from the melody alone; a machine-learning transcriber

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
- Pattern numbers 0x00–0xD4 with names: `Patterns.kt` (117 entries; a forward/back pair is one entry; from lotus-lamp-rs, MIT; built against a MELK-OA10, Gray confirmed 30 blue, 28 green, 26 red on his strip 2026-12-23; the brightness slider dims 39). There 0x90 is "W-R-W Flow Back", not Curtain 1.
- Never send command byte `0x87` (factory reset) or `0x24` (protect code): lotus-lamp-rs warning.
- Capture colour examples: `7E070503FFFC0D10EF`, `7E070503FF00FF20EF`.
- Send-rate test: "20/s for 10 s: asked 179, written 179, confirmed 179, failed 0, avg 4 ms".
- Presets: Candle `#ff7a1a`, Amber `#ffb347`, Dusk `#ff5e62`, Lavender `#9b7bff`, Warm white `#ffd6a0`. Default fade palette `#ff7a1a`, `#ff3d5e`, `#9b5cff`, `#ffb347`.
- Build stack: AGP 8.13.2, Kotlin 2.1.0, Gradle 8.14.3 (CI setup-gradle, no wrapper), Compose BOM 2026.06.01, activity-compose 1.13.1, compileSdk 36, targetSdk 35, minSdk 33. NDK + CMake 3.22.1 (AGP default NDK, installed by CI) for `liblantern_aubio` (`lantern_aubio`, abiFilters arm64-v8a/armeabi-v7a, 16 KB page aligned). CI: `testDebugUnitTest assembleRelease`, release minified + shrunk.
- Manifest permissions: BLUETOOTH_CONNECT, FOREGROUND_SERVICE, FOREGROUND_SERVICE_CONNECTED_DEVICE, FOREGROUND_SERVICE_MEDIA_PROJECTION, FOREGROUND_SERVICE_MICROPHONE, POST_NOTIFICATIONS, RECORD_AUDIO, WAKE_LOCK; feature `companion_device_setup` (not required). Service `.LanternService` type `connectedDevice|microphone|mediaProjection`; also `.LanternTile` (QS tile) and `.ArtListener` (notification listener, album art).
- Sending the pattern that is already playing: "Carries on, almost like no affect on tapping" (Gray, strip, 2026-12-26), so a resend cannot restart a pattern on the beat.
- Red running, then Blue running halfway: "Movement carries on" (Gray, strip, 2026-12-26). Only seen on Running; other movements, and any blink at the change, are not reported.
- After a pattern command `PatternSync` sends nothing for 400 ms (`HOLD_MS`), not even another pattern. A pattern did not play when speed followed straight on (likely cause, ~60%). One beat at 128 BPM is 469 ms. Whether a colour change needs the same hold is untested.
- Colour versions per movement (`Patterns.kt`): Running, Tails and Open & close have 7 single colours each (R G B Y C P W), plus 7-colour (and RGB, YCP for Running and Open & close); Flow has 6 on white and 6 with white moving; Running dots 22; race, wave and flush only 7-colour, RGB, YCP; Water 9 (7-colour, RGB, YCP, 5 pairs, white); Fades 16.
- Patterns fitting a palette by the 4.4 rule, calm/groove/build-up/peak before the peak fallback, counted in Python: red+blue 0/6/5/0; red only 0/3/3/0.
- Gray's 4.2 strip checks (`build-59`, 2026-12-23): "patterns do move"; "bright enough, but not synced to beat at all"; "unsynced" (speed); drop hit, lock, style switching, Stop, Bluetooth and pause all "yes"; Auto and Pulse "didn't work well before anyway, it is saying groove when its a beat heavy edm".
- Beat measurements (synthetic songs in Python, not real music): today 0-55% of beats land on the kick, the planned detector 92-100%. Table and all values: the 4.3 plan. (An earlier 10-20% figure came from one 60 s test signal.)
- Patterns per palette, from `Patterns.kt`: a one- or two-colour palette has no race, flush or wave pattern and only 1-3 calm ones; pattern colours are only red, yellow, green, cyan, blue, purple and white.
- Unit tests: run by CI (`testDebugUnitTest`), incl. `QueueTest`, envelope floors, new styles and `AutoDj`.
- Why Auto missed melody (read in the code, 2026-12-27, not measured on songs): notes are sampled only on beats (about 93 ms each); `Novelty` compares the last 8 beats with the 16 before, needs about 40 beats at first and 24 after each change, and ignores a repeating chord loop on purpose; only Auto and unlocked Patterns use it, only to swap the style.
- Harmony values in `Harmony.kt` (guesses, untuned on real music): 371 ms window for chords, half that for the lead, a reading about every 93 ms; chord likeness 0.68 (noise 0.5), margin 0.03, 3 readings; lead 1.3 times any other note, 2 readings; range closes over 10 s, at least 7 semitones; forgets after 2 s of silence. In `SyncModes.kt`: new chord on the next beat or after 0.6 s, paler (0.45 white) every second time round the palette, melody hue up to 30 degrees.
- Look-ahead facts: phone audio is captured before a Bluetooth speaker plays it, so Light delay (0..400 ms) is the only real head start; Android gives no way to read ahead in Spotify or YouTube. A filled-in beat fires about 10% of a beat late; a beat can wait up to about 50 ms for the next send slot at 20 sends/s.

## 9. People, terms & names
- **People:** Gray (user).
- **Terms & nicknames:** Magic Lantern = official app; "dingo" = Gray's jab when Claude errs; RGBIC = multi-colour addressable strip; "ML format" = 07/10.
- **Names in use:** repo `gray010/lantern`, current branch `claude/wonderful-hamilton-q09wcs` (main at `6912497` plus 4.5.4 and this handoff), package `com.gray.lantern`, prefs `lantern.v1`; cloud environment "lantern" (allows dl.google.com for version checks; no setup script, builds stay in CI); files `Cmd.kt`, `Ble.kt` (+ `WriteQueue`), `MainActivity.kt`, `LanternApp.kt`, `Runner.kt`, `LanternService.kt`, `LanternTile.kt`, `AutoSync.kt`, `Art.kt`, `Modes.kt`, `Patterns.kt`, `PatternsPage.kt`, `PatternSync.kt`, `SyncModes.kt`, `Smart.kt`, `Parts.kt` (shared UI), `GlowScreen.kt`, `Live.kt`, `AubioTempo.kt`, `Harmony.kt`, `Changelog.kt`, `Updater.kt`, `Measure.kt`, `Store.kt`, screens `HomeScreen.kt`/`EffectsScreen.kt`/`MusicScreen.kt`/`LabScreen.kt`, `Theme.kt`; tests `CmdTest.kt`, `ModesTest.kt`, `SyncModesTest.kt`, `SmartTest.kt`, `LiveTest.kt`, `QueueTest.kt`, `PatternsTest.kt`, `PatternSyncTest.kt`, `HarmonyTest.kt`, `ChangelogTest.kt`, `UpdaterTest.kt`, `BackupTest.kt`; `.github/workflows/build.yml`, `docs/protocol.md`; APK `lantern.apk` at github.com/Gray010/Lantern/releases/latest.

## 10. Work state
| Item | Status | Version / location | Notes |
|---|---|---|---|
| v1 core + Tests tab + Colour lab + pin remap | done, works on strip | main | — |
| v2 evening modes + phone mic sync + screen-off service | done | `9491b32` | — |
| v3–v3.2 (phone audio, sync builder, Auto mode, drop detection, glass UI, scenes, QS tile, notification controls, auto-start sync, album-art/photo palettes, screen colour, pixel probe) | merged | `91dd725` | device status not recorded in this handoff |
| Optimisation pass + companion pairing/saved strip + Compose bump + Sunset removal | built and tests pass, merged to main, **untested on device/strip** | merge of `claude/stoic-keller-c4wlhy` | see Decisions; risks: pairing dialog lists all BLE devices; tile state can be wrong if a tile tap fails to connect |
| Beat detection upgrade: TarsosDSP onsets + aubio tempo/BPM | written, **not built or run** (no SDK in container; C side compiled with host gcc, onset thresholds checked with a Java harness); CI must pass, then test on device | branch `claude/adoring-cannon-tadfwm` | check beats on real music, `AubioTempo` loads on the phone, APK size |
| v4.0: brightness fix, 4 new styles, new Auto, redesign + symmetry pass, README | merged to main 2026-12-22 on Gray's request, **untested on the real phone and strip; UI never seen rendered** | merge of `claude/focused-thompson-apqy6m` | GitHub reported the repo as **public** on 2026-12-22 although the signing key is committed: Gray to decide (make private, or replace the key) |
| v4.1: beat from locked tracker only, light delay, swing envelopes, new Auto, Kick & snare / Sparkle changes, even 20/s pacing | CI passed, released as build 57, **untested on phone and strip** | `6686b9f`, branch `claude/modest-maxwell-20g1uq`, merged to main 2026-12-26 | Gray reported 4.0 Auto as barely changing, wrong style, off beat and flat (phone audio + BT speaker); main risk: how well aubio locks on his music |
| `docs/protocol.md` | done | main | update with new findings |
| Old web page `index.html` | retired | not in repo | mode maths ported to `Modes.kt`/`Runner.kt` |
| Effect ID map | not started | — | use Tests tab explorer |
| Pattern library (v4.1) | **built; CI passed (release `build-58`, 2026-12-23); all nine strip checks passed (Gray, 2026-12-23); merged to main 2026-12-26** | branch `claude/gifted-knuth-9z2syv`; `Patterns.kt`, `PatternsPage.kt`; spec and plan in `docs/superpowers/` | colour check passed (names match the strip) |
| Patterns with music (v4.2) | **built; CI passed (release `build-59`, 2026-12-23); Gray's strip checks 2026-12-23: 1 and 4-9 pass; 2 (beat pulse), 3 (speed follows the song) and 10 (Auto says groove on beat-heavy EDM) fail; merged to main 2026-12-26** | branch `claude/gifted-knuth-9z2syv`; `PatternSync.kt` | the 400 ms hold works; 2, 3 and 10 are fixed by 4.3 |
| Beat sync (v4.3), with build 57 merged in | **built; CI passed (release `build-60`, 2026-12-23); untested on the strip; merged to main 2026-12-26** | branch `claude/hopeful-rubin-6pn1sg`; `docs/superpowers/plans/2026-12-23-beat-sync.md` | kick detector, steady kicks are a peak, deeper pattern pulse, Light delay; the light-delay speed bug is fixed in 4.4 |
| Patterns in Auto (v4.4) | **built; CI passed (release `build-61`, 2026-12-24); untested on the strip**; merged to main 2026-12-26 | branch `claude/hopeful-rubin-6pn1sg`; `docs/superpowers/plans/2026-12-24-patterns-in-auto.md` | includes the Include patterns button |
| v4.5: style choice by beats, colour on the beat, updater, Lab gap test and readings | **built; CI passed (pre-release `build-62`, 2026-12-26)**; Gray: fast music was "perfect... Until it changed"; stuck on groove, misses fast beats | branch `claude/elegant-meitner-z2b04m`; `docs/superpowers/plans/2026-12-26-lantern-4.5.md` | beat-heavy EDM whose claps are not heard reads as groove until Energy is raised |
| v4.5.1: Auto follows the music, reverse, Keep this, visible colours, Tune page | **built; CI passed (pre-release `build-63`, 2026-12-26)**; Gray dislikes all of it: "I would fire whoever is making this auto mode and these styles" | same branch; `docs/superpowers/plans/2026-12-26-lantern-4.5.1.md` | when a style changes for a new sound is tuned on made-up songs only |
| v4.5.2: steady pattern timing | **built; CI passed (pre-release `build-64`, 2026-12-26)**; Gray on the strip: "Yes, much better , beats are good" | same branch | none known |
| v4.5.3: changelog in the app and on GitHub | **built 2026-12-27**; merged to main 2026-12-27, released as `build-66` | same branch; `Changelog.kt` | the Updates page has not been seen on the phone; the first real test of the in-app updater is this release |
| v4.5.4: Harmony style | **built; CI passed (pre-release `build-67`, 2026-12-27); untested on real music and the strip; not merged** | branch `claude/wonderful-hamilton-q09wcs`; `Harmony.kt`; `docs/superpowers/plans/2026-12-27-harmony-style.md` | in simulation a loud lead over a quiet chord stops the chord being recognised |
| Screen colour matching | built in v3.2 | `c886aa8` | DRM apps capture black |

## 11. Next steps
1. **Next action:** Gray's test of Harmony (4.5.4, pre-release `build-67`, install from its release page: the in-app updater only offers main). On 2026-12-27 10:23 UTC it had 0 downloads. Test order given to him: phone audio, Tune > Melody amount 0 on a song with clear chords, then 50 and 100 on a song with a clear voice, then a beat-heavy song. Ask: does the colour change with the chords; does the melody shading look musical or random; does it stick on one colour under loud vocals. Tune the constants at the top of `Harmony.kt`. Merge to main only when he says so. It is a one-colour style and Auto uses it, which clashes with the "no single-colour styles in Auto" idea in step 2: settle that with him.
2. Pattern matching to the type of beat ("which style/pattern suites which type of beat"). Proposed 2026-12-27, NOT approved yet; no single-colour styles in Auto, a "Fits" and a "Doesn't fit" button that learn per type of beat (never per song), and a page showing the table. The movements are guesses from their names, so Gray's eyes decide:
   - steady kick: Running, Race; fast broken drums: Tails, more reversals; slow heavy: Open & close; medium: Flow, Wave; few or no drums: Water, Fades; build-up: Running dots, speeding up; drop: Flush for about 8 beats, then back.
   - Also open: the Lab gap test and speed/battery readings (before 4.6).
3. Then **4.6**: Calibrate button for Light delay, Music screen speed-up (it recomposes the whole page up to 20 times a second), Bluetooth / evening / screen sync work. **4.7**: AGP 9, then move useful Lab tools before deleting any. Still open: what Gray finds wrong with beat detection or the manual styles (his item 9).
   - Small leftovers of the beat grid, proposed to Gray, not approved: send a beat at once instead of waiting for the send slot (Claude's pick, for 4.6); ignore off-beat kicks; Light delay below zero to fire early for mic and wired speakers.
4. Light delay: Gray has not said whether he set it (phone audio on the Bluetooth speaker, style Pulse, until flashes meet the kick). The old 4.3 and 4.4 strip checks are overtaken by 4.5 to 4.5.2; don't run them.
5. 4.1-4.4 were merged to main on 2026-12-26 ("Merge everything"). Left out on purpose, each conflicts with main: `claude/focused-thompson-apqy6m` (0092044, 2026-12-22: signing key moved to GitHub secrets, `lantern.jks` removed from the files; needs the secrets `LANTERN_KEY` and `LANTERN_KEY_PASSWORD`, and a new key means one uninstall and reinstall), the older B+ sync engine and colour wizard of 2026-12-13 (`claude/eager-newton-pw6vx2`, `claude/project-thread-nowxtn`, `claude/project-thread-2pz3w3`, `claude/intelligent-curie-3gcabi`), and `claude/clever-clarke-5212xk` (its CI change is already in main).
6. Still unchecked from v4.0: the layout of every screen on the Samsung; evening modes with the screen off (no freezing), pairing dialog and saved strip, connect on open, idle disconnect and QS tile toggle, screen sync delay. Collect bugs one at a time before any fix build.
7. Decide on the possible clutter flagged 2026-12-20 (not removed): Lab tools (effect explorer, raw hex, pixel probe, controller mic, send-rate test, controller info), Breathing vs Breathing guide, colour presets vs scenes, developer stats on Music screen.
8. Later: AGP 9 migration for Compose 2026.08+; app-specific baseline profile (needs device/emulator); read the Pixels setting.

Known risk: after replugging, the strip came back at the 20% set earlier, so the controller seems to save brightness; whether it saves every change is unknown (steps in the music patterns design doc; don't ask for the test again).

## 12. Open questions ⚠️
- Harmony: how does it do on real music (section 11 step 1)? Merge to main / tune / drop?
- Do Pulse and Beat flash land on the beat too, or was "beats are good" only about patterns? Asked 2026-12-27, not answered.
- Has Gray set Light delay? He has not said.
- Signing key: answered 2026-12-26, keep it. Don't raise it again unless Gray does.
- Which flagged features (Next steps 7) to remove?
- Did 07/10 vs 00/00 mixes look different in the Colour lab? (Gray said "Everything works"; app stays on 00/00.)
- Pixels setting value (not yet read).

## 13. Re-attach checklist
- [ ] `btsnoop_hci.log` (optional): only if re-decoding commands
- Code lives in the repo `gray010/lantern` (branch `claude/wonderful-hamilton-q09wcs` until 4.5.4 is merged; main still has handoff #5); nothing else to attach.

---
<sub>Audit: 13/13 sections · 10 rules · 17 corrections · 47 data points · secrets removed: none found (signing passwords are deliberate; the repo is public, see section 12) · generated by active-memory</sub>
