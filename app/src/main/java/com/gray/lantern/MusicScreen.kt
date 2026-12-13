@file:OptIn(ExperimentalLayoutApi::class)

package com.gray.lantern

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

private fun argb(rgb: Int) = Color(rgb or (0xFF shl 24))

private val MODE_ICONS = mapOf(
    "Pulse" to "M3 12h4l3-7 4 14 3-7h4",
    "Spectrum" to "M4 20V10M9 20V4M14 20v-8M19 20V7",
    "Beat flash" to "M13 2L4 14h7l-1 8 9-12h-7z",
    "Smooth flow" to "M2 12c3-6 6-6 10 0s7 6 10 0",
)
private class MT(val name: String, val icon: String, val enabled: Boolean, val act: () -> Unit)

private const val STAR = "M12 3l2.6 5.6 6.1.7-4.5 4.2 1.2 6L12 16.6 6.6 19.5l1.2-6L3.3 9.3l6.1-.7z"

@Composable
private fun Segmented(options: List<String>, sel: Int, modifier: Modifier = Modifier, onSel: (Int) -> Unit) {
    Row(modifier.height(48.dp).glass(24).padding(4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        options.forEachIndexed { i, o ->
            Box(
                Modifier.weight(1f).height(40.dp).press({ onSel(i) }, role = Role.RadioButton)
                    .background(if (i == sel) Frost.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(20.dp))
                    .semantics { contentDescription = "$o audio source" },
                Alignment.Center,
            ) { T(o, 13, if (i == sel) Frost else Dim, maxLines = 1) }
        }
    }
}

@Composable
private fun ModeTile(label: String, icon: String, on: Boolean, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.height(78.dp).alpha(if (enabled) 1f else 0.4f).press(onClick, enabled = enabled)
            .glass(18, if (on) Cyan else Edge, if (on) Cyan.copy(alpha = 0.4f) else null, if (on) Cyan.copy(alpha = 0.16f) else Fill)
            .padding(horizontal = 2.dp),
        Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Ico(icon)
        T(label, 11, maxLines = 1)
    }
}

@Composable
private fun Meter(name: String, frac: Float, value: String, color: Color) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        T(name, 12, Dim, modifier = Modifier.weight(0.9f))
        Box(Modifier.weight(3f).height(8.dp).background(Frost.copy(alpha = 0.1f), RoundedCornerShape(4.dp))) {
            Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).height(8.dp).background(color, RoundedCornerShape(4.dp)))
        }
        T(value, 12, mono = true, align = TextAlign.End, modifier = Modifier.weight(0.9f))
    }
}

@Composable
private fun Stat(k: String, v: String, modifier: Modifier) {
    Column(modifier.background(Frost.copy(alpha = 0.05f), RoundedCornerShape(12.dp)).border(1.dp, Frost.copy(alpha = 0.1f), RoundedCornerShape(12.dp)).padding(9.dp, 7.dp)) {
        T(k, 10, Dim, maxLines = 1)
        T(v, 13, mono = true, maxLines = 1)
    }
}

// The builder's settings on a fake 120 BPM beat, through the same syncFrame() as the real sync. Never touches the strip.
@Composable
private fun ModePreview(mode: SyncMode, pal: List<FloatArray>, modifier: Modifier = Modifier) {
    val reduced = LocalReduced.current
    var cols by remember { mutableStateOf(List(32) { 0 }) }
    LaunchedEffect(mode, pal) {
        val st = SyncState(); val buf = ArrayDeque<Int>(); var t = 0L
        while (true) {
            val prev = t; t += 60
            buf.addLast(packRgb(scale(syncFrame(mode, st, fakeAudio(t, prev), pal, 60, 1f), st.env)))
            if (buf.size > 32) buf.removeFirst()
            cols = buf.toList()
            if (reduced) { if (t >= 32 * 60) break } else delay(60) // reduced motion: show one filled strip, no animation
        }
    }
    Canvas(modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Edge, RoundedCornerShape(12.dp)).semantics { contentDescription = "Mode preview" }) {
        val w = size.width / 32
        cols.forEachIndexed { i, c -> drawRect(argb(c), Offset(i * w, 0f), Size(w + 1f, size.height)) }
    }
}

@Composable
fun MusicScreen(ble: Ble, store: Store, runner: Runner, ui: Ui) {
    val live = runner.live
    val on = runner.running == MIC || runner.running == SCREEN
    T("Music sync", 28, head = true)
    var source by remember { mutableStateOf(store.source) }
    val sources = listOf("mic", "phone", "screen")
    val srcName = mapOf("mic" to "Mic", "phone" to "Phone audio", "screen" to "Screen")[runner.running.let { if (it == SCREEN) SCREEN else source }] ?: "Mic"
    T(if (on) "● $srcName · ${if (runner.running == SCREEN) "Screen colour" else runner.syncMode.name} · Active" else "Not running", 12, if (on) Color(0xFF3DFF9A) else Dim)

    // orb and bar ring
    val shown = if (on) argb(live.rgb) else hexColor(store.color)
    Box(Modifier.fillMaxWidth().height(250.dp).semantics { contentDescription = "Colour being sent: ${"#%06X".format(if (on) live.rgb else 0)}" }, Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val mx = maxOf(live.bass, live.mid, live.treble, 1e-4f)
            val gap = size.width / 40
            for (i in 0 until 40) {
                val x = abs(i - 19.5f) / 19.5f
                val band = if (x < 0.5f) lerp(live.bass, live.mid, x * 2) else lerp(live.mid, live.treble, (x - 0.5f) * 2)
                val a = if (on) sqrt(band / mx) * (0.35f + 0.65f * live.level) else 0.05f
                val h = 10.dp.toPx() + 50.dp.toPx() * a * (0.6f + 0.4f * abs(sin(i * 0.7f)))
                drawRoundRect(if (i < 20) Cyan else Magenta, Offset(i * gap + gap / 2 - 1.5.dp.toPx(), (size.height - h) / 2), Size(3.dp.toPx(), h), CornerRadius(1.5.dp.toPx()))
            }
        }
        Canvas(Modifier.size(250.dp)) {
            drawCircle(Brush.radialGradient(listOf(shown.copy(alpha = if (on) 0.55f else 0.2f), Color.Transparent), center, size.width / 2), size.width / 2)
            val r = 98.dp.toPx()
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.45f), shown.copy(alpha = 0.85f), shown.copy(alpha = 0.35f)), center - Offset(r * 0.3f, r * 0.35f), r * 1.6f), r)
            drawCircle(Frost.copy(alpha = 0.35f), r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            T(if (on) "Sending now" else "Strip colour", 11, Frost.copy(alpha = 0.85f))
            val rgb = if (on) live.rgb else android.graphics.Color.parseColor(store.color) and 0xFFFFFF
            T("#%06X".format(rgb), 26, head = true)
            T("R ${rgb shr 16 and 255} · G ${rgb shr 8 and 255} · B ${rgb and 255}", 12, mono = true)
            T(if (on && live.bpm > 0) "♩ ${live.bpm} BPM${if (live.beat) " ●" else ""}" else "♩ — BPM", 12, mono = true)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Cap("COLOUR HISTORY · 10 S")
            Cap("LEVEL ${(live.level * 100).toInt()}% · STRIP ${runner.bright}%")
        }
        Canvas(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, Edge, RoundedCornerShape(8.dp))) {
            val w = size.width / 40
            val h = live.history
            for (i in 0 until 40) drawRect(if (i < 40 - h.size) Color(0xFF050310) else argb(h[i - (40 - h.size)]), Offset(i * w, 0f), Size(w + 1f, size.height))
        }
    }

    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Segmented(listOf("Mic", "Phone", "Screen"), sources.indexOf(source), Modifier.weight(1.6f)) { source = sources[it]; store.source = source }
        Pill(if (on) "Stop sync" else "Start sync", on = true, accent = if (on) Magenta else Cyan, modifier = Modifier.weight(1f), onClick = { if (on) runner.stop() else ui.startSync() })
    }
    if (source == "screen") T("Screen colour follows what is on the display. DRM apps (Netflix, Prime, Disney+, Hotstar) show as black.", 11, Dim)

    Cap("MODE")
    val custom = remember { mutableStateListOf(*store.syncModes.toTypedArray()) }
    val sel = runner.syncMode
    fun pick(m: SyncMode) { runner.syncMode = m; store.syncSel = m.name }
    // builder fields follow the selected mode
    var bName by remember(sel) { mutableStateOf(sel.name) }
    var bFrom by remember(sel) { mutableStateOf(sel.from) }
    var bReacts by remember(sel) { mutableStateOf(sel.reacts) }
    var bMotion by remember(sel) { mutableStateOf(sel.motion) }
    var bSpeed by remember(sel) { mutableIntStateOf(sel.speed) }
    val tiles = allSyncModes(custom.toList()).map { m -> MT(m.name, MODE_ICONS[m.name] ?: STAR, true) { pick(m) } } +
        MT("Auto", "M12 2a10 10 0 1 0 10 10M12 6v6l4 2", true) { pick(AUTO) } + MT("New", "M12 5v14M5 12h14", true) { bName = "New mode" }
    tiles.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            row.forEach { ModeTile(it.name, it.icon, it.name == sel.name, Modifier.weight(1f), it.enabled, it.act) }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }

    if (sel.name == AUTO.name) T(if (runner.autoName.isEmpty()) "Auto listens for 8 s, then picks a mode." else "Auto chose: ${runner.autoName}", 12, Cyan)

    var drops by remember { mutableStateOf(store.drops) }
    var autoSync by remember { mutableStateOf(store.autoSync) }
    var stripDraws by remember { mutableStateOf(store.stripDraws) }
    var stripFx by remember { mutableIntStateOf(store.stripFx) }
    Glass {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Drop detection", 13)
                T("White burst when the drop lands", 11, Dim)
            }
            Toggle(drops, "Drop detection") { drops = it; store.drops = it }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Auto-start sync", 13)
                T("Offers sync when music starts; stops 10 s after it ends", 11, Dim)
            }
            Toggle(autoSync, "Auto-start sync") { autoSync = it; ui.setAutoSync(it) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Strip draws the lights", 13)
                T("Per-LED music effects on the strip, fed by the phone", 11, Dim)
            }
            Toggle(stripDraws, "Strip draws the lights") { stripDraws = it; store.stripDraws = it }
        }
        if (stripDraws) {
            T("Strip effect", 13)
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                val names = listOf("Energic", "Rhythm", "Spectrum", "Rolling").let { it + it }
                (listOf(-1 to "None") + names.mapIndexed { i, n -> 0x80 + i to "$n ${i / 4 + 1}" }).forEach { (v, n) ->
                    Pill(n, stripFx == v, {
                        stripFx = v; store.stripFx = v
                        if (runner.running == MIC && v >= 0) ble.send("mf", Cmd.micFx(v))
                    })
                }
            }
        }
    }

    val stats = ble.stats
    Glass {
        Cap("AUDIO")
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

    val pal = remember(runner.palette) { runner.palette.map(::hexRgb) }
    val name = bName.replace("|", " ").trim()
    Glass {
        Cap("BUILD A MODE")
        T("Preview on a fake 120 BPM beat. Doesn't touch the strip.", 11, Dim)
        ModePreview(SyncMode(name, bFrom, bReacts, bMotion, bSpeed), pal)
        @Composable
        fun <V> Choice(label: String, all: List<V>, cur: V, set: (V) -> Unit) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                T(label, 12, Dim, modifier = Modifier.weight(0.8f))
                Row(Modifier.weight(2.2f), Arrangement.spacedBy(2.dp)) {
                    all.forEach { Pill(it.toString().lowercase().replaceFirstChar(Char::uppercase), it == cur, { set(it) }) }
                }
            }
        }
        Choice("Colours from", From.entries, bFrom) { bFrom = it }
        Choice("Reacts to", Reacts.entries, bReacts) { bReacts = it }
        Choice("Motion", Motion.entries, bMotion) { bMotion = it }
        Labeled("Speed", "$bSpeed%") { GSlider(bSpeed.toFloat(), 0f..100f, "Mode speed") { bSpeed = it.toInt() } }
        OutlinedTextField(
            bName, { bName = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(24.dp),
            label = { T("Name", 12, Dim) }, textStyle = androidx.compose.ui.text.TextStyle(color = Frost, fontFamily = Inter),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Cyan, unfocusedBorderColor = Edge, cursorColor = Cyan, focusedTextColor = Frost, unfocusedTextColor = Frost),
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Pill("Save", on = true, enabled = name.isNotEmpty() && PRESETS.none { it.name == name }, modifier = Modifier.weight(1f), onClick = {
                val m = SyncMode(name, bFrom, bReacts, bMotion, bSpeed)
                val i = custom.indexOfFirst { it.name == name }
                if (i >= 0) custom[i] = m else custom.add(m)
                store.syncModes = custom.toList(); pick(m)
            })
            Pill("Delete", on = false, enabled = !sel.builtin && custom.any { it.name == sel.name }, modifier = Modifier.weight(1f), onClick = {
                custom.removeAll { it.name == sel.name }; store.syncModes = custom.toList(); pick(PRESETS[0])
            })
        }
    }

    var editing by remember { mutableStateOf<Int?>(null) }
    val pals = remember(runner.palette) { mutableStateListOf(*runner.palette.toTypedArray()) }
    var psens by remember { mutableIntStateOf(store.psens) }
    Glass {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Cap("SYNC COLOURS")
        }
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(0.dp)) {
            pals.forEachIndexed { i, c ->
                Dot(hexColor(c), "Sync colour ${i + 1}. Tap to edit, long-press to remove", { editing = i }, {
                    if (pals.size > 2) { pals.removeAt(i); runner.changePalette(pals.toList()) }
                })
            }
            if (pals.size < 12) AddDot("Add sync colour") { pals.add(pals.last()); runner.changePalette(pals.toList()); editing = pals.lastIndex }
        }
        var art by remember { mutableStateOf(store.artPal) }
        val access = ui.listenerGranted()
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Pill("Album art", art, { art = !art; runner.useArt(art) }, Modifier.weight(1f))
            Pill("Photo", false, { ui.pickPhoto() }, Modifier.weight(1f))
        }
        if (art && !access) {
            T("Album art needs notification access to read the current track.", 11, Dim)
            Pill("Allow notification access", true, { ui.openListenerSettings() })
        } else if (art) T("Using the colours of the current cover" + (if (runner.art == null) " (nothing playing yet)" else ""), 11, Dim)
        Labeled("Sensitivity trim", "%+.0f dB".format((psens - 50) / 50f * 12f)) {
            GSlider(psens.toFloat(), 1f..100f, "Sensitivity trim") { psens = it.toInt(); store.psens = psens }
        }
        var lightMs by remember { mutableIntStateOf(store.syncDelayMs) }
        Labeled("Light delay", "%+d ms".format(lightMs)) {
            GSlider(lightMs.toFloat(), -300f..300f, "Light delay") { lightMs = (it / 10f).toInt() * 10; store.syncDelayMs = lightMs }
        }
        T("Raise it for Bluetooth speakers (about +150 to +300), lower it if the light comes late.", 11, Dim)
        T("Audio is analysed live and never saved.", 11, Dim)
    }
    editing?.let { i ->
        HueSatDialog("Sync colour ${i + 1}", pals[i], { pals[i] = it; runner.changePalette(pals.toList()); editing = null }, { editing = null })
    }
}
