package com.gray.lantern

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val STEPS = listOf(
    "White" to Triple(255, 255, 255), "Red" to Triple(255, 0, 0), "Yellow" to Triple(255, 255, 0), "Green" to Triple(0, 255, 0),
    "Cyan" to Triple(0, 255, 255), "Blue" to Triple(0, 0, 255), "Magenta" to Triple(255, 0, 255),
)
private val CHANNELS = listOf("Red", "Green", "Blue")

// Seven colours shown on screen and sent to the strip; nudge each channel until the strip looks like the swatch.
@Composable
fun MatchScreen(ble: Ble, store: Store, runner: Runner, onClose: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    var table by remember { mutableStateOf(store.fix) }
    val (name, rgb) = STEPS[step]
    val (r, g, b) = rgb

    // Anchors are sent with this step's own gains only (white's gains for white, and so on), no interpolation.
    fun show() {
        runner.stop(false)
        runner.tap()
        val k = FloatArray(3) { table[step * 3 + it] }
        ble.send("c", Cmd.color((r * k[0]).roundToInt().coerceIn(0, 255), (g * k[1]).roundToInt().coerceIn(0, 255), (b * k[2]).roundToInt().coerceIn(0, 255)))
    }
    fun nudge(ch: Int, d: Int) { table = ColorFix.nudge(table, step, ch, d); store.fix = table; show() }
    DisposableEffect(step) { show(); onDispose { } }
    DisposableEffect(Unit) { onDispose { ble.send("c", colorCmd(store.color)) } } // back to the saved colour

    Glass {
        T("Match colours", 24, head = true)
        T("Step ${step + 1} of ${STEPS.size}: $name. Tap ◀ ▶ until the strip looks like the swatch.", 13, Dim)
        Box(Modifier.fillMaxWidth().height(96.dp).background(Color(r, g, b), RoundedCornerShape(18.dp)))
        CHANNELS.forEachIndexed { ch, label ->
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                T(label, 15)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill("◀", false, { nudge(ch, -1) })
                    T("${(table[step * 3 + ch] * 100).roundToInt()}%", 15, bold = true, modifier = Modifier.height(24.dp), align = TextAlign.Center)
                    Pill("▶", false, { nudge(ch, 1) })
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Pill("Back", false, { step-- }, enabled = step > 0)
        Pill(if (step == STEPS.size - 1) "Done" else "Next", true, { if (step == STEPS.size - 1) onClose() else step++ })
        Pill("Reset", false, { table = ColorFix.IDENTITY.copyOf(); store.fix = table; show() })
        Pill("Exit", false, onClose)
    }
}
