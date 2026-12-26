@file:OptIn(ExperimentalFoundationApi::class, ExperimentalTextApi::class, ExperimentalMaterial3Api::class)

package com.gray.lantern

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// "Liquid glass" palette. Dim text is Frost at 68%, about 7:1 on the void.
val Cyan = Color(0xFF00F0FF)
val Magenta = Color(0xFFFF00A8)
// AMOLED: true black background (pixels off); Raised is the one lifted surface (dialogs).
val Void = Color.Black
val Raised = Color(0xFF121214)
val Frost = Color(0xFFE2F1FF)
val Indigo = Color(0xFF6366F1)
val Dim = Frost.copy(alpha = 0.68f)
val Edge = Frost.copy(alpha = 0.14f)
val Fill = Frost.copy(alpha = 0.06f)

private fun face(res: Int, vararg w: Int) =
    FontFamily(w.map { Font(res, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })

val Outfit = face(R.font.outfit, 500, 600, 700)
val Inter = face(R.font.inter, 400, 500, 600)
val MonoFont = FontFamily.Monospace

@Composable
fun T(
    s: String, size: Int = 14, color: Color = Frost, head: Boolean = false, bold: Boolean = false, mono: Boolean = false,
    modifier: Modifier = Modifier, align: TextAlign? = null, maxLines: Int = Int.MAX_VALUE,
) = Text(
    s, modifier, color, fontSize = size.sp, textAlign = align, maxLines = maxLines,
    fontFamily = if (mono) MonoFont else if (head) Outfit else Inter,
    fontWeight = if (head || bold) FontWeight.SemiBold else FontWeight.Normal,
    // Tracking and leading follow size: tight on display type, slightly open on small text.
    letterSpacing = if (mono) 0.em else if (size >= 20) (-0.02).em else if (size <= 12) 0.01.em else 0.em,
    lineHeight = if (size >= 20) 1.15.em else 1.4.em,
)

// Small caption above a group, e.g. "AUDIO".
@Composable
fun Cap(s: String, modifier: Modifier = Modifier) =
    Text(s, modifier, Dim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp, fontFamily = Inter)

// The live light colour, used as the accent.
val LocalAccent = compositionLocalOf { Frost }

// Full-strength version of a sent colour, so a dim light still reads; black falls back to the text colour.
fun accentOf(rgb: Int): Color {
    val r = rgb shr 16 and 255; val g = rgb shr 8 and 255; val b = rgb and 255
    val top = maxOf(r, g, b)
    return if (top == 0) Frost else Color(r * 255 / top, g * 255 / top, b * 255 / top)
}

// Animator scale 0 ("remove animations") turns every spring into a snap.
val LocalReduced = staticCompositionLocalOf { false }

@Composable
fun reducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

// Critically damped, so state changes settle without bounce.
@Composable
fun <T> motion(): FiniteAnimationSpec<T> = if (LocalReduced.current) snap() else spring(1f, Spring.StiffnessMediumLow)

@Composable
fun Backdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier.fillMaxSize().background(Void),
    ) { content() }
}

fun Modifier.glass(r: Int = 22, edge: Color = Edge, glow: Color? = null, fill: Color = Fill): Modifier {
    val shape = RoundedCornerShape(r.dp)
    return (if (glow != null) shadow(16.dp, shape, ambientColor = glow, spotColor = glow) else shadow(10.dp, shape, ambientColor = Color.Black, spotColor = Color.Black))
        .background(fill, shape).border(1.dp, edge, shape)
}

// Shrinks on pointer-down, springs back on release. The caller keeps the 48 dp minimum size.
@Composable
fun Modifier.press(onClick: () -> Unit, onLong: (() -> Unit)? = null, enabled: Boolean = true, role: Role = Role.Button): Modifier {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val k by animateFloatAsState(if (down && enabled) 0.95f else 1f, motion())
    return graphicsLayer { scaleX = k; scaleY = k }
        .combinedClickable(src, null, enabled = enabled, role = role, onLongClick = onLong, onClick = onClick)
}

@Composable
fun Glass(modifier: Modifier = Modifier, edge: Color = Edge, glow: Color? = null, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().glass(edge = edge, glow = glow).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)

// Stroke icon from SVG path data on a 24 x 24 grid (the mocks' icons).
@Composable
fun Ico(path: String, size: Dp = 22.dp, tint: Color = Frost, desc: String? = null) {
    val p = remember(path) { PathParser().parsePathString(path).toPath() }
    Canvas(Modifier.size(size).then(if (desc != null) Modifier.semantics { contentDescription = desc } else Modifier)) {
        scale(this.size.width / 24f, Offset.Zero) { drawPath(p, tint, style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

@Composable
fun Pill(
    label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    accent: Color = LocalAccent.current, enabled: Boolean = true, lead: Color? = null, onLong: (() -> Unit)? = null, lines: Int = 1,
) {
    val shape = RoundedCornerShape(50)
    val bg by animateColorAsState(if (on) accent.copy(alpha = 0.18f) else Fill, motion())
    val line by animateColorAsState(if (on) accent else Edge, motion())
    Box(modifier.defaultMinSize(minHeight = 48.dp).alpha(if (enabled) 1f else 0.4f).press(onClick, onLong, enabled).padding(vertical = 6.dp), Alignment.Center, propagateMinConstraints = true) {
        Row(
            Modifier.defaultMinSize(minHeight = 36.dp).background(bg, shape)
                .border(1.dp, line, shape).padding(horizontal = 16.dp, vertical = 8.dp),
            Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            if (lead != null) Box(Modifier.size(20.dp).shadow(8.dp, CircleShape, ambientColor = lead, spotColor = lead).background(lead, CircleShape))
            T(label, 13, bold = on, maxLines = lines)
        }
    }
}

// Round colour chip with a 48 dp touch target around it.
@Composable
fun Dot(c: Color, desc: String, onClick: () -> Unit, onLong: (() -> Unit)? = null, size: Int = 32) {
    Box(Modifier.size(48.dp).press(onClick, onLong).semantics { contentDescription = desc }, Alignment.Center) {
        Box(Modifier.size(size.dp).shadow(10.dp, CircleShape, ambientColor = c, spotColor = c).background(c, CircleShape).border(1.dp, Frost.copy(alpha = 0.3f), CircleShape))
    }
}

@Composable
fun AddDot(desc: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).alpha(if (enabled) 1f else 0.4f).press(onClick, enabled = enabled).semantics { contentDescription = desc }, Alignment.Center) {
        Box(Modifier.size(32.dp).border(1.dp, Frost.copy(alpha = 0.4f), CircleShape), Alignment.Center) { T("+", 16, Dim) }
    }
}

@Composable
fun Toggle(on: Boolean, desc: String, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val x by animateFloatAsState(if (on) 1f else 0f, motion())
    val haptic = LocalHapticFeedback.current
    val accent = LocalAccent.current
    Box(
        Modifier.size(56.dp, 48.dp).alpha(if (enabled) 1f else 0.4f)
            .toggleable(on, enabled = enabled, role = Role.Switch) {
                haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff); onChange(it)
            }.semantics { contentDescription = desc },
        Alignment.CenterEnd, // the switch ends on the margin
    ) {
        Box(
            Modifier.size(48.dp, 28.dp).background(Frost.copy(alpha = 0.18f), RoundedCornerShape(14.dp)),
            Alignment.CenterStart,
        ) {
            // fade the gradient in with the thumb instead of hard-cutting it
            Box(Modifier.matchParentSize().alpha(x).background(accent, RoundedCornerShape(14.dp)))
            // a pale accent would swallow a pale thumb
            Box(Modifier.padding(start = (3f + 20f * x).dp).size(22.dp).background(if (on && accent.luminance() > 0.6f) Void else Frost, CircleShape))
        }
    }
}

// Accent-filled track, or a full-width [rail] gradient (hue and saturation). material3's Slider keeps drag and accessibility.
@Composable
fun GSlider(value: Float, range: ClosedFloatingPointRange<Float>, desc: String, modifier: Modifier = Modifier, rail: Brush? = null, onChange: (Float) -> Unit) {
    val accent = LocalAccent.current
    Slider(
        value, onChange, modifier.semantics { contentDescription = desc }, valueRange = range,
        thumb = { Box(Modifier.size(24.dp).shadow(8.dp, CircleShape).background(Frost, CircleShape).border(2.dp, Void.copy(alpha = 0.25f), CircleShape)) },
        track = { st ->
            val f = ((st.value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
            val shape = RoundedCornerShape(5.dp)
            if (rail != null) Box(Modifier.fillMaxWidth().height(10.dp).background(rail, shape))
            else Box(Modifier.fillMaxWidth().height(10.dp).background(Frost.copy(alpha = 0.12f), shape)) {
                Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(accent, shape))
            }
        },
    )
}

// Label on the left, value on the right, slider underneath.
@Composable
fun Labeled(label: String, value: String, content: @Composable () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { T(label, 14); T(value, 14, bold = true) }
        content()
    }
}

val TABS = listOf(
    "Home" to "M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z",
    "Effects" to "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8z",
    "Music" to "M9 18V5l12-2v13M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0zM21 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0z",
    "Lab" to "M9 3h6M10 3v6L4.5 18.5A1.7 1.7 0 0 0 6 21h12a1.7 1.7 0 0 0 1.5-2.5L14 9V3",
    "Settings" to "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z",
)

// Floating pill bar.
@Composable
fun NavBar(tab: Int, tabs: List<Int>, onTab: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(72.dp).glass(36, Frost.copy(alpha = 0.08f), fill = Color(0xFF161A1E)).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tabs.forEach { i ->
            val (label, icon) = TABS[i]
            val on = i == tab
            val shape = RoundedCornerShape(28.dp)
            val sel by animateFloatAsState(if (on) 1f else 0f, motion())
            val tint by animateColorAsState(if (on) Frost else Dim, motion())
            Column(
                Modifier.weight(1f).fillMaxHeight().press({ onTab(i) }, role = Role.Tab)
                    .background(Frost.copy(alpha = 0.14f * sel), shape)
                    .border(1.dp, Frost.copy(alpha = 0.25f * sel), shape)
                    .semantics { selected = on },
                Arrangement.Center, Alignment.CenterHorizontally,
            ) {
                Ico(icon, tint = tint)
                T(label, 11, tint, maxLines = 1)
            }
        }
    }
}
