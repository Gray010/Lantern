package com.gray.lantern

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AColor
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val BG = Color(0xFF16110D)
private val CARD = Color(0xFF221A14)
private val LINE = Color(0xFF3A2D22)
private val TEXT = Color(0xFFF6E9DA)
private val DIM = Color(0xFFB59F8A)
private val ACCENT = Color(0xFFFFA24C)

class MainActivity : ComponentActivity() {
    private lateinit var ble: Ble
    private lateinit var runner: Runner
    private var pending: (() -> Unit)? = null
    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) ble.connect() else ble.note("Bluetooth permission denied")
    }
    // denied notifications only hide the notification; the mode still runs
    private val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) { pending?.invoke(); pending = null }
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) pending?.invoke() else ble.note("Microphone permission denied")
        pending = null
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun connect() {
        if (granted(Manifest.permission.BLUETOOTH_CONNECT)) ble.connect()
        else askPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }

    // The foreground service type connectedDevice needs BLUETOOTH_CONNECT, so connect first.
    private fun startMode(name: String) {
        if (!granted(Manifest.permission.BLUETOOTH_CONNECT)) { ble.note("Connect first"); return }
        if (granted(Manifest.permission.POST_NOTIFICATIONS)) runner.startMode(name)
        else { pending = { runner.startMode(name) }; askNotif.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    private val askProjection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val d = it.data
        if (it.resultCode == RESULT_OK && d != null) runner.startSync(it.resultCode, d) else ble.note("Phone audio permission denied")
    }

    // Phone audio asks for screen-capture consent every time (the token is single use).
    private fun startSync() {
        if (!granted(Manifest.permission.BLUETOOTH_CONNECT)) { ble.note("Connect first"); return }
        if (!granted(Manifest.permission.RECORD_AUDIO)) { pending = { startSync() }; askMic.launch(Manifest.permission.RECORD_AUDIO); return }
        if (!(application as LanternApp).store.phoneAudio) runner.startSync()
        else askProjection.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as LanternApp
        ble = app.ble
        runner = app.runner
        val store = app.store
        ble.onConnected = {
            if (runner.running == null) {
                ble.send("c", colorCmd(store.color))
                ble.send("b", Cmd.bright(store.bright))
            } else runner.onReconnect()
        }
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = ACCENT, onPrimary = BG, background = BG, onBackground = TEXT,
                    surface = CARD, onSurface = TEXT, outline = LINE,
                ),
            ) {
                var tab by remember { mutableIntStateOf(0) }
                Column(Modifier.fillMaxSize().background(BG).safeDrawingPadding()) {
                    TabRow(selectedTabIndex = tab, containerColor = BG, contentColor = ACCENT) {
                        listOf("Lantern", "Tests").forEachIndexed { i, t ->
                            Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }, unselectedContentColor = DIM)
                        }
                    }
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (tab == 0) LanternTab(ble, store, runner, ::connect, ::startMode, ::startSync) else TestsTab(ble, store)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && runner.running == null) ble.disconnect()
    }
}

private fun colorCmd(hex: String): ByteArray {
    val c = AColor.parseColor(hex)
    return Cmd.color(AColor.red(c), AColor.green(c), AColor.blue(c))
}

private fun hsvHex(h: Float, s: Float) = "#%06x".format(AColor.HSVToColor(floatArrayOf(h, s, 1f)) and 0xFFFFFF)

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().border(1.dp, LINE, shape).background(CARD, shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, fontSize = 18.sp, color = TEXT)
        content()
    }
}

@Composable
private fun Dim(s: String) = Text(s, color = DIM, fontSize = 13.sp)

@Composable
private fun Mono(s: String) = Text(s, color = DIM, fontSize = 12.sp, fontFamily = FontFamily.Monospace)

@Composable
private fun LanternTab(ble: Ble, store: Store, runner: Runner, connect: () -> Unit, startMode: (String) -> Unit, startSync: () -> Unit) {
    val init = remember { FloatArray(3).also { AColor.colorToHSV(AColor.parseColor(store.color), it) } }
    var hue by remember { mutableFloatStateOf(init[0]) }
    var sat by remember { mutableFloatStateOf(init[1]) }
    var hex by remember { mutableStateOf(store.color) }
    var bright by remember { mutableIntStateOf(store.bright) }
    val presets = remember { mutableStateListOf(*store.presets.toTypedArray()) }

    fun setColor(h: String) { runner.stop(); hex = h; store.color = h; ble.send("c", colorCmd(h)) }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Lantern", fontSize = 28.sp, color = TEXT, modifier = Modifier.weight(1f))
        Button(onClick = { if (ble.connected) ble.disconnect() else connect() }) { Text(if (ble.connected) "Disconnect" else "Connect") }
        OutlinedButton(onClick = {
            runner.setPower(!runner.powered)
        }) { Text(if (runner.powered) "On" else "Off") }
    }
    Text(ble.state + (runner.running?.let { " · ${if (it == MIC) "music sync" else it} running" } ?: ""), color = DIM)
    Box(Modifier.size(100.dp).clip(RoundedCornerShape(24.dp)).background(Color(AColor.parseColor(hex))))

    Section("Colour") {
        Text("Hue", color = DIM)
        Slider(hue, { hue = it; setColor(hsvHex(hue, sat)) }, valueRange = 0f..360f)
        Text("Saturation", color = DIM)
        Slider(sat, { sat = it; setColor(hsvHex(hue, sat)) }, valueRange = 0f..1f)
        Text("Brightness $bright%", color = DIM)
        Slider(bright.toFloat(), {
            bright = it.toInt(); store.bright = bright; ble.send("b", Cmd.bright(bright))
        }, valueRange = 1f..100f)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            presets.toList().forEachIndexed { i, (name, c) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(Color(AColor.parseColor(c)))
                            .semantics { contentDescription = name }
                            .clickable {
                                val f = FloatArray(3).also { AColor.colorToHSV(AColor.parseColor(c), it) }
                                hue = f[0]; sat = f[1]; setColor(c)
                            },
                    )
                    Text("×", color = DIM, fontSize = 18.sp, modifier = Modifier.clickable {
                        presets.removeAt(i); store.presets = presets.toList()
                    }.padding(horizontal = 12.dp))
                }
            }
        }
        OutlinedButton(onClick = { presets.add("Saved" to hex); store.presets = presets.toList() }) { Text("+ Save current colour") }
    }

    var mspeed by remember { mutableIntStateOf(store.mspeed) }
    var sunsetMin by remember { mutableIntStateOf(store.sunsetMin) }
    val fade = remember { mutableStateListOf(*store.fade.toTypedArray()) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var eh by remember { mutableFloatStateOf(0f) }
    var es by remember { mutableFloatStateOf(1f) }
    Section("Evening modes") {
        MODES.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { m ->
                    val mod = Modifier.weight(1f)
                    val pad = PaddingValues(horizontal = 2.dp)
                    if (runner.running == m) Button(onClick = { startMode(m) }, modifier = mod, contentPadding = pad) { Text(m, fontSize = 12.sp, maxLines = 1) }
                    else OutlinedButton(onClick = { startMode(m) }, modifier = mod, contentPadding = pad) { Text(m, fontSize = 12.sp, maxLines = 1) }
                }
            }
        }
        Text("Mode speed", color = DIM)
        Slider(mspeed.toFloat(), { mspeed = it.toInt(); store.mspeed = mspeed }, valueRange = 1f..100f)
        Text("Fade / music colours", color = DIM)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            fade.forEachIndexed { i, c ->
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Color(AColor.parseColor(c)))
                        .semantics { contentDescription = "Colour ${i + 1}" }
                        .clickable {
                            val f = FloatArray(3).also { AColor.colorToHSV(AColor.parseColor(c), it) }
                            eh = f[0]; es = f[1]; editing = i
                        },
                )
            }
        }
        Text("Sunset length", color = DIM)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(10, 20, 30, 45, 60).forEach { m ->
                FilterChip(selected = m == sunsetMin, onClick = { sunsetMin = m; store.sunsetMin = m }, label = { Text("$m") })
            }
        }
        Button(onClick = { runner.stop() }, enabled = runner.running != null, modifier = Modifier.fillMaxWidth()) { Text("Stop") }
    }

    editing?.let { i ->
        AlertDialog(
            onDismissRequest = { editing = null },
            confirmButton = {
                TextButton(onClick = { fade[i] = hsvHex(eh, es); store.fade = fade.toList(); editing = null }) { Text("OK") }
            },
            title = { Text("Colour ${i + 1}") },
            text = {
                Column {
                    Box(Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(8.dp)).background(Color(AColor.parseColor(hsvHex(eh, es)))))
                    Text("Hue")
                    Slider(eh, { eh = it }, valueRange = 0f..360f)
                    Text("Saturation")
                    Slider(es, { es = it }, valueRange = 0f..1f)
                }
            },
        )
    }

    var psens by remember { mutableIntStateOf(store.psens) }
    var phone by remember { mutableStateOf(store.phoneAudio) }
    val custom = remember { mutableStateListOf(*store.syncModes.toTypedArray()) }
    val sel = runner.syncMode
    // builder fields follow the selected mode
    var bName by remember(sel) { mutableStateOf(sel.name) }
    var bFrom by remember(sel) { mutableStateOf(sel.from) }
    var bReacts by remember(sel) { mutableStateOf(sel.reacts) }
    var bMotion by remember(sel) { mutableStateOf(sel.motion) }
    var bSpeed by remember(sel) { mutableIntStateOf(sel.speed) }
    fun pick(m: SyncMode) { runner.syncMode = m; store.syncSel = m.name }
    @Composable
    fun <T> Choice(label: String, all: List<T>, cur: T, set: (T) -> Unit) {
        Text(label, color = DIM)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            all.forEach { FilterChip(selected = it == cur, onClick = { set(it) }, label = { Text(it.toString().lowercase().replaceFirstChar(Char::uppercase)) }) }
        }
    }
    Section("Phone sync") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !phone, onClick = { phone = false; store.phoneAudio = false }, label = { Text("Mic") })
            FilterChip(selected = phone, onClick = { phone = true; store.phoneAudio = true }, label = { Text("Phone audio") })
        }
        Button(onClick = { if (runner.running == MIC) runner.stop() else startSync() }) {
            Text("Music sync: ${if (runner.running == MIC) "on" else "off"}")
        }
        Text("Sensitivity", color = DIM)
        Slider(psens.toFloat(), { psens = it.toInt(); store.psens = psens }, valueRange = 1f..100f)
        Text("Mode", color = DIM)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            allSyncModes(custom.toList()).forEach { m -> FilterChip(selected = m.name == sel.name, onClick = { pick(m) }, label = { Text(m.name) }) }
        }
        Text("Build a mode", color = TEXT)
        Choice("Colours from", From.entries, bFrom) { bFrom = it }
        Choice("Reacts to", Reacts.entries, bReacts) { bReacts = it }
        Choice("Motion", Motion.entries, bMotion) { bMotion = it }
        Text("Speed $bSpeed", color = DIM)
        Slider(bSpeed.toFloat(), { bSpeed = it.toInt() }, valueRange = 0f..100f)
        OutlinedTextField(bName, { bName = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Name") })
        val name = bName.replace("|", " ").trim()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = name.isNotEmpty() && PRESETS.none { it.name == name }, onClick = {
                val m = SyncMode(name, bFrom, bReacts, bMotion, bSpeed)
                val i = custom.indexOfFirst { it.name == name }
                if (i >= 0) custom[i] = m else custom.add(m)
                store.syncModes = custom.toList(); pick(m)
            }) { Text("Save") }
            OutlinedButton(enabled = !sel.builtin && custom.any { it.name == sel.name }, onClick = {
                custom.removeAll { it.name == sel.name }; store.syncModes = custom.toList(); pick(PRESETS[0])
            }) { Text("Delete") }
        }
        Dim("Audio is analysed live and never saved.")
    }

    Section("Log") { ble.log.take(8).forEach { Mono(it) } }
}

private val LAB_MIXES = listOf(
    "Red" to 0xFF0000, "Green" to 0x00FF00, "Blue" to 0x0000FF, "White" to 0xFFFFFF,
    "Yellow" to 0xFFFF00, "Orange" to 0xFF8000, "Pink" to 0xFF8080, "Cyan" to 0x00FFFF,
)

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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, color = TEXT, fontSize = 13.sp, modifier = Modifier.weight(1.3f))
            listOf("Slot R" to 0xFF0000, "Slot G" to 0x00FF00, "Slot B" to 0x0000FF).forEach { (name, rgb) ->
                Button(
                    onClick = { lab(f1, f7, name, rgb shr 16 and 0xFF, rgb shr 8 and 0xFF, rgb and 0xFF, raw = true) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                ) { Text(name, fontSize = 12.sp, maxLines = 1) }
            }
        }
    }

    @Composable
    fun Chips(options: List<Int>, selected: Int, pick: (Int) -> Unit) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { o -> FilterChip(selected = o == selected, onClick = { pick(o) }, label = { Text("%02X".format(o)) }) }
        }
    }

    Section("0 Colour lab") {
        Dim("Find the correct colour format. Do step 1 first: if any pin is wrong, stop and copy the log.")
        val shape = RoundedCornerShape(16.dp)
        Box(Modifier.fillMaxWidth().height(90.dp).clip(shape).border(1.dp, LINE, shape).background(shown ?: CARD))
        Text(shownText, color = DIM, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = key != null, onClick = { ble.note("LAB $key: match") }) { Text("Match") }
            OutlinedButton(enabled = key != null, onClick = { ble.note("LAB $key: off") }) { Text("Off") }
        }

        Text("Step 1 Pin check", color = TEXT)
        PinRow("Old 00/00", 0x00, 0x00)
        PinRow("Magic Lantern 07/10", 0x07, 0x10)

        Text("Step 2 Format", color = TEXT)
        Dim("Byte 1")
        Chips(listOf(0x00, 0x07), b1) { b1 = it }
        Dim("Byte 7")
        Chips(listOf(0x00, 0x10, 0x20), b7) { b7 = it }
        Text("Format: %02X/%02X".format(b1, b7), color = TEXT)

        Text("Step 3 Mixes", color = TEXT)
        LAB_MIXES.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { (name, rgb) ->
                    val r = rgb shr 16 and 0xFF; val g = rgb shr 8 and 0xFF; val b = rgb and 0xFF
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(52.dp).clip(CircleShape).background(Color(r, g, b))
                                .semantics { contentDescription = name }
                                .clickable { lab(b1, b7, name, r, g, b) },
                        )
                        Dim(name)
                    }
                }
            }
        }

        Text("Step 4 Red ramp", color = TEXT)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(0x20, 0x40, 0x80, 0xC0, 0xFF).forEach { v ->
                OutlinedButton(
                    onClick = { lab(b1, b7, "Red ramp %02X".format(v), v, 0, 0) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                ) { Text("%02X".format(v), fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun TestsTab(ble: Ble, store: Store) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    Text("Experiments for the next build. Run them, then tap Copy log and paste it to Claude.", color = DIM)

    ColourLab(ble)

    Section("1 What the controller offers") {
        Dim("Why: lists every characteristic and whether FFF3 takes write with/without response; finds any channel that reports state back.")
        Mono(if (ble.connected) ble.gattTable else "Connect first.")
        OutlinedButton(onClick = { ble.listen() }, enabled = ble.connected) { Text("Listen for notifications") }
    }

    Section("2 Write type") {
        Dim("Why: if taps still get dropped, compare which write type is reliable.")
        listOf("Auto" to Ble.WRITE_AUTO, "With response" to Ble.WRITE_WITH_RESPONSE, "Without response" to Ble.WRITE_NO_RESPONSE)
            .forEach { (label, mode) ->
                Row(Modifier.fillMaxWidth().clickable { ble.writeMode = mode }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = ble.writeMode == mode, onClick = { ble.writeMode = mode })
                    Text(label, color = TEXT)
                }
            }
    }

    var running by remember { mutableStateOf(false) }
    var rateResult by remember { mutableStateOf("") }
    Section("3 Send rate") {
        Dim("Why: evening modes stream colours; finds the fastest rate the controller confirms without drops.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5, 10, 20).forEach { n ->
                OutlinedButton(enabled = !running, onClick = {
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
                        rateResult = "$n/s for 10 s: asked $asked, written ${ble.sent}, confirmed ${ble.ok}, failed ${ble.failed}, avg $avg ms"
                        ble.note(rateResult)
                        running = false
                    }
                }) { Text("$n/s") }
            }
        }
        if (rateResult.isNotEmpty()) Mono(rateResult)
    }

    var fx by remember { mutableIntStateOf(store.fx) }
    var fspeed by remember { mutableIntStateOf(store.fspeed) }
    fun step(d: Int) { fx = (fx + d).coerceIn(0, 255); store.fx = fx; ble.send("e", Cmd.effect(fx)) }
    val fxName = "Effect $fx (0x${"%02X".format(fx)})"
    Section("4 Built-in effects") {
        Dim("Why: maps effect numbers 0–255 (command from the capture; 39–41 = Water 1–3, 144 unconfirmed).")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { step(-1) }) { Text("◀") }
            Text("$fx (0x${"%02X".format(fx)})", color = TEXT, fontSize = 18.sp)
            OutlinedButton(onClick = { step(1) }) { Text("▶") }
            Button(onClick = { ble.send("e", Cmd.effect(fx)) }) { Text("Play") }
        }
        Text("Speed $fspeed", color = DIM)
        Slider(fspeed.toFloat(), {
            fspeed = it.toInt(); store.fspeed = fspeed; ble.send("sp", Cmd.speed(fspeed))
        }, valueRange = 0f..100f)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { ble.note("$fxName: worked") }) { Text("Worked") }
            OutlinedButton(onClick = { ble.note("$fxName: nothing") }) { Text("Nothing") }
        }
    }

    var csens by remember { mutableIntStateOf(store.csens) }
    Section("5 Controller mic") {
        Dim("Why: confirms the captured mic commands before v2 music sync.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { ble.send("m", Cmd.mic(true)) }) { Text("On") }
            OutlinedButton(onClick = { ble.send("m", Cmd.mic(false)) }) { Text("Off") }
        }
        val names = listOf("Energic", "Rhythm", "Spectrum", "Rolling")
        listOf(0, 4).forEach { base ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                names.forEachIndexed { j, n ->
                    val i = base + j
                    OutlinedButton(
                        onClick = { ble.send("mf", Cmd.micFx(0x80 + i)) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) { Text("$n ${if (i < 4) 1 else 2}", fontSize = 11.sp, maxLines = 1) }
                }
            }
        }
        Text("Sensitivity $csens", color = DIM)
        Slider(csens.toFloat(), {
            csens = it.toInt(); store.csens = csens; ble.send("s", Cmd.sens(csens))
        }, valueRange = 0f..100f)
    }

    var raw by remember { mutableStateOf("") }
    val known = listOf(
        "On" to Cmd.on(), "Off" to Cmd.off(),
        "Red" to Cmd.color(255, 0, 0), "Green" to Cmd.color(0, 255, 0), "Blue" to Cmd.color(0, 0, 255),
        "Red (ML 07/10)" to Cmd.colorFmt(7, 0x10, 255, 0, 0), "Brightness 50" to Cmd.bright(50),
        "Effect 39 Water 1" to Cmd.effect(39), "Speed 50" to Cmd.speed(50),
        "Controller mic on" to Cmd.mic(true), "Controller mic off" to Cmd.mic(false),
        "Mic effect 0x80" to Cmd.micFx(0x80), "Mic sensitivity 50" to Cmd.sens(50),
    )
    Section("6 Raw hex") {
        Dim("Tap to fill (does not send):")
        Column { known.forEach { (n, b) -> TextButton(onClick = { raw = Cmd.hex(b) }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) { Text(n, fontSize = 13.sp) } } }
        OutlinedTextField(raw, { raw = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("7E 00 ... EF") })
        Button(onClick = {
            val b = Cmd.parseHex(raw)
            if (b == null) ble.note("✗ not hex")
            else {
                if (b.size != 9) ble.note("⚠ ${b.size} bytes, controller commands are 9")
                ble.send("raw" + System.nanoTime(), b)
            }
        }) { Text("Send") }
    }

    Section("7 Log") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { clipboard.setText(AnnotatedString(ble.log.reversed().joinToString("\n"))) }) { Text("Copy log") }
            OutlinedButton(onClick = { ble.log.clear() }) { Text("Clear") }
        }
        ble.log.forEach { Mono(it) }
    }
}
