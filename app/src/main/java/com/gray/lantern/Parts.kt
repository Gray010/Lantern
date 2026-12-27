package com.gray.lantern

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

// Shared pieces of the screens. Spacing scale: 4, 8, 12, 16, 24; screen margin 20.
val MARGIN = 20.dp
private val PILL = RoundedCornerShape(50)

// Widens a row by [x] on each side, so the previews inside padded tiles and dots still line up with the text margin.
fun Modifier.bleed(x: Dp) = layout { m, c ->
    val extra = x.roundToPx() * 2
    val p = m.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
    layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
}

// Big hero title; wraps rather than clips.
@Composable
fun Title(s: String) = T(s, 47, head = true)

@Composable
fun PageHead(title: String, onBack: (() -> Unit)? = null, action: @Composable () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        // the chevron's own inset is taken off, so it sits on the margin
        if (onBack != null) Box(Modifier.size(48.dp).press(onBack), Alignment.CenterStart) { Box(Modifier.offset(x = (-7).dp)) { Ico("M15 5l-7 7 7 7", desc = "Back") } }
        T(title, 28, head = true, modifier = Modifier.weight(1f))
        action()
    }

// 8 dp on top of the page's 16 dp gap: 24 dp before every section.
@Composable
fun SectionHead(title: String, action: String? = null, onAction: () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        T(title, 18, head = true, modifier = Modifier.semantics { heading() })
        if (action != null) Box(Modifier.heightIn(min = 48.dp).press(onAction), Alignment.CenterEnd) { T(action, 13) }
    }

// Pale pill for the main action, faint pill for the others.
@Composable
fun Btn(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true, enabled: Boolean = true) =
    Box(
        modifier.heightIn(min = 56.dp).alpha(if (enabled) 1f else 0.4f).press(onClick, enabled = enabled)
            .background(if (primary) Frost else Frost.copy(alpha = 0.08f), PILL).padding(horizontal = 24.dp, vertical = 12.dp),
        Alignment.Center,
    ) { T(label, 16, if (primary) Void else Frost, head = true, align = TextAlign.Center) }

// Equal-width segments.
@Composable
fun <V> Segmented(opts: List<Pair<String, V>>, cur: V, onPick: (V) -> Unit) =
    Row(
        Modifier.fillMaxWidth().background(Frost.copy(alpha = 0.08f), RoundedCornerShape(28.dp)).padding(4.dp).height(IntrinsicSize.Min),
        Arrangement.spacedBy(4.dp),
    ) {
        opts.forEach { (label, v) ->
            val on = v == cur
            Box(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).press({ onPick(v) }, role = Role.RadioButton)
                    .background(if (on) Frost.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(24.dp))
                    .semantics { selected = on }.padding(4.dp),
                Alignment.Center,
            ) { T(label, 13, if (on) Frost else Dim, bold = on, align = TextAlign.Center) }
        }
    }

// Colour over time, left to right. Static, so nothing animates.
@Composable
fun Stripes(cols: List<FloatArray>, modifier: Modifier) =
    Canvas(modifier) {
        val w = size.width / cols.size
        cols.forEachIndexed { i, c -> drawRect(Color(packRgb(c) or (0xFF shl 24)), Offset(i * w, 0f), Size(w + 1f, size.height)) }
    }

@Composable
fun StripeTile(
    label: String, cols: List<FloatArray>, modifier: Modifier = Modifier, sub: String? = null, on: Boolean = false,
    onLong: (() -> Unit)? = null, onClick: () -> Unit,
) {
    val outer = RoundedCornerShape(20.dp)
    Column(
        modifier.heightIn(min = 65.dp).press(onClick, onLong).border(2.dp, if (on) Frost else Color.Transparent, outer)
            .semantics { selected = on }.padding(4.dp),
    ) {
        Stripes(cols, Modifier.fillMaxWidth().height(25.dp).clip(RoundedCornerShape(11.dp)))
        // 8 dp between preview and text, and the same under the text (4 here + 4 of tile padding)
        T(label, 13, bold = on, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = if (sub == null) 4.dp else 0.dp))
        if (sub != null) T(sub, 12, Dim, modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp))
    }
}

// Glow and drawn light strip behind a screen's title; tapping it opens the full-screen glow.
@Composable
fun Lamp(rgb: Int, lit: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val glow = accentOf(rgb)
    Box(modifier.fillMaxWidth().clickable(onClickLabel = "Open full-screen glow", onClick = onOpen)) {
        Canvas(Modifier.matchParentSize()) {
            val side = MARGIN.toPx(); val up = 200.dp.toPx(); val y = 32.dp.toPx(); val r = 340.dp.toPx()
            val w = size.width + side * 2
            if (lit) drawRect(
                Brush.radialGradient(listOf(glow.copy(alpha = 0.55f), Color.Transparent), Offset(size.width / 2, y), r),
                Offset(-side, -up), Size(w, up + y + r),
            )
            val led = 9.dp.toPx()
            repeat(24) { i ->
                val x = -side + w * (i + 0.5f) / 24
                if (lit) drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.6f), Color.Transparent), Offset(x, y), led * 1.6f), led * 1.6f, Offset(x, y))
                drawRoundRect(
                    if (lit) androidx.compose.ui.graphics.lerp(glow, Color.White, 0.7f) else Color(0xFF34363A),
                    Offset(x - led / 2, y - led / 2), Size(led, led), CornerRadius(2.dp.toPx()),
                )
            }
        }
        content()
    }
}

// Preview colours for a sync style: the real syncFrame() on the fake 120 BPM song, 6 s of it.
fun styleStripes(m: SyncMode, pal: List<FloatArray>, presets: List<SyncMode> = PRESETS): List<FloatArray> {
    if (m.name == AUTO.name) return listOf("Ember", "Tempo wash", "Pulse").flatMap { n -> styleStripes(presets.first { it.name == n }, pal).take(20) }
    if (m.name == PATTERN_STYLE.name) return listOf(0x27, 0x93, 0x4D).flatMap { patternStripes(findPattern(it)!!) }
    val s = SyncState()
    val p = if (m.jumps) beatPalette(pal) else pal
    return (1..120).map { syncFrame(m, s, fakeAudio(it * 50L, it * 50L - 50), p, 50, 1f) }.filterIndexed { i, _ -> i % 2 == 0 }
}

// Preview colours for an evening effect.
fun effectStripes(name: String, fade: List<FloatArray>, color: FloatArray): List<FloatArray> = List(60) { i ->
    val t = i / 5f
    fun n(a: Float) = 0.5f + 0.25f * sin(t * a) + 0.25f * sin(t * a * 2.7f + 1)
    when (name) {
        "Candle" -> mix(CANDLE[1], CANDLE[2], n(3.1f))
        "Fireplace" -> mix(FIRE[2], FIRE[3], n(5.3f))
        "Lava lamp" -> mix(LAVA[0], LAVA[2], n(0.8f))
        "Slow fade" -> cyc(fade, t / 3)
        "Breathing" -> scale(color, 0.12f + 0.88f * sin(t * PI.toFloat() / 4).let { it * it })
        "Breathing guide" -> scale(color, 0.08f + 0.92f * guideLevel(t * 1.17f))
        "Ocean" -> mix(OCEAN_A, OCEAN_B, n(1.1f))
        "Aurora" -> cyc(AURORA, t / 3)
        else -> color
    }
}

// What the light is showing right now, for titles and the glow view.
fun nowName(runner: Runner, store: Store): String = when (val r = runner.running) {
    null -> runner.pattern?.let { findPattern(it)?.name } ?: store.presets.firstOrNull { it.second.equals(store.color, true) }?.first ?: "Custom colour"
    MIC -> runner.syncMode.name.let { if (it == AUTO.name || it == PATTERN_STYLE.name) runner.autoName.ifEmpty { it } else it }
    SCREEN -> "Screen colour"
    else -> r
}
