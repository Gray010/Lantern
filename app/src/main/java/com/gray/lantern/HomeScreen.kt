package com.gray.lantern

import android.graphics.Color as AColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

fun colorCmd(hex: String): ByteArray {
    val c = AColor.parseColor(hex)
    return Cmd.color(AColor.red(c), AColor.green(c), AColor.blue(c))
}

fun hsvHex(h: Float, s: Float) = "#%06X".format(AColor.HSVToColor(floatArrayOf(h, s, 1f)) and 0xFFFFFF)

fun hexColor(hex: String) = Color(AColor.parseColor(hex))

fun hexRgb(hex: String) = AColor.parseColor(hex).let { rgbF(AColor.red(it), AColor.green(it), AColor.blue(it)) }

private val HUES = List(13) { Color.hsv(it * 30f, 1f, 1f) }

@Composable
fun HomeScreen(ble: Ble, store: Store, runner: Runner, ui: Ui, openGlow: () -> Unit) {
    val init = remember { FloatArray(3).also { AColor.colorToHSV(AColor.parseColor(store.color), it) } }
    var hue by remember { mutableFloatStateOf(init[0]) }
    var sat by remember { mutableFloatStateOf(init[1]) }
    var hex by remember { mutableStateOf(store.color) }
    val presets = remember { mutableStateListOf(*store.presets.toTypedArray()) }

    fun setColor(h: String) { hex = h; store.color = h; runner.showColor(h) }
    fun sync(c: String) {
        val f = FloatArray(3).also { AColor.colorToHSV(AColor.parseColor(c), it) }
        hue = f[0]; sat = f[1]
    }
    fun apply(c: String) { sync(c); setColor(c) }

    val live = ble.connected
    val link = if (live) "Connected" + if (ble.stats.rssi != 0) " · ${ble.stats.rssi} dBm" else "" else ble.state
    Lamp(runner.light, runner.powered && live, openGlow) {
        // 5 dp lower than the mock's title
        Row(Modifier.fillMaxWidth().padding(top = 121.dp, bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).press({ if (ble.connected) ble.disconnect() else ui.connect() })
                    .semantics { contentDescription = "$link. Tap to ${if (live) "disconnect" else "connect"}" },
            ) {
                Title(nowName(runner, store))
                T(link, modifier = Modifier.padding(top = 8.dp))
                T("Strip …${store.mac.takeLast(5)} · tap to ${if (live) "disconnect" else "connect"}", 12, Dim)
            }
            val haptic = LocalHapticFeedback.current
            if (live) Box(
                Modifier.size(56.dp).press({
                    haptic.performHapticFeedback(if (runner.powered) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                    runner.setPower(!runner.powered)
                })
                    .background(if (runner.powered) Frost else Frost.copy(alpha = 0.08f), CircleShape)
                    .semantics { contentDescription = if (runner.powered) "Power, on. Tap to turn off" else "Power, off. Tap to turn on" },
                Alignment.Center,
            ) { Ico("M12 3v8M6.3 7.5a8 8 0 1 0 11.4 0", 24.dp, if (runner.powered) Void else Frost) }
            else Btn("Connect", { ui.connect() })
        }
    }

    Labeled("Brightness", "${runner.bright}%") { GSlider(runner.bright.toFloat(), 1f..100f, "Brightness") { runner.changeBright(it.toInt()) } }
    val c = AColor.parseColor(hex)
    Labeled("Colour", "$hex · ${AColor.red(c)} ${AColor.green(c)} ${AColor.blue(c)}") {
        GSlider(hue, 0f..359f, "Hue", rail = Brush.horizontalGradient(HUES)) { hue = it; setColor(hsvHex(hue, sat)) }
        GSlider(sat, 0f..1f, "Saturation", rail = Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f)))) { sat = it; setColor(hsvHex(hue, sat)) }
    }

    SectionHead("Presets", "Save current") { presets.add("Saved" to hex); store.presets = presets.toList() }
    presets.toList().withIndex().chunked(5).forEach { row ->
        // equal columns spread edge to edge; the ring of a selected one sits on the margin
        Row(Modifier.fillMaxWidth().bleed(4.dp), Arrangement.SpaceBetween) {
            row.forEach { (i, p) ->
                val (name, col) = p
                val on = col.equals(hex, true)
                Column(
                    Modifier.width(64.dp).press({ apply(col) }, { presets.removeAt(i); store.presets = presets.toList() }).semantics { selected = on },
                    Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(56.dp).border(2.dp, if (on) Frost else Color.Transparent, CircleShape).padding(4.dp).background(hexColor(col), CircleShape))
                    T(name, 12, if (on) Frost else Dim, bold = on, align = TextAlign.Center)
                }
            }
            repeat(5 - row.size) { Spacer(Modifier.width(64.dp)) }
        }
    }

    val scenes = remember { mutableStateListOf(*store.scenes.toTypedArray()) }
    var naming by remember { mutableStateOf(false) }
    fun applyScene(sc: Scene) {
        sync(sc.color); hex = sc.color
        store.color = sc.color; runner.changeBright(sc.bright)
        scenePattern(sc.mode)?.let { runner.playPattern(it); return }
        val kind = sc.mode.substringBefore(':'); val m = sc.mode.substringAfter(':', "")
        if (kind == "evening") ui.startMode(m)
        else {
            if (kind == "sync") pickableModes(store.syncModes).firstOrNull { it.name == m }?.let { runner.syncMode = it; store.syncSel = it.name }
            if (runner.running != MIC) runner.showColor(sc.color) // a sync scene only picks the mode; starting needs consent
        }
    }
    SectionHead("Scenes", "Save scene") { naming = true }
    val fade = remember { store.fade.map(::hexRgb) }
    val pal = runner.palette.map(::hexRgb)
    if (scenes.isEmpty()) T("A scene keeps the colour, brightness and running mode.", 12, Dim)
    else Row(Modifier.bleed(4.dp).horizontalScroll(rememberScrollState()).height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
        scenes.toList().forEachIndexed { i, sc ->
            val kind = sc.mode.substringBefore(':'); val m = sc.mode.substringAfter(':', "")
            val style = if (kind == "sync") pickableModes(store.syncModes, store.tuned).firstOrNull { it.name == m } else null
            val pattern = scenePattern(sc.mode)?.let(::findPattern)
            val cols = when {
                pattern != null -> patternStripes(pattern)
                kind == "evening" -> effectStripes(m, fade, hexRgb(sc.color))
                style != null -> styleStripes(style, pal, tunedPresets(store.tuned))
                else -> listOf(hexRgb(sc.color))
            }
            StripeTile(sc.name, cols, Modifier.width(112.dp).fillMaxHeight(), onLong = { scenes.removeAt(i); store.scenes = scenes.toList() }) { applyScene(sc) }
        }
    }
    T("Long-press a preset or scene to remove it.", 12, Dim)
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
        containerColor = Raised, titleContentColor = Frost, textContentColor = Frost,
        confirmButton = { TextButton(enabled = clean.isNotEmpty(), onClick = { onDone(clean) }) { T("Save", 14, Frost, bold = true) } },
        dismissButton = { TextButton(onClick = onDismiss) { T("Cancel", 14, Dim) } },
        title = { T(title, 18, head = true) },
        text = {
            OutlinedTextField(
                name, { name = it }, singleLine = true, textStyle = TextStyle(color = Frost, fontFamily = Inter),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Frost, unfocusedBorderColor = Edge, cursorColor = Frost, focusedTextColor = Frost, unfocusedTextColor = Frost),
            )
        },
    )
}
