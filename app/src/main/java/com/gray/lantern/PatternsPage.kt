@file:OptIn(ExperimentalLayoutApi::class)

package com.gray.lantern

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// The controller's built-in patterns, one group at a time.
@Composable
fun PatternsPage(ble: Ble, store: Store, runner: Runner, back: () -> Unit) {
    PageHead("Patterns", back) { if (runner.pattern != null) Pill("Stop", false, { runner.stop() }) }
    T("The controller runs these itself. Previews show the colours, not the movement.", 12, Dim)

    var fspeed by remember { mutableIntStateOf(store.fspeed) }
    Labeled("Speed", "$fspeed") {
        GSlider(fspeed.toFloat(), 0f..100f, "Pattern speed") { fspeed = it.toInt(); store.fspeed = fspeed; ble.send("sp", Cmd.speed(fspeed)) }
    }
    PatternPicker(runner.pattern, runner::playPattern)
}

// Group pills, direction switch and tiles; [current] is the marked pattern number.
@Composable
fun PatternPicker(current: Int?, pick: (Int) -> Unit) {
    val playing = current?.let(::findPattern)
    var group by rememberSaveable { mutableStateOf(playing?.group ?: PATTERN_GROUPS[0]) }
    var reverse by rememberSaveable { mutableStateOf(playing != null && playing.back == current) }

    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        PATTERN_GROUPS.forEach { g -> Pill(g, g == group, { group = g }) }
    }
    val words = if (group == "Open & close") "Close" to "Open" else "Forward" to "Back"
    Segmented(listOf(words.first to false, words.second to true), reverse) { r ->
        reverse = r
        val next = playing?.inDirection(r)
        if (next != null && next != current) pick(next)
    }

    val tiles = remember(group) { PATTERNS.filter { it.group == group }.map { it to patternStripes(it) } }
    Column(Modifier.bleed(4.dp), Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
                row.forEach { (p, cols) ->
                    StripeTile(p.name, cols, Modifier.weight(1f).fillMaxHeight(), on = p == playing) { pick(p.inDirection(reverse)) }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
