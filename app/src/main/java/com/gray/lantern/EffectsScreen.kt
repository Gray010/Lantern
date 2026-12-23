package com.gray.lantern

import android.graphics.Color as AColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val EFFECTS = listOf(
    "Candle" to "Gentle flicker", "Fireplace" to "Lively embers", "Lava lamp" to "Slow colour blobs", "Slow fade" to "Walks your colours",
    "Breathing" to "Colour in and out", "Breathing guide" to "In 4, hold 4, out 6", "Ocean" to "Teal swell", "Aurora" to "Green, cyan, violet",
)

// Hue + saturation dialog shared by the fade colours and the sync palette.
@Composable
fun HueSatDialog(title: String, initial: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    val f = remember { FloatArray(3).also { AColor.colorToHSV(AColor.parseColor(initial), it) } }
    var h by remember { mutableFloatStateOf(f[0]) }
    var s by remember { mutableFloatStateOf(f[1]) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Raised, titleContentColor = Frost, textContentColor = Frost,
        confirmButton = { TextButton(onClick = { onDone(hsvHex(h, s)) }) { T("OK", 14, Frost, bold = true) } },
        dismissButton = { TextButton(onClick = onDismiss) { T("Cancel", 14, Dim) } },
        title = { T(title, 18, head = true) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().height(32.dp).background(hexColor(hsvHex(h, s)), RoundedCornerShape(8.dp)))
                T("Hue", 13, Dim)
                GSlider(h, 0f..360f, "Hue") { h = it }
                T("Saturation", 13, Dim)
                GSlider(s, 0f..1f, "Saturation") { s = it }
            }
        },
    )
}

// [page] is "" (Effects) or "patterns".
@Composable
fun EffectsScreen(ble: Ble, store: Store, runner: Runner, ui: Ui, page: String, go: (String) -> Unit, back: () -> Unit, openGlow: () -> Unit) {
    if (page == "patterns") PatternsPage(ble, store, runner, back) else EffectsPage(store, runner, ui, go, openGlow)
}

@Composable
private fun EffectsPage(store: Store, runner: Runner, ui: Ui, go: (String) -> Unit, openGlow: () -> Unit) {
    val run = runner.running
    val active = run != null || runner.pattern != null
    Lamp(runner.light, runner.powered, openGlow) {
        Row(Modifier.fillMaxWidth().padding(top = 116.dp, bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Title(if (!active) "No effect" else nowName(runner, store))
                T(
                    when {
                        run != null -> EFFECTS.firstOrNull { it.first == run }?.second ?: "Sync is running"
                        active -> "Controller pattern"
                        else -> "Tap one to run it"
                    },
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (active) Btn("Stop", { runner.stop() })
        }
    }

    SectionHead("Patterns", "See all") { go("patterns") }
    T("Multi-colour patterns the controller runs itself.", 12, Dim)

    var mspeed by remember { mutableIntStateOf(store.mspeed) }
    Labeled("Effect speed", "$mspeed%") { GSlider(mspeed.toFloat(), 1f..100f, "Mode speed") { mspeed = it.toInt(); store.mspeed = mspeed } }

    val fade = remember { mutableStateListOf(*store.fade.toTypedArray()) }
    val stripes = remember(fade.toList(), store.color) {
        val pal = fade.map(::hexRgb)
        EFFECTS.map { it to effectStripes(it.first, pal, hexRgb(store.color)) }
    }
    Column(Modifier.bleed(4.dp), Arrangement.spacedBy(8.dp)) {
        stripes.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
                row.forEach { (e, cols) ->
                    StripeTile(e.first, cols, Modifier.weight(1f).fillMaxHeight(), e.second, run == e.first) { ui.startMode(e.first) }
                }
            }
        }
    }

    var editing by remember { mutableStateOf<Int?>(null) }
    SectionHead("Fade colours")
    Row(Modifier.fillMaxWidth().bleed(8.dp)) {
        fade.forEachIndexed { i, col ->
            Dot(hexColor(col), "Fade colour ${i + 1}. Tap to edit, long-press to remove", { editing = i }, {
                if (fade.size > 2) { fade.removeAt(i); store.fade = fade.toList() }
            })
        }
        if (fade.size < 5) AddDot("Add fade colour") { fade.add(fade.last()); store.fade = fade.toList(); editing = fade.lastIndex }
    }

    editing?.let { i ->
        HueSatDialog("Fade colour ${i + 1}", fade[i], { fade[i] = it; store.fade = fade.toList(); editing = null }, { editing = null })
    }
}
