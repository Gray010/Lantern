@file:OptIn(ExperimentalLayoutApi::class)

package com.gray.lantern

import android.graphics.Color as AColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
    return Cmd.color(AColor.red(c), AColor.green(c), AColor.blue(c))
}

fun hsvHex(h: Float, s: Float) = "#%06X".format(AColor.HSVToColor(floatArrayOf(h, s, 1f)) and 0xFFFFFF)

fun hexColor(hex: String) = Color(AColor.parseColor(hex))

fun hexRgb(hex: String) = AColor.parseColor(hex).let { rgbF(AColor.red(it), AColor.green(it), AColor.blue(it)) }

private val HUES = List(13) { Color.hsv(it * 30f, 1f, 1f) }

// Hue ring: drag round it for hue, drag in towards the centre for less saturation.
@Composable
private fun ColorRing(hue: Float, sat: Float, hex: String, name: String, onPick: (Float, Float) -> Unit) {
    val ring = 300.dp
    val thick = 38.dp
    val density = LocalDensity.current
    val sizePx = with(density) { ring.toPx() }
    val thickPx = with(density) { thick.toPx() }
    val inner = sizePx / 2 - thickPx
    fun pick(p: Offset) {
        val dx = p.x - sizePx / 2; val dy = p.y - sizePx / 2
        val h = (atan2(dy, dx) * 180f / PI.toFloat() + 360f) % 360f
        onPick(h, if (hypot(dx, dy) >= inner) 1f else (hypot(dx, dy) / inner).coerceIn(0f, 1f))
    }
    val col = hexColor(hex)
    Box(
        Modifier.size(ring)
            .semantics { contentDescription = "Colour ring. $name, hue ${hue.roundToInt()} degrees, saturation ${(sat * 100).roundToInt()} percent" }
            .pointerInput(Unit) { detectTapGestures { pick(it) } }
            .pointerInput(Unit) { detectDragGestures(onDragStart = { pick(it) }) { c, _ -> pick(c.position) } },
        Alignment.Center,
    ) {
        Canvas(Modifier.size(ring)) {
            val c = Offset(size.width / 2, size.height / 2)
            val r = size.width / 2 - thickPx / 2
            drawCircle(Brush.sweepGradient(HUES, c), r, c, 0.5f, Stroke(thickPx + 28f)) // soft glow
            drawCircle(Brush.sweepGradient(HUES, c), r, c, 1f, Stroke(thickPx))
            drawCircle(Brush.radialGradient(listOf(Color(0xFF1B1340), Color(0xFF0D0824)), c, inner), inner, c)
        }
        Column(Modifier.offset(y = (-4).dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Box(Modifier.size(92.dp).shadow(28.dp, CircleShape, ambientColor = col, spotColor = col).background(col, CircleShape))
            T(name, 18, head = true, modifier = Modifier.padding(top = 8.dp))
            val c = AColor.parseColor(hex)
            T("$hex · ${AColor.red(c)} ${AColor.green(c)} ${AColor.blue(c)}", 12, Dim, mono = true)
        }
        // thumb
        val ang = hue * PI.toFloat() / 180f
        val rad = if (sat >= 1f) sizePx / 2 - thickPx / 2 else sat * inner
        Box(
            Modifier.offset { IntOffset((cos(ang) * rad).roundToInt(), (sin(ang) * rad).roundToInt()) }
                .size(40.dp).shadow(8.dp, CircleShape).background(col, CircleShape).border(3.dp, Frost.copy(alpha = 0.9f), CircleShape),
        )
    }
}

@Composable
fun HomeScreen(ble: Ble, store: Store, runner: Runner, ui: Ui) {
    val init = remember { FloatArray(3).also { AColor.colorToHSV(AColor.parseColor(store.color), it) } }
    var hue by remember { mutableFloatStateOf(init[0]) }
    var sat by remember { mutableFloatStateOf(init[1]) }
    var hex by remember { mutableStateOf(store.color) }
    val presets = remember { mutableStateListOf(*store.presets.toTypedArray()) }

    fun setColor(h: String) { runner.stop(); hex = h; store.color = h; ble.send("c", colorCmd(h)) }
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
                T("Strip …${store.mac.takeLast(5)} · $link", 12, Dim)
                T(if (live) "Tap to disconnect" else "Tap to connect", 11, Cyan)
            }
            val on = runner.powered && live
            val haptic = LocalHapticFeedback.current
            Box(
                Modifier.size(56.dp).press({
                    haptic.performHapticFeedback(if (runner.powered) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                    runner.setPower(!runner.powered)
                })
                    .shadow(if (on) 20.dp else 0.dp, CircleShape, ambientColor = Cyan, spotColor = Cyan)
                    .background(Brush.radialGradient(listOf(Cyan.copy(alpha = if (on) 0.35f else 0.1f), Cyan.copy(alpha = if (on) 0.08f else 0.03f))), CircleShape)
                    .border(1.dp, Cyan.copy(alpha = if (on) 0.6f else 0.25f), CircleShape)
                    .semantics { contentDescription = if (runner.powered) "Power, on. Tap to turn off" else "Power, off. Tap to turn on" },
                Alignment.Center,
            ) { Ico("M12 3v8M6.3 7.5a8 8 0 1 0 11.4 0", 24.dp) }
        }
        var onOpen by remember { mutableStateOf(store.connectOnOpen) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Connect when the app opens", 13)
                T("Goes straight to the saved strip", 11, Dim)
            }
            Toggle(onOpen, "Connect when the app opens") { onOpen = it; store.connectOnOpen = it }
        }
        Pill("Pair a different strip", false, { ui.pair() }, Modifier.fillMaxWidth())
    }

    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        ColorRing(hue, sat, hex, presets.firstOrNull { it.second.equals(hex, true) }?.first ?: "Custom") { h, s -> hue = h; sat = s; setColor(hsvHex(h, s)) }
    }
    T("Drag the ring for hue · drag inward for saturation", 12, Dim, modifier = Modifier.fillMaxWidth(), align = TextAlign.Center)

    Glass {
        Labeled("Brightness", "${runner.bright}%") {
            GSlider(runner.bright.toFloat(), 1f..100f, "Brightness") { runner.changeBright(it.toInt()) }
        }
    }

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
