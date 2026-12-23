package com.gray.lantern

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// The light colour over the whole screen. Swipe down, Back or the bottom text closes it.
@Composable
fun GlowScreen(runner: Runner, store: Store, onClose: () -> Unit) {
    // a little darker than the raw colour, so the pale text stays readable on white or yellow
    val c = lerp(accentOf(runner.light), Void, if (runner.powered) 0.35f else 0.9f)
    val sub = when (runner.running) {
        MIC -> listOfNotNull(
            when (runner.syncMode.name) {
                AUTO.name -> "Auto, ${runner.autoSection.label}"
                PATTERN_STYLE.name -> "Patterns, ${runner.autoSection.label}"
                else -> "Music sync"
            },
            runner.live.bpm.takeIf { it > 0 }?.let { "$it BPM" },
        ).joinToString(", ")
        SCREEN -> "Screen sync"
        null -> if (runner.pattern != null) "Controller pattern" else "Static colour"
        else -> "Evening effect"
    }
    Box(
        Modifier.fillMaxSize().background(Void).background(Brush.verticalGradient(listOf(c, lerp(c, Void, 0.8f))))
            .pointerInput(Unit) { detectTapGestures {} } // swallows taps meant for the page underneath
            .pointerInput(Unit) {
                var dragged = 0f
                detectVerticalDragGestures(onDragStart = { dragged = 0f }) { _, d -> dragged += d; if (dragged > 80.dp.toPx()) onClose() }
            },
    ) {
        Column(Modifier.align(Alignment.Center).padding(MARGIN), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            T(nowName(runner, store), 56, head = true, align = TextAlign.Center)
            T(sub, 16, align = TextAlign.Center)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(MARGIN),
            Arrangement.spacedBy(24.dp), Alignment.CenterHorizontally,
        ) {
            if (runner.running != null || runner.pattern != null) Btn("Stop", { runner.stop() }, Modifier.size(104.dp))
            Box(Modifier.heightIn(min = 48.dp).press(onClose), Alignment.Center) { T("Swipe down to close", 13) }
        }
    }
}
