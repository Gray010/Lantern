package com.gray.lantern

import android.graphics.Color as AColor
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// Radial gradient placed in tile fractions (cx, cy, radius as a share of the width).
private fun radial(cx: Float, cy: Float, r: Float, vararg stops: Pair<Float, Color>): Brush = object : ShaderBrush() {
    override fun createShader(size: Size): Shader = RadialGradientShader(
        Offset(size.width * cx, size.height * cy), size.width * r, stops.map { it.second }, stops.map { it.first },
    )
}

private fun c(v: Long) = Color(0xFF000000 or v)

private class Tile(val name: String, val sub: String, val brushes: List<Brush>, val base: Color = Color.Transparent)

private val TILES = listOf(
    Tile("Sunset", "Warm fade to off", listOf(radial(0.5f, 0.7f, 0.8f, 0f to c(0xFFE2A0), 0.3f to c(0xFF7A1A), 0.6f to c(0xFF3D5E), 1f to c(0x2A0830)))),
    Tile("Candle", "Gentle flicker", listOf(radial(0.5f, 0.55f, 0.5f, 0f to c(0xFFF1C0), 0.4f to c(0xFF9A2E), 0.8f to c(0x3A1504), 1f to c(0x3A1504)))),
    Tile("Fireplace", "Lively embers", listOf(radial(0.5f, 1f, 0.9f, 0f to c(0xFFD36B), 0.4f to c(0xFF4500), 0.85f to c(0x4A0A00), 1f to c(0x4A0A00)))),
    Tile("Lava lamp", "Slow colour blobs", listOf(
        radial(0.3f, 0.35f, 0.35f, 0f to c(0xFF3D5E), 1f to c(0xFF3D5E).copy(alpha = 0f)),
        radial(0.7f, 0.65f, 0.4f, 0f to c(0x9B5CFF), 1f to c(0x9B5CFF).copy(alpha = 0f)),
    ), c(0x1A0B2E)),
    Tile("Slow fade", "Walks your colours", listOf(Brush.linearGradient(listOf(c(0xFF7A1A), c(0xFF3D5E), c(0x9B5CFF), c(0xFFB347))))),
    Tile("Breathing", "Colour in and out", listOf(radial(0.5f, 0.5f, 0.45f, 0f to c(0xC4B0FF), 0.5f to c(0x6B4BD8), 1f to c(0x120A30)))),
    Tile("Breathing guide", "Paced breathing", listOf(radial(0.5f, 0.5f, 0.4f, 0f to c(0xA0FFF4), 0.55f to c(0x18B5A8), 1f to c(0x062420)))),
    Tile("Ocean", "Teal swell", listOf(Brush.verticalGradient(listOf(c(0x2BD8E8), c(0x0A6E9E), c(0x04203A))))),
    Tile("Aurora", "Green, cyan, violet", listOf(Brush.linearGradient(listOf(c(0x051028), c(0x1DF2A0), c(0x48DBFB), c(0x9B5CFF), c(0x051028))))),
)

// Hue + saturation dialog shared by the fade colours and the sync palette.
@Composable
fun HueSatDialog(title: String, initial: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    val f = remember { FloatArray(3).also { AColor.colorToHSV(AColor.parseColor(initial), it) } }
    var h by remember { mutableFloatStateOf(f[0]) }
    var s by remember { mutableFloatStateOf(f[1]) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1B1340), titleContentColor = Frost, textContentColor = Frost,
        confirmButton = { TextButton(onClick = { onDone(hsvHex(h, s)) }) { T("OK", 14, Cyan, bold = true) } },
        dismissButton = { TextButton(onClick = onDismiss) { T("Cancel", 14, Dim) } },
        title = { T(title, 18, head = true) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(32.dp).background(hexColor(hsvHex(h, s)), RoundedCornerShape(8.dp)))
                T("Hue", 13, Dim)
                GSlider(h, 0f..360f, "Hue") { h = it }
                T("Saturation", 13, Dim)
                GSlider(s, 0f..1f, "Saturation") { s = it }
            }
        },
    )
}

private fun clock(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable
fun EffectsScreen(store: Store, runner: Runner, ui: Ui) {
    T("Evening effects", 28, head = true)

    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val run = runner.running
    LaunchedEffect(run) { while (run == "Sunset") { now = SystemClock.elapsedRealtime(); delay(1000) } } // only Sunset shows a countdown
    val name = when (run) { null -> "Nothing running"; MIC -> "Music sync"; else -> run }
    val total = store.sunsetMin * 60_000L
    val elapsed = (now - runner.startedAt).coerceAtLeast(0)
    val sub = if (run == "Sunset") "Running · ${clock((total - elapsed).coerceAtLeast(0))} of ${clock(total)} left" else if (run != null) "Running" else "Pick a mode below"
    val prog by animateFloatAsState(if (run == "Sunset") (elapsed / total.toFloat()).coerceIn(0f, 1f) else 0f, motion())
    Row(
        Modifier.fillMaxWidth().glass(edge = if (run != null) Magenta.copy(alpha = 0.5f) else Edge, glow = if (run != null) Magenta.copy(alpha = 0.5f) else null).padding(12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).background(Brush.verticalGradient(listOf(c(0xFFB347), c(0xFF3D5E), c(0x3A0A2A))), RoundedCornerShape(14.dp)))
        Column(Modifier.weight(1f)) {
            T(sub, 12, Dim)
            T(name, 18, head = true)
            if (run == "Sunset") Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).background(Frost.copy(alpha = 0.12f), RoundedCornerShape(2.dp))) {
                Box(Modifier.fillMaxWidth(prog).fillMaxHeight().background(Brush.horizontalGradient(listOf(Magenta, c(0xFFB347))), RoundedCornerShape(2.dp)))
            }
        }
        Pill("Stop", on = false, enabled = run != null, onClick = { runner.stop() })
    }

    TILES.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            row.forEach { t ->
                val on = run == t.name
                val shape = RoundedCornerShape(18.dp)
                Box(
                    Modifier.weight(1f).height(104.dp).press({ ui.startMode(t.name) }).clip(shape).background(t.base)
                        .let { m -> t.brushes.fold(m) { a, b -> a.background(b) } }
                        .border(1.dp, if (on) Magenta else Edge, shape),
                    Alignment.BottomStart,
                ) {
                    Column(
                        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, c(0x07051A).copy(alpha = 0.85f)))).padding(12.dp, 22.dp, 12.dp, 10.dp),
                    ) {
                        T(t.name, 15, head = true, maxLines = 1)
                        T(t.sub, 11, Frost.copy(alpha = 0.8f), maxLines = 1)
                    }
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }

    var mspeed by remember { mutableIntStateOf(store.mspeed) }
    var sunsetMin by remember { mutableIntStateOf(store.sunsetMin) }
    val fade = remember { mutableStateListOf(*store.fade.toTypedArray()) }
    var editing by remember { mutableStateOf<Int?>(null) }
    Glass {
        Labeled("Speed", "$mspeed%") { GSlider(mspeed.toFloat(), 1f..100f, "Mode speed") { mspeed = it.toInt(); store.mspeed = mspeed } }
        T("Fade colours", 14)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp)) {
            fade.forEachIndexed { i, col ->
                Dot(hexColor(col), "Fade colour ${i + 1}. Tap to edit, long-press to remove", { editing = i }, {
                    if (fade.size > 2) { fade.removeAt(i); store.fade = fade.toList() }
                }, 40)
            }
            if (fade.size < 5) AddDot("Add fade colour") { fade.add(fade.last()); store.fade = fade.toList(); editing = fade.lastIndex }
        }
        T("Sunset length (minutes)", 14)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf(10, 20, 30, 45, 60).forEach { m -> Pill("$m", sunsetMin == m, { sunsetMin = m; store.sunsetMin = m }) }
        }
    }

    editing?.let { i ->
        HueSatDialog("Fade colour ${i + 1}", fade[i], { fade[i] = it; store.fade = fade.toList(); editing = null }, { editing = null })
    }
}
