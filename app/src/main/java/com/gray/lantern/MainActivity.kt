package com.gray.lantern

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color as AColor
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
import org.json.JSONArray
import org.json.JSONObject

private val BG = Color(0xFF16110D)
private val CARD = Color(0xFF221A14)
private val LINE = Color(0xFF3A2D22)
private val TEXT = Color(0xFFF6E9DA)
private val DIM = Color(0xFFB59F8A)
private val ACCENT = Color(0xFFFFA24C)

private val DEFAULT_PRESETS = listOf(
    "Candle" to "#ff7a1a", "Amber" to "#ffb347", "Dusk" to "#ff5e62",
    "Lavender" to "#9b7bff", "Warm white" to "#ffd6a0",
)

class Store(private val p: SharedPreferences) {
    var color: String get() = p.getString("color", null) ?: "#ff8a3d"; set(v) = p.edit().putString("color", v).apply()
    var bright: Int get() = p.getInt("bright", 60); set(v) = p.edit().putInt("bright", v).apply()
    var fx: Int get() = p.getInt("fx", 39); set(v) = p.edit().putInt("fx", v).apply()
    var fspeed: Int get() = p.getInt("fspeed", 50); set(v) = p.edit().putInt("fspeed", v).apply()
    var csens: Int get() = p.getInt("csens", 50); set(v) = p.edit().putInt("csens", v).apply()
    var presets: List<Pair<String, String>>
        get() = runCatching {
            val a = JSONArray(p.getString("presets", null) ?: return DEFAULT_PRESETS)
            List(a.length()) { a.getJSONObject(it).let { o -> o.getString("n") to o.getString("c") } }
        }.getOrDefault(DEFAULT_PRESETS)
        set(v) = p.edit().putString("presets", JSONArray(v.map { JSONObject().put("n", it.first).put("c", it.second) }).toString()).apply()
}

class MainActivity : ComponentActivity() {
    private lateinit var ble: Ble
    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) ble.connect() else ble.note("Bluetooth permission denied")
    }

    private fun connect() {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) ble.connect()
        else askPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ble = Ble(applicationContext)
        val store = Store(getSharedPreferences("lantern.v1", Context.MODE_PRIVATE))
        ble.onConnected = {
            ble.send("c", colorCmd(store.color))
            ble.send("b", Cmd.bright(store.bright))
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
                        if (tab == 0) LanternTab(ble, store, ::connect) else TestsTab(ble, store)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) ble.disconnect()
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
private fun LanternTab(ble: Ble, store: Store, connect: () -> Unit) {
    val init = remember { FloatArray(3).also { AColor.colorToHSV(AColor.parseColor(store.color), it) } }
    var hue by remember { mutableFloatStateOf(init[0]) }
    var sat by remember { mutableFloatStateOf(init[1]) }
    var hex by remember { mutableStateOf(store.color) }
    var bright by remember { mutableIntStateOf(store.bright) }
    var power by remember { mutableStateOf(true) }
    val presets = remember { mutableStateListOf(*store.presets.toTypedArray()) }

    fun setColor(h: String) { hex = h; store.color = h; ble.send("c", colorCmd(h)) }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Lantern", fontSize = 28.sp, color = TEXT, modifier = Modifier.weight(1f))
        Button(onClick = { if (ble.connected) ble.disconnect() else connect() }) { Text(if (ble.connected) "Disconnect" else "Connect") }
        OutlinedButton(onClick = {
            power = !power
            ble.send("p", if (power) Cmd.on() else Cmd.off())
        }) { Text(if (power) "On" else "Off") }
    }
    Text(ble.state, color = DIM)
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

    fun lab(f1: Int, f7: Int, name: String, r: Int, g: Int, b: Int) {
        val rgb = "%02X%02X%02X".format(r, g, b)
        val fmt = "%02X/%02X".format(f1, f7)
        ble.send("lab", Cmd.colorFmt(f1, f7, r, g, b))
        key = "fmt $fmt $name $rgb"
        ble.note("LAB sent $key")
        shown = Color(r, g, b)
        shownText = "Sent: $name $rgb · format $fmt"
    }

    @Composable
    fun PinRow(label: String, f1: Int, f7: Int) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, color = TEXT, fontSize = 13.sp, modifier = Modifier.weight(1.3f))
            listOf(Triple("Red", 255, 0) to Color.Red, Triple("Green", 0, 255) to Color.Green, Triple("Blue", 0, 0) to Color.Blue)
                .forEach { (t, c) ->
                    val (name, r, g) = t
                    val bl = if (name == "Blue") 255 else 0
                    Button(
                        onClick = { lab(f1, f7, name, r, g, bl) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c, contentColor = if (name == "Blue") Color.White else Color.Black),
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
        "Red (old)" to Cmd.color(255, 0, 0), "Green (old)" to Cmd.color(0, 255, 0), "Blue (old)" to Cmd.color(0, 0, 255),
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
