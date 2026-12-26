@file:OptIn(ExperimentalLayoutApi::class)

package com.gray.lantern

import android.os.BatteryManager
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.LocalContext
import kotlin.math.sqrt
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Canvas
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val LAB_MIXES = listOf(
    "Red" to 0xFF0000, "Green" to 0x00FF00, "Blue" to 0x0000FF, "White" to 0xFFFFFF,
    "Yellow" to 0xFFFF00, "Orange" to 0xFF8000, "Pink" to 0xFF8080, "Cyan" to 0x00FFFF,
)

@Composable
private fun Hex(o: Int, cur: Int, pick: (Int) -> Unit) = Pill("%02X".format(o), o == cur, { pick(o) })

@Composable
private fun ColourLab(ble: Ble) {
    var b1 by remember { mutableIntStateOf(0x07) }
    var b7 by remember { mutableIntStateOf(0x10) }
    var shown by remember { mutableStateOf<Color?>(null) }
    var shownText by remember { mutableStateOf("Nothing sent yet") }
    var key by remember { mutableStateOf<String?>(null) } // "fmt XX/YY NAME RRGGBB" of the last send

    // raw: r/g/b are the slot bytes, not a colour, so no preview.
    fun lab(f1: Int, f7: Int, name: String, r: Int, g: Int, b: Int, raw: Boolean = false) {
        val rgb = "%02X%02X%02X".format(r, g, b)
        val fmt = "%02X/%02X".format(f1, f7)
        ble.send("lab", if (raw) Cmd.rawFmt(f1, f7, r, g, b) else Cmd.colorFmt(f1, f7, r, g, b))
        key = "fmt $fmt $name $rgb"
        ble.note("LAB sent $key")
        shown = if (raw) null else Color(r, g, b)
        shownText = "Sent: $name $rgb · format $fmt"
    }

    @Composable
    fun PinRow(label: String, f1: Int, f7: Int) {
        T(label, 13)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            listOf("Slot R" to 0xFF0000, "Slot G" to 0x00FF00, "Slot B" to 0x0000FF).forEach { (name, rgb) ->
                Pill(name, true, { lab(f1, f7, name, rgb shr 16 and 0xFF, rgb shr 8 and 0xFF, rgb and 0xFF, raw = true) }, Modifier.weight(1f))
            }
        }
    }

    T("Find the correct colour format. Do step 1 first: if any pin is wrong, stop and copy the log.", 12, Dim)
    Box(Modifier.fillMaxWidth().height(70.dp).background(shown ?: Fill, RoundedCornerShape(16.dp)).border(1.dp, Edge, RoundedCornerShape(16.dp)))
    T(shownText, 13, Dim)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Match", true, { ble.note("LAB $key: match") }, enabled = key != null)
        Pill("Off", false, { ble.note("LAB $key: off") }, enabled = key != null)
    }
    Cap("STEP 1 · PIN CHECK")
    PinRow("Old 00/00", 0x00, 0x00)
    PinRow("Magic Lantern 07/10", 0x07, 0x10)
    Cap("STEP 2 · FORMAT")
    T("Byte 1", 12, Dim)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(0x00, 0x07).forEach { Hex(it, b1) { v -> b1 = v } } }
    T("Byte 7", 12, Dim)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(0x00, 0x10, 0x20).forEach { Hex(it, b7) { v -> b7 = v } } }
    T("Format: %02X/%02X".format(b1, b7), 13, bold = true)
    Cap("STEP 3 · MIXES")
    LAB_MIXES.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
            row.forEach { (name, rgb) ->
                val r = rgb shr 16 and 0xFF; val g = rgb shr 8 and 0xFF; val b = rgb and 0xFF
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Dot(Color(r, g, b), name, { lab(b1, b7, name, r, g, b) })
                    T(name, 11, Dim)
                }
            }
        }
    }
    Cap("STEP 4 · RED RAMP")
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        listOf(0x20, 0x40, 0x80, 0xC0, 0xFF).forEach { v -> Pill("%02X".format(v), false, { lab(b1, b7, "Red ramp %02X".format(v), v, 0, 0) }, Modifier.weight(1f)) }
    }
}

@Composable
private fun Info(ble: Ble) {
    T("Lists every characteristic and whether FFF3 takes write with/without response; finds any channel that reports state back.", 12, Dim)
    T(if (ble.connected) ble.gattTable else "Connect first.", 11, Dim, mono = true)
    Pill("Listen for notifications", true, { ble.listen() }, enabled = ble.connected)
}

@Composable
private fun WriteType(ble: Ble, store: Store) {
    T("If taps still get dropped, compare which write type is reliable.", 12, Dim)
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf("Auto" to Ble.WRITE_AUTO, "With response" to Ble.WRITE_WITH_RESPONSE, "Without" to Ble.WRITE_NO_RESPONSE)
            .forEach { (label, mode) -> Pill(label, ble.writeMode == mode, { ble.writeMode = mode; store.writeMode = mode }) }
    }
}

@Composable
private fun SendRate(ble: Ble) {
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    T("Evening modes stream colours; finds the fastest rate the controller confirms without drops.", 12, Dim)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(5, 10, 20).forEach { n ->
            Pill("$n/s", false, {
                running = true
                scope.launch {
                    ble.resetStats()
                    var asked = 0
                    val t0 = SystemClock.elapsedRealtime()
                    while (SystemClock.elapsedRealtime() - t0 < 10_000) {
                        ble.send("rate", if (asked++ % 2 == 0) Cmd.color(255, 90, 10) else Cmd.color(255, 150, 50))
                        delay(1000L / n)
                    }
                    delay(1500)
                    val avg = if (ble.ok > 0) ble.latencySum / ble.ok else 0
                    result = "$n/s for 10 s: asked $asked, written ${ble.sent}, confirmed ${ble.ok}, failed ${ble.failed}, avg $avg ms"
                    ble.note(result)
                    running = false
                }
            }, enabled = !running)
        }
    }
    if (result.isNotEmpty()) T(result, 12, Dim, mono = true)
}

@Composable
private fun Effects(ble: Ble, store: Store) {
    var fx by remember { mutableIntStateOf(store.fx) }
    var fspeed by remember { mutableIntStateOf(store.fspeed) }
    fun step(d: Int) { fx = (fx + d).coerceIn(0, 255); store.fx = fx; ble.send("e", Cmd.effect(fx)) }
    val fxName = "Effect $fx (0x${"%02X".format(fx)})"
    T("Maps effect numbers 0–255 (command from the capture; 39–41 = Water 1–3, 144 unconfirmed).", 12, Dim)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("◀", false, { step(-1) })
        T("$fx (0x${"%02X".format(fx)})", 18, mono = true)
        Pill("▶", false, { step(1) })
        Pill("Play", true, { ble.send("e", Cmd.effect(fx)) })
    }
    Labeled("Speed", "$fspeed") { GSlider(fspeed.toFloat(), 0f..100f, "Effect speed") { fspeed = it.toInt(); store.fspeed = fspeed; ble.send("sp", Cmd.speed(fspeed)) } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Worked", true, { ble.note("$fxName: worked") })
        Pill("Nothing", false, { ble.note("$fxName: nothing") })
    }
}

@Composable
private fun ControllerMic(ble: Ble, store: Store) {
    var csens by remember { mutableIntStateOf(store.csens) }
    T("Confirms the captured mic commands.", 12, Dim)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("On", true, { ble.send("m", Cmd.mic(true)) })
        Pill("Off", false, { ble.send("m", Cmd.mic(false)) })
    }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        listOf("Energic", "Rhythm", "Spectrum", "Rolling").let { it + it }.forEachIndexed { i, n ->
            Pill("$n ${i / 4 + 1}", false, { ble.send("mf", Cmd.micFx(0x80 + i)) })
        }
    }
    Labeled("Sensitivity", "$csens") { GSlider(csens.toFloat(), 0f..100f, "Controller mic sensitivity") { csens = it.toInt(); store.csens = csens; ble.send("s", Cmd.sens(csens)) } }
}

@Composable
private fun RawHex(ble: Ble) {
    var raw by remember { mutableStateOf("") }
    val known = listOf(
        "On" to Cmd.on(), "Off" to Cmd.off(),
        "Red" to Cmd.color(255, 0, 0), "Green" to Cmd.color(0, 255, 0), "Blue" to Cmd.color(0, 0, 255),
        "Red (ML 07/10)" to Cmd.colorFmt(7, 0x10, 255, 0, 0), "Brightness 50" to Cmd.bright(50),
        "Effect 39 Water 1" to Cmd.effect(39), "Speed 50" to Cmd.speed(50),
        "Controller mic on" to Cmd.mic(true), "Controller mic off" to Cmd.mic(false),
        "Mic effect 0x80" to Cmd.micFx(0x80), "Mic sensitivity 50" to Cmd.sens(50),
    )
    T("Tap to fill (does not send):", 12, Dim)
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { known.forEach { (n, b) -> Pill(n, false, { raw = Cmd.hex(b) }) } }
    OutlinedTextField(
        raw, { raw = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(24.dp),
        label = { T("7E 00 ... EF", 12, Dim) }, textStyle = TextStyle(color = Frost, fontFamily = MonoFont),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Cyan, unfocusedBorderColor = Edge, cursorColor = Cyan, focusedTextColor = Frost, unfocusedTextColor = Frost),
    )
    Pill("Send", true, {
        val b = Cmd.parseHex(raw)
        if (b == null) ble.note("✗ not hex")
        else {
            if (b.size != 9) ble.note("⚠ ${b.size} bytes, controller commands are 9")
            ble.send("raw" + System.nanoTime(), b)
        }
    })
}

// Byte stepper: the arrows step by 1, hold for 16.
@Composable
private fun ByteCell(v: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    Column(modifier, Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp, 40.dp).press({ onChange((v + 1) and 255) }, { onChange((v + 16) and 255) }).semantics { contentDescription = "Increase byte, hold for 16" }, Alignment.Center) { T("▲", 14, Cyan) }
        T("%02X".format(v), 16, mono = true, bold = true)
        Box(Modifier.size(48.dp, 40.dp).press({ onChange((v - 1) and 255) }, { onChange((v - 16) and 255) }).semantics { contentDescription = "Decrease byte, hold for 16" }, Alignment.Center) { T("▼", 14, Cyan) }
    }
}

// The pixel / segment commands are unknown, so nothing is seeded except an empty frame: build a command byte by byte,
// send it, and log whether the strip did anything, like the effect explorer.
@Composable
private fun PixelProbe(ble: Ble) {
    val templates = remember { mutableStateListOf(listOf(0x7E, 0, 0, 0, 0, 0, 0, 0, 0xEF)) }
    var i by remember { mutableIntStateOf(0) }
    val cur = templates[i]
    val hex = Cmd.hex(ByteArray(9) { cur[it].toByte() })
    T("Pixel count and per-segment commands are unknown. Edit the bytes, send one frame, log what the strip did. Nothing here is a known command.", 12, Dim)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("◀", false, { i = (i - 1 + templates.size) % templates.size })
        T("Template ${i + 1}/${templates.size}", 14)
        Pill("▶", false, { i = (i + 1) % templates.size })
        Pill("Copy", false, { templates.add(cur); i = templates.lastIndex })
    }
    listOf(0..4, 5..8).forEach { r ->
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
            r.forEach { b -> ByteCell(cur[b], Modifier) { v -> templates[i] = cur.toMutableList().also { it[b] = v } } }
        }
    }
    T(hex.chunked(2).joinToString(" "), 13, Dim, mono = true)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Send", true, { ble.send("probe" + System.nanoTime(), ByteArray(9) { cur[it].toByte() }) })
        Pill("Worked", false, { ble.note("PROBE $hex: worked") })
        Pill("Nothing", false, { ble.note("PROBE $hex: nothing") })
    }
}

// Does a pattern still change if brightness follows it closely? 469 ms = one beat at 128 BPM.
@Composable
private fun GapTest(ble: Ble, runner: Runner) {
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf<Int?>(null) } // the gap of the finished run, until answered
    T("16 changes between Red and Blue running, 469 ms apart, with brightness sent the chosen gap after each. Watch the strip.", 12, Dim)
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        listOf(400, 300, 200, 100, 0).forEach { gap ->
            Pill("$gap ms", false, {
                running = true; done = null
                scope.launch {
                    try {
                        runner.stop()
                        if (!runner.powered) runner.setPower(true)
                        delay(500)
                        repeat(16) { i ->
                            if (runner.running != null) return@launch
                            ble.send("c", Cmd.effect(if (i % 2 == 0) 0x59 else 0x5D))
                            delay(gap.toLong())
                            ble.send("b", Cmd.bright(if (i % 2 == 0) 40 else 80))
                            delay(469L - gap)
                        }
                        done = gap
                    } finally { // also when the card is closed half way
                        if (runner.running == null) runner.sendSaved()
                        running = false
                    }
                }
            }, enabled = ble.connected && !running)
        }
    }
    done?.let { gap ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Every change worked", "Some were missed").forEach { verdict ->
                Pill(verdict, false, { ble.note("GAP $gap ms: ${verdict.lowercase()}"); done = null })
            }
        }
    }
}

@Composable
private fun SpeedBattery(ble: Ble) {
    val activity = LocalContext.current as ComponentActivity
    T("Press Start, use the app, come back and press Stop. Unplug the charger first.", 12, Dim)
    Pill(if (Measure.on) "Stop" else "Start", true, {
        if (Measure.on) ble.note(Measure.stop())
        else Measure.start(activity.window, activity.getSystemService(BatteryManager::class.java))
    })
    if (Measure.result.isNotEmpty()) T(Measure.result, 12, Dim, mono = true)
}

private class Exp(val id: String, val name: String, val sub: String, val brush: Brush, val glow: Color)

private fun solid(c: Color) = Brush.linearGradient(listOf(c, c))

private val EXPS = listOf(
    Exp("colour", "Colour lab", "Pin check, formats, mixes, ramps", Brush.sweepGradient(listOf(Color(0xFFFF0040), Color(0xFF3DFF6A), Color(0xFF3A5BFF), Color(0xFFFF0040))), Cyan.copy(alpha = 0.3f)),
    Exp("info", "Controller info", "Characteristics, notifications", solid(Color(0xFF8A7CFF)), Color(0xFF8A7CFF)),
    Exp("fx", "Effect explorer", "IDs 0–255 · ◀ ▶ · Worked / Nothing", solid(Indigo), Indigo),
    Exp("mic", "Controller mic", "On/off · effects 0x80–0x87 · sensitivity", solid(Cyan), Cyan),
    Exp("rate", "Send rate test", "Writes per second, failures, delay", solid(Magenta), Magenta),
    Exp("gap", "Pattern gap test", "How soon after a pattern brightness may follow", solid(Indigo), Indigo),
    Exp("meter", "Speed and battery", "Frame times and battery current", solid(Cyan), Cyan),
    Exp("write", "Write type", "With / without response", solid(Color(0xFF3A5BFF)), Color(0xFF3A5BFF)),
    Exp("probe", "Pixel / segment probe", "Byte steppers · Send · Worked / Nothing", solid(Color(0xFF3DFF6A)), Color(0xFF3DFF6A)),
    Exp("raw", "Raw hex", "Tap-to-fill list of known commands", solid(Color(0xFFFF8A00)), Color(0xFFFF8A00)),
)

@Composable
private fun Meter(name: String, frac: Float, value: String, color: Color) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        T(name, 12, Dim, modifier = Modifier.weight(1f))
        Box(Modifier.weight(3f).height(8.dp).background(Frost.copy(alpha = 0.1f), RoundedCornerShape(4.dp))) {
            Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).height(8.dp).background(color, RoundedCornerShape(4.dp)))
        }
        T(value, 12, mono = true, align = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Stat(k: String, v: String, modifier: Modifier) {
    Column(modifier.background(Frost.copy(alpha = 0.05f), RoundedCornerShape(12.dp)).border(1.dp, Frost.copy(alpha = 0.1f), RoundedCornerShape(12.dp)).padding(8.dp)) {
        T(k, 10, Dim, maxLines = 1)
        T(v, 13, mono = true, maxLines = 1)
    }
}

// Live numbers from music and screen sync.
@Composable
private fun MusicStats(ble: Ble, runner: Runner) {
    val live = runner.live
    val stats = ble.stats
    Glass {
        Cap("MUSIC STATS")
        T("Sending #%06X · level %d%% · strip %d%% · %d BPM%s".format(runner.light, (live.level * 100).toInt(), runner.bright, live.bpm, if (live.beat) " ●" else ""), 12, mono = true)
        Canvas(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, Edge, RoundedCornerShape(8.dp))) {
            val w = size.width / 40
            val h = live.history
            for (i in 0 until 40) drawRect(if (i < 40 - h.size) Color(0xFF050310) else Color(h[i - (40 - h.size)] or (0xFF shl 24)), Offset(i * w, 0f), Size(w + 1f, size.height))
        }
        Meter("Volume", (live.dbfs + 60f) / 60f, "%.0f dB".format(live.dbfs), Frost)
        Meter("Bass", sqrt(live.bass), "%.2f".format(live.bass), Magenta)
        Meter("Mid", sqrt(live.mid), "%.2f".format(live.mid), Indigo)
        Meter("Treble", sqrt(live.treble), "%.2f".format(live.treble), Cyan)
        listOf(
            listOf("Auto-gain" to "×%.1f".format(live.gain), "Peak" to "%.2f".format(live.peak), "Silence" to "%.1f s".format(live.silence)),
            listOf("Source" to live.src.ifEmpty { "—" }, "Frames" to "${live.fps}/s", "Beats" to "${live.beats}"),
            listOf("Sends" to "${stats.perSec}/s", "Written" to "${stats.written}", "Failed" to "${stats.failed}"),
            listOf("BLE delay" to "${stats.delayMs} ms", "RSSI" to if (stats.rssi == 0) "—" else "${stats.rssi}", "Reconnects" to "${stats.reconnects}"),
        ).forEach { r -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { r.forEach { (k, v) -> Stat(k, v, Modifier.weight(1f)) } } }
        T("Last write: ${stats.lastHex.chunked(2).joinToString(" ").ifEmpty { "—" }}", 11, Dim, mono = true)
    }
}

@Composable
fun LabScreen(ble: Ble, store: Store, runner: Runner) {
    val clipboard = LocalClipboardManager.current
    var open by remember { mutableStateOf<String?>(null) }
    PageHead("Lab")
    T("Experiments. Run one, then copy the log to Claude.", 13, Dim)
    Column(Modifier.fillMaxWidth().glass().animateContentSize(motion()).padding(vertical = 4.dp)) {
        EXPS.forEach { e ->
            val on = open == e.id
            Row(
                Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).press({ open = if (on) null else e.id })
                    .semantics { contentDescription = "${e.name}. ${if (on) "Expanded" else "Collapsed"}" }.padding(16.dp, 12.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Box(Modifier.size(34.dp).shadow(10.dp, RoundedCornerShape(11.dp), ambientColor = e.glow, spotColor = e.glow).background(e.brush, RoundedCornerShape(11.dp)))
                Column(Modifier.weight(1f)) { T(e.name, 15); T(e.sub, 12, Dim) }
                T(if (on) "⌄" else "›", 18, Dim)
            }
            if (on) Column(Modifier.fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (e.id) {
                    "colour" -> ColourLab(ble)
                    "info" -> Info(ble)
                    "fx" -> Effects(ble, store)
                    "mic" -> ControllerMic(ble, store)
                    "rate" -> SendRate(ble)
                    "write" -> WriteType(ble, store)
                    "gap" -> GapTest(ble, runner)
                    "meter" -> SpeedBattery(ble)
                    "probe" -> PixelProbe(ble)
                    else -> RawHex(ble)
                }
            }
        }
    }
    MusicStats(ble, runner)
    Glass {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Cap("LOG")
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Pill("Copy", true, { clipboard.setText(AnnotatedString(ble.log.reversed().joinToString("\n"))) })
                Pill("Clear", false, { ble.log.clear() })
            }
        }
        ble.log.take(40).forEach { T(it, 11, Dim, mono = true) }
    }
}
