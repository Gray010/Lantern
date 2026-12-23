# Patterns with music: design

Approach and "both" picking approved by Gray 2026-12-23. Next: `docs/superpowers/plans/2026-12-23-music-patterns.md`.

## Why
Music sync paints the whole strip one colour at a time. Gray wants the controller's moving, multi-colour patterns to follow music too.

## Goals
- One new Music style, **Patterns**, second in the list after Auto. Works with mic and phone audio.
- Lantern picks a pattern for each part of the song, or Gray locks one.
- Brightness pulses on beats; speed follows the tempo.

## Not in this build
- Patterns inside Auto, or in custom styles.
- The lock saved in scenes (a scene stores only the style, as today).
- Sync colours or album art for this style: pattern colours are fixed.
- Movement locked to the beat: the controller has no command for it.

## It has failed if
- A pattern change sometimes doesn't start.
- The strip is left dim, or on a pattern, after stopping or switching to another style.
- Auto or any existing style behaves differently.

## Approaches
| Way | Trade-off | |
|---|---|---|
| Its own style in Music | Hard cuts between patterns; existing styles untouched | **Picked** |
| Mixed into Auto | Nothing to choose; jumps between sync colours and fixed ones | No |
| Controller's mic effects | Least work; no phone audio, drops or Auto | No |

## Behaviour

| Section (from `AutoDj`) | Patterns | Speed |
|---|---|---|
| Calm | Water, Fades | 25 |
| Groove | Flow, Tails | 30 at 70 BPM to 70 at 180 BPM; 50 if the BPM is unknown |
| Build-up | Running | 40, climbing to 90 |
| Peak | race, flush and wave from More | 90 |

- **Never picked by Lantern:** strobes, jumps, marquees, energy, Magic, Auto play. Any of them can still be locked by hand.
- **When it changes:** `AutoDj` as it is. On a beat: every 32 beats (8 to 15 s, never over 16 s), sooner when the section changes. Never the same pattern twice running; at once on a drop. Always the forward direction.
- **Brightness:** a share of Gray's own setting: `0.3 + 0.7 * max(flash, share * level)`. `flash` is 1 on a beat or drop and falls to 0 in 300 ms. `share` is 0.25 while beats come and rises to 0.7 between 1 and 2 s after the last one. After 2 s of silence it fades to 1%.
- **After a pattern change:** brightness goes to full just before the pattern is sent, then no brightness or speed for **400 ms**. Reason: a pattern did not play when speed followed straight after it. 400 ms is a starting guess to tune on the strip. During silence the brightness stays faded.
- **Speed:** rounded to 5, at most one change a second.
- **Drop detection's white burst** does not apply: a white colour command would end the pattern. The drop is a full-brightness hit plus a new pattern.
- **Locked:** the pattern stays; brightness and speed still follow the music.
- **Leaving** (stop, or another style): brightness and pattern speed return to Gray's settings.
- **Reconnect while running:** the pattern is sent again.

## Screen
With Patterns selected, the sync colour dots and the album art and photo buttons are replaced by:

```
Pattern                              Choose
[ Lantern picks | Locked ]
Changes with the song      (or the locked pattern's name)
```

- **Locked** keeps what is playing now; if nothing is playing, 7-colour water.
- **Choose** opens the same groups, direction switch and tiles as the Effects page. Tapping a tile locks it.

## Unverified, check on the strip
- 400 ms is long enough for every pattern to start.
- Beat-rate brightness changes look smooth on a moving pattern. (The slider test looked fine.)
- A higher speed number means faster.
- **Whether the controller saves brightness to its own memory on every change.** If it does, beat-rate writes could wear that memory over time. Check before the build: set brightness to 20%, wait 10 s, unplug the strip, plug it back in without opening Lantern. Result, 2026-12-23: **still dim**, so it seems to save. Two gaps: Lantern may have reconnected in the background and sent 20% again, and the 10 s wait can't tell "saves every change" from "saves once things settle".
- **Gray skipped the deciding test (2026-12-23): build as designed.** This style sends brightness instead of colour, at most at the rate music sync already sends colour, so it should not write more often than today. Whether the controller saves every change stays unknown.
- The test, if it is ever needed: set 100%, wait 10 s, set 20%, unplug within a second, turn the phone's Bluetooth off, plug back in.
  - Bright: a quick change isn't saved, so streaming brightness is reasonable. The design stands.
  - Dim: it saves at once. Then drop the beat pulse (patterns and speed only), and look at the existing music sync and evening effects too: they already send colour 10-20 times a second. Pulsing "only on beats" would not fix this: it is still about 4 writes a second at 120 BPM.
