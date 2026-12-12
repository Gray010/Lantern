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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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

@Composable
private fun TestsTab(ble: Ble, store: Store) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    Text("Experiments for the next build. Run them, then tap Copy log and paste it to Claude.", color = DIM)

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
    fun step(d: Int) { fx = (fx + d).coerceIn(0, 255); store.fx = fx }
    val fxName = "Effect $fx (0x${"%02X".format(fx)})"
    Section("4 Built-in effects") {
        Dim("Why: maps effect numbers 0–255 (command from the capture; 39–41 = Water 1–3, 144 unconfirmed).")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { step(-1) }) { Text("◀") }
            Text("$fx (0x${"%02X".format(fx)})", color = TEXT, fontSize = 18.sp)
            OutlinedButton(onClick = { step(1) }) { Text("▶") }
            Button(onClick = {
                ble.send("e", Cmd.effect(fx)); ble.send("sp", Cmd.speed(fspeed))
            }) { Text("Play") }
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
    Section("6 Raw hex") {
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
