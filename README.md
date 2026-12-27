# Lantern

Lantern is an Android app for controlling a Bluetooth LED strip that uses the MELK-OA10 controller. It replaces the official Magic Lantern app and adds music sync, evening effects and scenes.

It talks to the strip directly over Bluetooth. The internet is used only to look for updates on GitHub. Audio is analysed live on the phone, never saved and never sent anywhere.

## Install

You need a phone with Android 13 or newer and Bluetooth LE.

1. Download `lantern.apk` from the [latest release](../../releases/latest).
2. Open it on your phone and allow the install if Android asks.
3. In Lantern, go to Settings > Strip and connection and pair your strip.
4. Go to Home and tap Connect.

New versions install over the old one and keep your settings. From 4.5, Lantern looks for them itself (once a day, or from Settings > Updates) and installs one when you tap Update now.

What changed in each version is in the [changelog](app/src/main/assets/CHANGELOG.md).

If red, green and blue come out wrong, open Settings > Colour order and follow the three-step check.

Lantern has only been used with a MELK-OA10. Other controllers may use different commands.

## What it does

### Home

Set the power, brightness and colour. Save colours as presets, or save a scene with the colour, brightness and running effect together. Tap the glow at the top to fill the screen with the current light colour.

### Effects

There are eight evening effects: Candle, Fireplace, Lava lamp, Slow fade, Breathing, Breathing guide, Ocean and Aurora. They keep running with the screen off.

The Patterns page plays the moving, multi-colour patterns built into the controller, picked by name. You can change their speed and direction, and save one in a scene. The controller runs them itself, so their colours can't be changed.

### Music

Lantern can follow the microphone, the audio playing on the phone, or the colours on the screen. Apps with protected video, such as Netflix, show up as black in screen mode.

| Style | What the strip does |
|---|---|
| Auto | Picks a style to suit the music |
| Patterns | Plays the controller's moving patterns, changing their colour on the beat and turning them round now and then, with speed from the tempo |
| Pulse | New colour on each beat |
| Kick & snare | A colour for each drum, moving to a new pair every 8 kicks |
| Sparkle | Slowly drifting colour with white glints on hi-hats |
| Tempo wash | Glides through your colours at the song's tempo |
| Ember | Slow warm glow that rises with the volume |
| Spectrum | Colour follows bass, mid and treble |
| Beat flash | Bright hit, quick fade |
| Smooth flow | Drifts with the volume |
| Slow beat | New colour every 4 beats, gently |
| Harmony | Colour follows the chords, shaded by the melody, with a dip on the beat |

Auto listens to the kick, the drum hits and the bass to tell a calm part from a groove, a build-up or a peak; loudness decides only when there is hardly any kick. It has no timer: it changes style when the part changes or the music itself does (new notes or a new balance of bass and treble), on beat 1 of the bar when it can tell. A drop changes it straight away. "Keep this" holds the current style. The Energy slider sets how easily it reaches a peak.

"Tune" in the Styles gallery sets which parts of a song Auto uses a built-in style in, how often its colour changes, how far its brightness dips and how fast it fades. Your own styles have the same settings.

Auto also mixes in the controller's moving patterns, about half the time, choosing only ones close to your sync colours (or the album cover's). A pattern cannot be crossfaded, so it starts and ends with a hard cut. Turn off "Include patterns" on the Music screen to leave them out.

With phone audio, the Light delay slider holds the lights back to match a Bluetooth speaker.

Patterns picks a pattern for each part of the song, or you can lock one: it keeps the movement and changes colour on the beat. "Pattern colour changes" sets how often: every 4 beats (Slower), 2 (Normal) or 1 (Faster; 2 on fast songs or before the tempo is known). Patterns stay at your brightness. You can also turn off flashing patterns at peaks.

You can also build your own styles, choose the sync colours, or take them from a photo or the current album cover.

### Lab and Settings

Lab has live audio stats and tools for testing the strip's commands. You can hide it in Settings, where you'll also find startup behaviour, updates, the Quick Settings tile, and backup and restore.

## Permissions

| Permission | Used for |
|---|---|
| Nearby devices | Connecting to the strip |
| Microphone | Music sync |
| Screen capture | Phone audio and screen colour, asked each time you start |
| Notifications | Controls while an effect or sync is running |
| Notification access (optional) | Album cover colours |
| Internet and installing apps | Looking for Lantern updates on GitHub and installing them |

## Build

GitHub Actions runs the unit tests and builds the APK on every push, then attaches it to a release. The workflow is in [`build.yml`](.github/workflows/build.yml).

To build it yourself, use JDK 17, Gradle 8.14.3 and the Android SDK with the NDK and CMake:

```bash
gradle testDebugUnitTest assembleRelease
```

The app is written in Kotlin with Jetpack Compose. The code is in [`app/src/main/java/com/gray/lantern`](app/src/main/java/com/gray/lantern), and the strip's commands are documented in [`docs/protocol.md`](docs/protocol.md).

## Credits

Beat detection uses [TarsosDSP](https://github.com/JorenSix/TarsosDSP), and tempo tracking uses [aubio](https://github.com/aubio/aubio). Both are GPL-3.0 and their source is included here. The fonts are Outfit and Inter. Pattern numbers and names come from [lotus-lamp-rs](https://github.com/bombpersons/lotus-lamp-rs) (MIT, Copyright (c) 2026 bombpersons).
