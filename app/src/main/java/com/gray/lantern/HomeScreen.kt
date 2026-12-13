@file:OptIn(ExperimentalLayoutApi::class)

package com.gray.lantern

import android.graphics.Color as AColor
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

fun colorCmd(hex: String): ByteArray {
    val c = AColor.parseColor(hex)
    return fixedColor(AColor.red(c), AColor.green(c), AColor.blue(c))
}

fun hsvHex(h: Float, s: Float) = "#%06X".format(AColor.HSVToColor(floatArrayOf(h, s, 1f)) and 0xFFFFFF)

fun hexColor(hex: String) = Color(AColor.parseColor(hex))

fun hexRgb(hex: String) = AColor.parseColor(hex).let { rgbF(AColor.red(it), AColor.green(it), AColor.blue(it)) }

private val HUES = List(13) { Color.hsv(it * 30f, 1f, 1f) }

private val HUES = List(13) { Color.hsv(it * 30f, 1f, 1f) }

// Finger tracking that eats every event, so the page's verticalScroll never sees the drag. fx/fy are 0..1 inside the box.
private fun Modifier.touch(onMove: (Float, Float, Boolean) -> Unit) = pointerInput(Unit) {
    awaitEachGesture {
        val d = awaitFirstDown(); d.consume()
        onMove((d.position.x / size.width), (d.position.y / size.height), false)
        while (true) {
            val c = awaitPointerEvent().changes.first()
            c.consume()
            val up = !c.pressed
            onMove((c.position.x / size.width).coerceIn(0f, 1f), (c.position.y / size.height).coerceIn(0f, 1f), up)
            if (up) break
        }
    }
}

// Pad: x = saturation, y = strip brightness. Hue bar underneath.
@Composable
private fun ColorPad(hue: Float, sat: Float, bright: Int, hex: String, name: String, onPad: (Float, Int, Boolean) -> Unit, onHue: (Float, Boolean) -> Unit) {
    val col = hexColor(hex)
    val pure = Color.hsv(hue, 1f, 1f)
    val thumb = 28.dp
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(22.dp)).border(1.dp, Edge, RoundedCornerShape(22.dp))
                .semantics { contentDescription = "Colour pad. $name, saturation ${(sat * 100).roundToInt()} percent, brightness $bright percent" }
                .touch { fx, fy, up -> onPad(padSat(fx), padBright(fy), up) },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.horizontalGradient(listOf(Color.White, pure)))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                drawCircle(col, thumb.toPx() / 2, Offset(sat * size.width, padY(bright) * size.height))
                drawCircle(Frost, thumb.toPx() / 2, Offset(sat * size.width, padY(bright) * size.height), style = Stroke(3.dp.toPx()))
            }
        }
        Box(
            Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(18.dp))
                .semantics { contentDescription = "Hue bar, ${hue.roundToInt()} degrees" }
                .touch { fx, _, up -> onHue(fx.coerceIn(0f, 1f) * 360f, up) },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.horizontalGradient(HUES))
                val x = hue / 360f * size.width
                drawCircle(Frost, 15.dp.toPx(), Offset(x, size.height / 2), style = Stroke(3.dp.toPx()))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).shadow(12.dp, CircleShape, ambientColor = col, spotColor = col).background(col, CircleShape))
            Column {
                T(name, 16, head = true)
                val c = AColor.parseColor(hex)
                T("$hex · ${AColor.red(c)} ${AColor.green(c)} ${AColor.blue(c)} · $bright%", 12, Dim, mono = true)
            }
        }
    }
}

@Composable
fun HomeScreen(ble: Ble, store: Store, runner: Runner, ui: Ui) {
    val init = remember { FloatArray(3).also { AColor.colorToHSV(AColor.parseColor(store.color), it) } }
    var hue by remember { mutableFloatStateOf(init[0]) }
    var sat by remember { mutableFloatStateOf(init[1]) }
    var hex by remember { mutableStateOf(store.color) }
    val presets = remember { mutableStateListOf(*store.presets.toTypedArray()) }

    // Sync keeps running: the tap wins for ~1 s (runner.tap) and the colour is saved as the new static colour.
    fun setColor(h: String, save: Boolean = true) { hex = h; if (save) store.color = h; runner.tap(); ble.send("c", colorCmd(h)) }
    var lastSend by remember { mutableLongStateOf(0L) } // pad sends are throttled to 20/s, latest wins; release always sends
    fun due(final: Boolean) = (final || SystemClock.elapsedRealtime() - lastSend >= 50).also { if (it) lastSend = SystemClock.elapsedRealtime() }
    fun apply(c: String) {
        val f = FloatArray(3).also { AColor.colorToHSV(AColor.parseColor(c), it) }
        hue = f[0]; sat = f[1]; setColor(c)
    }

    val live = ble.connected
    val link = if (live) "Connected" + if (ble.stats.rssi != 0) " · ${ble.stats.rssi} dBm" else "" else ble.state
    Glass {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier.weight(1f).press({ if (ble.connected) ble.disconnect() else ui.connect() })
                    .semantics { contentDescription = "Lantern, $link. Tap to ${if (live) "disconnect" else "connect"}" },
            ) {
                T("Lantern", 24, head = true)
                T("MELK-OA10 · $link", 12, Dim)
                T(if (live) "Tap to disconnect" else "Tap to connect", 11, Cyan)
            }
            val on = runner.powered && live
            Box(
                Modifier.size(56.dp).press({ runner.setPower(!runner.powered) })
                    .shadow(if (on) 20.dp else 0.dp, CircleShape, ambientColor = Cyan, spotColor = Cyan)
                    .background(Brush.radialGradient(listOf(Cyan.copy(alpha = if (on) 0.35f else 0.1f), Cyan.copy(alpha = if (on) 0.08f else 0.03f))), CircleShape)
                    .border(1.dp, Cyan.copy(alpha = if (on) 0.6f else 0.25f), CircleShape)
                    .semantics { contentDescription = if (runner.powered) "Power, on. Tap to turn off" else "Power, off. Tap to turn on" },
                Alignment.Center,
            ) { Ico("M12 3v8M6.3 7.5a8 8 0 1 0 11.4 0", 24.dp) }
        }
    }

    Glass {
        ColorPad(
            hue, sat, runner.bright, hex, presets.firstOrNull { it.second.equals(hex, true) }?.first ?: "Custom",
            onPad = { s, br, up ->
                sat = s; hex = hsvHex(hue, s)
                if (due(up)) { setColor(hex, up); runner.changeBright(br, up) }
            },
            onHue = { h, up -> hue = h; hex = hsvHex(h, sat); if (due(up)) setColor(hex, up) },
        )
        T("Pad: across for saturation, up for brightness. Bar: hue.", 12, Dim)
    }

    Pill("Match strip to screen colours", false, { ui.openMatch() })

    T("Colour presets", 13, Dim)
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(0.dp)) {
        presets.toList().forEachIndexed { i, (name, c) ->
            Pill(name, on = c.equals(hex, true), onClick = { apply(c) }, accent = hexColor(c), lead = hexColor(c), onLong = {
                presets.removeAt(i); store.presets = presets.toList()
            })
        }
        Pill("+ Save current", on = false, onClick = { presets.add("Saved" to hex); store.presets = presets.toList() })
    }
    T("Long-press a preset to remove it.", 11, Dim)

    val scenes = remember { mutableStateListOf(*store.scenes.toTypedArray()) }
    var naming by remember { mutableStateOf(false) }
    fun applyScene(sc: Scene) {
        val f = FloatArray(3).also { AColor.colorToHSV(AColor.parseColor(sc.color), it) }
        hue = f[0]; sat = f[1]; hex = sc.color
        store.color = sc.color; runner.changeBright(sc.bright)
        val kind = sc.mode.substringBefore(':'); val m = sc.mode.substringAfter(':', "")
        if (kind == "evening") ui.startMode(m)
        else {
            if (kind == "sync") pickableModes(store.syncModes).firstOrNull { it.name == m }?.let { runner.syncMode = it; store.syncSel = it.name }
            if (runner.running != MIC) { runner.stop(); ble.send("c", colorCmd(sc.color)) } // a sync scene only picks the mode; starting needs consent
        }
    }
    T("Scenes", 13, Dim)
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(0.dp)) {
        scenes.toList().forEachIndexed { i, sc ->
            Pill(sc.name, on = false, onClick = { applyScene(sc) }, accent = hexColor(sc.color), lead = hexColor(sc.color), onLong = {
                scenes.removeAt(i); store.scenes = scenes.toList()
            })
        }
        Pill("+ Save scene", on = false, onClick = { naming = true })
    }
    T("A scene is colour, brightness and the running mode. Long-press to delete.", 11, Dim)
    if (naming) NameDialog("Save scene", "Scene ${scenes.size + 1}", { naming = false }) { n ->
        scenes.add(Scene(n, hex, runner.bright, runner.modeId())); store.scenes = scenes.toList(); naming = false
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val clean = name.replace("|", " ").replace("\n", " ").trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1B1340), titleContentColor = Frost, textContentColor = Frost,
        confirmButton = { TextButton(enabled = clean.isNotEmpty(), onClick = { onDone(clean) }) { T("Save", 14, Cyan, bold = true) } },
        dismissButton = { TextButton(onClick = onDismiss) { T("Cancel", 14, Dim) } },
        title = { T(title, 18, head = true) },
        text = {
            OutlinedTextField(
                name, { name = it }, singleLine = true, textStyle = TextStyle(color = Frost, fontFamily = Inter),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Cyan, unfocusedBorderColor = Edge, cursorColor = Cyan, focusedTextColor = Frost, unfocusedTextColor = Frost),
            )
        },
    )
}
