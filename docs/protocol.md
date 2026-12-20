# MELK-OA10 protocol notes (verified)

Device: MELK-OA10, MAC `BE:69:D7:21:C3:03`, service `0xFFF0`, write characteristic `0xFFF3` (write without response, as the official app does).
Every command is 9 bytes: starts `7E`, ends `EF`. Source of truth in code: `app/src/main/java/com/gray/lantern/Cmd.kt` + `CmdTest.kt`.

## Pin order (verified on the strip, 2026-12-12)
Colour slots are rotated in both formats: slot 4 lights **green**, slot 5 **blue**, slot 6 **red**.
To show (r, g, b) send slots (g, b, r). The order is now configurable (Settings, Pin sequence); GBR is the default and the verified one for this strip. The old note "red/blue hand-tests worked" was wrong.

| Colour | Bytes (format 00/00) |
|---|---|
| Red | `7E0005030000FF00EF` |
| Green | `7E000503FF000000EF` |
| Blue | `7E00050300FF0000EF` |

Formats: `00/00` (byte 1 / byte 7, ours) and `07/10` (official app colour picker; `07/20` during phone-mic streaming). Both work; app uses `00/00`.

## Commands
| Function | Bytes | Status |
|---|---|---|
| Colour | `7E000503 s4 s5 s6 00EF` (remapped, above) | works |
| Brightness 0–100 | `7E0001VV00000000EF` | works |
| On / Off | `7E0404F00001FF00EF` / `7E0404000000FF00EF` | works |
| Built-in effect | `7E0503ID06FFFF00EF` | works when sent **alone**; Water 1–3 = 39–41 |
| Effect speed 0–100 | `7E0402SSFFFFFF00EF` | from capture |
| Controller mic on/off | `7E040701FFFFFF00EF` / `7E040700FFFFFF00EF` | from capture |
| Mic effect 0x80–0x87 | `7E0703ID04FFFF00EF` | from capture |
| Mic sensitivity | `7E0406SSFFFFFF00EF` | from capture |
| Clock sync | `7E0783HHMMSSWDFFEF` | from capture, not needed |

## Findings
- Effects did not play when the speed command was sent right after the effect; sending the effect alone works (likely cause, ~60%).
- Capture: the official app sends the effect alone, no prefix or mode switch.
