# Lantern

Lantern is an Android app for controlling a Bluetooth LED strip that uses the MELK-OA10 controller. It replaces the official Magic Lantern app and adds music sync, evening effects and scenes.

It talks to the strip directly over Bluetooth and has no internet permission. Audio is analysed live on the phone and never saved.

## Install

You need a phone with Android 13 or newer and Bluetooth LE.

1. Download `lantern.apk` from the [latest release](../../releases/latest).
2. Open it on your phone and allow the install if Android asks.
3. In Lantern, go to Settings > Strip and connection and pair your strip.
4. Go to Home and tap Connect.

New versions install over the old one and keep your settings. Coming from 4.4 or earlier, the signing key has changed: save a backup (Settings > Back up and restore), uninstall, install 4.5 and restore.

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
| Patterns | Plays the controller's moving patterns, with brightness on the beat and speed from the tempo |
| Pulse | New colour on each beat |
| Kick & snare | A colour for each drum, moving to a new pair every 8 kicks |
| Sparkle | Slowly drifting colour with white glints on hi-hats |
| Tempo wash | Glides through your colours at the song's tempo |
| Ember | Slow warm glow that rises with the volume |
| Spectrum | Colour follows bass, mid and treble |
| Beat flash | Bright hit, quick fade |
| Smooth flow | Drifts with the volume |
| Slow beat | New colour every 4 beats, gently |

Auto compares the last few seconds of the song with the last twenty to tell a calm part from a groove, a build-up or a peak; steady kicks also count as a peak. It changes style on a beat when the part changes, and otherwise every 8 to 15 seconds. A drop changes it straight away.

Auto also mixes in the controller's moving patterns, about half the time, choosing only ones close to your sync colours (or the album cover's). A pattern cannot be crossfaded, so it starts and ends with a hard cut. Turn off "Include patterns" on the Music screen to leave them out.

With phone audio, the Light delay slider holds the lights back to match a Bluetooth speaker.

Patterns picks a pattern for each part of the song, or you can lock one.

You can also build your own styles, choose the sync colours, or take them from a photo or the current album cover.

### Lab and Settings

Lab has live audio stats and tools for testing the strip's commands. You can hide it in Settings, where you'll also find startup behaviour, the Quick Settings tile, and backup and restore.

## Permissions

| Permission | Used for |
|---|---|
| Nearby devices | Connecting to the strip |
| Microphone | Music sync |
| Screen capture | Phone audio and screen colour, asked each time you start |
| Notifications | Controls while an effect or sync is running |
| Notification access (optional) | Album cover colours |

## Build

GitHub Actions runs the unit tests and builds the APK on every push, then attaches it to a release. The workflow is in [`build.yml`](.github/workflows/build.yml).

To build it yourself, use JDK 17, Gradle 8.14.3 and the Android SDK with the NDK and CMake:

```bash
gradle testDebugUnitTest assembleRelease
```

This gives an unsigned APK. To sign it, set `LANTERN_KEYSTORE` to a PKCS12 keystore, `LANTERN_KEY_PASSWORD` to its password, and `LANTERN_KEY_ALIAS` to the key's name if it is not `lantern`. In a fork, add the repository secrets `LANTERN_KEY` (the keystore in base64) and `LANTERN_KEY_PASSWORD` (any key alias works); without them the workflow only builds and tests.

The app is written in Kotlin with Jetpack Compose. The code is in [`app/src/main/java/com/gray/lantern`](app/src/main/java/com/gray/lantern), and the strip's commands are documented in [`docs/protocol.md`](docs/protocol.md).

## Credits

Beat detection uses [TarsosDSP](https://github.com/JorenSix/TarsosDSP), and tempo tracking uses [aubio](https://github.com/aubio/aubio). Both are GPL-3.0 and their source is included here. The fonts are Outfit and Inter. Pattern numbers and names come from [lotus-lamp-rs](https://github.com/bombpersons/lotus-lamp-rs) (MIT, Copyright (c) 2026 bombpersons).
