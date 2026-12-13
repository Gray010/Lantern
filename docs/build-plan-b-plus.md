# Build plan B+ (v3.3): sync engine, colour pad, Match wizard, taps win

Status: **planned, not built.** Gray asked for this plan to be started in a new session. One Sonnet build, background; GitHub Actions compiles and tests (never Gradle in the container).
Open before building: the pad's y-axis choice (see item 5) is Claude's pick, not yet confirmed by Gray.

## Why (Gray's answers, 2026-12-13)
- Sync: "Music sync sucks very bad". Every symptom: out of beat, flickery/jumpy, dull/same-y, wrong colours. Bad in every audio setup (phone → BT speaker, phone speaker, mic from other device).
- Lag: taps lag/ignored while a mode/sync runs, also when idle, and on the brightness slider.
- Home colour picker: fiddly, strip ≠ screen ("everything a bit off", no pattern), looks bad. Replace with **square pad + hue bar**.
- Uses: Music sync + all extras (screen colour, scenes, QS tile/notification, effects/Auto/Lab). Did not pick Basics or evening modes.

## Root causes found in the code
| Symptom | Cause | File |
|---|---|---|
| Out of beat / flicker | Beat = full-band RMS `r > avg*1.5`, avg α 0.04, lockout 250 ms. Vocals/hats trigger it, dense mixes miss it | `SyncModes.kt` `Analyzer.feed` |
| Dull / same-y | Bands = 9 Goertzel single frequencies (60/120/200, 500/1000/2000, 4000/8000/12000 Hz, weights 1/2/4) on 1024 samples ≈ 43 Hz resolution | `SyncModes.kt` |
| Wrong colours (sync) | Pulse made by scaling RGB (env 0.45–1.0, `scale(base, env*gain)`), low RGB shifts hue on the LEDs | `SyncModes.kt` `syncFrame` |
| Random jumps | Auto swaps whole preset every 8000 ms | `Runner.kt` `startSync` |
| Late / jittery | Frames only sent on a 50 ms gate; no latency compensation (BT speakers ~150–300 ms behind capture) | `Runner.kt` |
| Taps ignored during sync | Mode frames use the same queue key `"c"` as taps, next frame overwrites the tap | `Runner.push`, `Ble.send` |
| Picker fiddly | Ring is inside `verticalScroll` (MainActivity.kt:144); saturation = drag inward over a dark disc with no gradient; centre tap snaps to white | `HomeScreen.kt` 68–112 |
| Colour pick stops sync | `setColor()` calls `runner.stop()` | `HomeScreen.kt` 121 |

## Sources read (full code, not summaries)
| Source | Licence | Take |
|---|---|---|
| groupmm/real_time_plp `realtimeplp.py` (Meier, Chiu, Müller, TISMIR 2024 7(1):213–227) | MIT, port allowed | beat tracking |
| scottlawsonbc/audio-reactive-led-strip `python/dsp.py`, `visualization.py`, `melbank.py`, `config.py` | MIT | mel bands, gain, common-mode |
| wled/WLED `usermods/audioreactive_v1/audio_reactive.cpp` | EUPL | smoothing + gate numbers only (ideas, no code copy) |

### PLP reference values (exact, from `realtimeplp.py`)
- `BeatActivation`: STFT N=1024, H=512, Hann, `Y = log(1 + 1000·|X|)` (gamma=1000); novelty = sum of half-wave-rectified `diff(Y)`; local average over M=10 past frames; `nov_norm = max(0, nov − la)`.
- `Tempogram`: N_time=6 s at framerate = samplerate/H; Theta = 60..180 BPM step 1 (plan: 70..160 to cut half/double errors); Hann window; **half-window method** (only the left half of the buffer rolls, future = 0); `X[k] = Σ buf·win·exp(−2πi·(Theta[k]/60)·m)`, m = n/framerate.
- `PredominantLocalPulse`: k = argmax |X|; tempo = Theta[k]; ω = (tempo/60)/framerate; phase = −angle(X[k])/(2π); kernel = win·cos(2π(t·ω − phase)); buffer rolls by H=1 frame each step, then kernel overlap-adds. Cursor = N/2 + **lookahead** (frames). Beat = distance to the nearest future peak grew since last frame. `stability = peak_amp / max_peak_amp` (0..1).
- Cost at 44.1 kHz: 86 frames/s; ~121 tempi × ~258 samples ≈ 31k MACs/frame ≈ 2.7 M/s. Precompute cos/sin tables.

### Lawson values (exact)
- `ExpFilter(alpha_decay, alpha_rise)`: `value = α·new + (1−α)·value`, α = rise if new > value else decay.
- Mel: 24 bands, 200–12000 Hz (plan: start at 40 Hz to keep bass), Hamming window, `mel = mel²`.
- `mel_gain` decay 0.01 / rise 0.99 on max of mel; `mel /= mel_gain`; `mel_smoothing` decay 0.5 / rise 0.99.
- Spectrum: `common_mode` decay 0.99 / rise 0.01 (tracks the floor); `r = r_filt(y − common_mode)` (0.2/0.99); `g = |y − prev|`; `b = b_filt(y)` (0.1/0.5). The common-mode subtraction is the anti-"same-y" trick.
- Silence: max |sample| < 1e-7 → black.

### WLED values (exact)
- Band smoothing per ~23 ms cycle: rise `0.75·new + 0.25·avg`; fall `0.17·new + 0.83·avg` (default, ~225 ms to zero).
- Noise gate open when `sampleAvg > 0.25`; gate closed → bands `*= 0.85` per cycle.
- WLED's own docs: its "Peak Detection" is NOT beat detection (same class as Lantern's current detector).

## Build items
**Sync engine** (`SyncModes.kt`, `Runner.kt` startSync, `MusicScreen.kt` sync panel)
1. Own radix-2 FFT (~30 lines, no dependency). AudioRecord read in 512-sample hops into a 1024 Hann window.
2. Mel bands 40 Hz–12 kHz (16–24 bands) → Lawson gain normalisation → WLED rise/fall smoothing → squelch gate (fade to dark, keep existing 2 s silence fade behaviour).
3. Port PLP (activation → tempogram → pulse → beat + stability). If stability < ~0.5 or < ~3 s of music: fall back to flux onsets (activation peaks) with 100 ms lockout.
4. **Delay slider −300…+300 ms** → lookahead frames (1 frame = 512/44100 s ≈ 11.6 ms). Stored in prefs (new key, e.g. `syncDelayMs`, default 0).
5. Schedule the colour send at the predicted beat time instead of the fixed 50 ms gate (keep ≤ 20 sends/s; verified 20/s = 179/179).
6. Keep hue pure; pulse through the strip's brightness command (`7E0001VV00000000EF`). Fallback if brightness at 20/s mixed with colour proves unreliable on the strip: gentle RGB dip (min 0.8).
7. Spectrum mode uses Lawson r/g/b mapping on low/mid/high groups.
8. Auto (`AutoPicker` in `Smart.kt`) changes preset only on a big tempo or energy change, minimum hold ≥ 16 s.
9. Keep `Audio` fields used elsewhere working: `Smart.kt` `DropDetector.feed(now, level, bassAmp)`, `AutoPicker.pick(bpm, energy, bass, treble)`, `Live.kt:53` (rms, bass, mid, treble). Replace `LiveTracker` BPM with the PLP tempo.

**Colour pad** (`HomeScreen.kt`)

10. Replace `ColorRing` with a square pad (x = saturation 0→1, y = **strip brightness** 1→100 — Claude's pick, confirm with Gray first) plus a horizontal hue bar below. Visible gradients, thumb, current hex/RGB readout kept. Pad merges the separate brightness slider (HomeScreen.kt:158).
11. Lock page scroll while a finger is on the pad (consume the drag); throttle sends (latest wins, ≤ 20/s); save prefs on release, not per pixel.
12. Remove `runner.stop()` from `setColor()` during sync; the colour then only sets the base. Scenes keep current behaviour.

**Match wizard** (new screen, entry from Home and Lab)

13. 7 steps: white, red (0°), yellow (60°), green (120°), cyan (180°), blue (240°), magenta (300°). Each step shows the swatch on screen and sends it to the strip; Gray taps ◀ ▶ per channel (red/green/blue, 5 % steps, range 0.5–1.5). No hex typing.
14. Save a correction table (prefs); apply via one central function on every colour sent. Callers to route through it: `HomeScreen.kt` `colorCmd` (57, 121, 183), `Runner.kt` `push` (84) and `sendSaved` (124). Leave `LabScreen.kt` raw test colours (146, 202) uncorrected. Interpolate between neighbouring hue anchors; blend toward the white anchor as saturation drops. Reset button. Do not change `Cmd.color` (pin remap g,b,r and `CmdTest` stay exact).

**Lag**

15. Taps win: any manual colour/brightness from the UI pauses mode/sync frame sends for ~1 s (`Runner`), so the tap is not overwritten.
16. Brightness: throttle while dragging, final value on release.

## Tests (CI, JVM, the outside judge)
- Synthetic 44.1 kHz audio built in the test: 120 BPM kick (60 Hz decaying sine bursts) + white-noise hats on off-beats + a vocal-ish 300–3000 Hz noise bed.
  - After lock (≤ 4 s): every detected beat within **±25 ms** of the true kick; no beats on hats.
  - Tempo change 100 → 128 BPM: re-locks within 4 beats.
  - Silence gap 3 s: zero beats, output fades to dark.
  - lookahead = n frames shifts detected beats earlier by n × 11.6 ms (±1 frame).
  - stability > 0.6 on the steady track.
- FFT: matches a direct DFT on a random block (1e-3).
- Correction table: anchors return their stored gains; midway hue interpolates; saturation 0 returns the white anchor.
- Pad mapping: corners → (sat 0, bright 100), (sat 1, bright 1) etc.
- Existing `CmdTest`, `SyncModesTest`, `SmartTest` updated, not deleted.

## Not in this build
- Idle lag root cause (needs Gray's Tests-tab log: tap 5 colours fast with nothing running, copy log).
- Layout / clutter rework (sync-first Home, extras on a More screen).
- Per-LED / segment control (Pixels setting still unread).

## On-strip check for Gray after install
1. One well-known song, each setup (BT speaker, phone speaker, mic): lights on the kick? Adjust the delay slider for BT.
2. Hats/vocals no longer flicker the strip.
3. Run Match wizard; compare Candle `#ff7a1a`, Lavender `#9b7bff`, Warm white `#ffd6a0` before/after.
4. Tap a colour during sync: strip shows it at once.
