# Pattern library: design

Approved by Gray 2026-12-23. Next: `docs/superpowers/plans/2026-12-23-pattern-library.md`.

## Why
Gray asked for per-LED control. This controller almost certainly can't do it (evidence below), so he chose the closest thing that needs no new hardware: the controller's own multi-colour moving patterns, picked by name instead of by number in Lab.

## Goals
- A **Patterns** page inside Effects: groups, tiles, a direction switch and a speed slider.
- All 213 pattern numbers reachable from 117 tiles; a forward/back or open/close pair shares one tile.
- Tap plays. Stop returns to the saved colour.
- A reconnect or app restart resends the pattern, not the saved colour.
- Scenes can store a pattern.

## Not in this build
- Per-LED control, custom patterns, or changing a pattern's colours (no known command).
- Patterns in music sync: a separate follow-up, see the end.
- Favourites (scenes cover it), search, animated previews.

## It has failed if
- A tile's name says one colour and the strip shows another.
- A pattern vanishes when the app reconnects.
- The eight evening effects or music sync behave differently.

## Constraints
- Command: `Cmd.effect(id)` = `7E0503ID06FFFF00EF`, already in the app. No new commands.
- **Never send speed straight after a pattern**: patterns did not play when that was tried. Speed goes out only when the slider moves.
- No new permission or dependency. The controller runs the pattern, so no service or wake lock.
- UI follows the 4.0 redesign: existing `PageHead`, `Pill`, `Segmented`, `StripeTile`, `Labeled`, `GSlider`.
- Rules 9 and 10: a Sonnet subagent builds; only GitHub Actions compiles and tests.

## Approaches
| Way | Trade-off | |
|---|---|---|
| Patterns page in Effects, pairs folded | Some work; easy to browse | **Picked** |
| One flat list of 213 | Simplest page; painful to scroll | No |
| Polish the Lab explorer | Least work; still picking by number | No |

## Behaviour
- Groups: Water, Flow, Tails, Running, Fades, Open & close, More. Strobes and jumps are only in More.
- The switch reads Forward / Back, or Close / Open in Open & close. Flipping it while a pattern with two directions plays, replays that pattern the other way.
- Previews show a pattern's colours, not its movement.
- Playing a pattern stops any evening effect or sync. Starting one of those, or picking a colour, ends the pattern.
- `Runner.running` stays null during a pattern: there is no phone-side work, so the idle disconnect still applies.

## Evidence
- Pattern list: [lotus-lamp-rs](https://github.com/bombpersons/lotus-lamp-rs) (MIT), built against a MELK-OA10; names come from the official Lotus Lamp X app. Our Water 1–3 (39–41) are water patterns there too.
- Same project: "Per-pixel control is not available"; DIY commands `0x32`–`0x34`, `0x39`, `0x40`, `0x58` had no effect. It does not say how that was tested.
- The source calls 0xB2 and 0xB4 by names that don't match their forward halves (0xB1, 0xB3). We use the forward names; unconfirmed on the strip.

## Colour check (done)
**Colour check.** The strip's pins are rotated (GBR), so named colours may be rotated too. Gray plays 30, 28 and 26 in Lab's effect explorer.

| Number | Official name | If names are right | If rotated like our pins |
|---|---|---|---|
| 30 | Blue tail back | blue | red |
| 28 | Green tail back | green | blue |
| 26 | Red tail back | red | green |

Result, 2026-12-23: **names are right**. Gray saw blue, green and red, so the official names and colours are used as they are.

## Unverified, check on the strip after the build
- Speed affects patterns. (Brightness does: Gray saw pattern 39 dim with the Home slider, 2026-12-23.)
- A pattern keeps running after Bluetooth disconnects.
- A pattern comes back after power off and on.
- A pattern still plays when brightness is sent just before it (reconnect does this).

## Follow-up: patterns with music
Possible routes, neither designed yet:
1. The controller's own mic effects (`Cmd.micFx`, 0x80–0x87): they react to sound through the controller's microphone, with no phone audio.
2. Lantern plays a pattern and drives brightness on beats, speed with energy, and a new pattern on section changes or drops. Brightness is confirmed to dim pattern 39 (2026-12-23); fast beat-rate changes and speed are still untested.

The pattern's movement itself can't be locked to the beat, and its colours can't follow the sync palette.
