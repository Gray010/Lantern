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
private fun orderText(o: IntArray) = o.indices.joinToString(" · ") { "slot ${it + 4} ${CHANNELS[o[it]].lowercase()}" }

// Seven colours shown on screen and sent to the strip; nudge each channel until the strip looks like the swatch.
@Composable
fun MatchScreen(ble: Ble, store: Store, runner: Runner, onClose: () -> Unit) {
    var phase by remember { mutableIntStateOf(0) } // 0 = step A (slot 4), 1 = step B (slot 5), 2 = confirm, 3 = colour steps
    var slot4 by remember { mutableIntStateOf(0) }
    var slot5 by remember { mutableIntStateOf(0) }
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
    DisposableEffect(step, phase) {
        if (phase == 3) show() else {
            runner.stop(false)
            runner.tap()
            ble.send("c", when (phase) { 0 -> Cmd.rawFmt(0x00, 0x00, 255, 0, 0); 1 -> Cmd.rawFmt(0x00, 0x00, 0, 255, 0); else -> Cmd.color(255, 0, 0) })
        }
        onDispose { }
    }
    DisposableEffect(Unit) { onDispose { ble.send("c", colorCmd(store.color)) } } // back to the saved colour

    if (phase < 3) {
        Glass {
            T("Strip colour order", 24, head = true)
            T("Saved order: ${orderText(store.pinOrder)}", 13, Dim)
            when (phase) {
                0, 1 -> {
                    Cap(if (phase == 0) "STEP A" else "STEP B")
                    T(if (phase == 0) "Which colour is the strip now?" else "Which colour is it now? (a different one)", 15)
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                        CHANNELS.forEachIndexed { ch, label ->
                            Pill(label, false, {
                                if (phase == 0) { slot4 = ch; phase = 1 } else { slot5 = ch; store.pinOrder = intArrayOf(slot4, slot5, 3 - slot4 - ch); phase = 2 }
                            }, Modifier.weight(1f), enabled = phase == 0 || ch != slot4)
                        }
                    }
                }
                else -> {
                    T("Saved: ${orderText(store.pinOrder)}", 13)
                    T("Strip red now?", 15)
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                        Pill("Yes, next", true, { phase = 3 })
                        Pill("No, redo", false, { phase = 0 })
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Pill("Keep saved order", false, { phase = 3 })
            Pill("Exit", false, onClose)
        }
        return
    }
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
