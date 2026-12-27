@file:OptIn(ExperimentalLayoutApi::class)

package com.gray.lantern

import androidx.activity.ComponentActivity
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

private val BLURBS = mapOf(
    "Auto" to "Picks for you", "Patterns" to "Multi-colour, moves with the song", "Pulse" to "New colour each beat", "Kick & snare" to "A colour for each drum",
    "Sparkle" to "White glints on hi-hats", "Tempo wash" to "Glides with the BPM", "Ember" to "Slow warm glow",
    "Spectrum" to "Bass, mid and treble", "Beat flash" to "Bright hit, quick fade", "Smooth flow" to "Drifts with the volume", "Slow beat" to "New colour every 4 beats",
    "Harmony" to "Colour follows the chords and melody",
)

private fun blurb(m: SyncMode) = BLURBS[m.name] ?: "Your own style"

private fun pickMode(runner: Runner, store: Store, m: SyncMode) { runner.syncMode = m; store.syncSel = m.name }

// [page] is "" (Music), "patterns" (lock one), "styles" (gallery), "edit:<name>" (editor, empty name = new) or "tune:<built-in>".
@Composable
fun MusicScreen(store: Store, runner: Runner, ui: Ui, page: String, go: (String) -> Unit, back: () -> Unit, openGlow: () -> Unit) {
    when {
        page == "styles" -> StylesPage(store, runner, go, back)
        page == "patterns" -> ChoosePage(runner, back)
        page.startsWith("edit:") -> EditorPage(store, runner, page.removePrefix("edit:"), back)
        page.startsWith("tune:") -> TunePage(store, runner, page.removePrefix("tune:"), back)
        else -> MainPage(store, runner, ui, go, openGlow)
    }
}

@Composable
private fun MainPage(store: Store, runner: Runner, ui: Ui, go: (String) -> Unit, openGlow: () -> Unit) {
    val live = runner.live
    val on = runner.running == MIC || runner.running == SCREEN
    val sel = runner.syncMode
    val auto = sel.name == AUTO.name
    val patterns = sel.name == PATTERN_STYLE.name
    var source by remember { mutableStateOf(store.source) }
    val custom = remember { store.syncModes }
    val tuned = remember { store.tuned }
    val pal = remember(runner.palette, runner.art) { (runner.art ?: runner.palette).map(::hexRgb) }

    Lamp(runner.light, runner.powered, openGlow, Modifier.heightIn(min = 320.dp)) {
        Column(Modifier.align(Alignment.BottomStart).padding(top = 64.dp)) {
            Title(if (runner.running == SCREEN) "Screen colour" else if (runner.running == MIC) nowName(runner, store) else sel.name)
            T(
                when {
                    runner.running == SCREEN -> "Following the screen"
                    runner.running == MIC && patterns -> if (runner.lock != null) "Locked pattern" else "Picked for the ${runner.autoSection.label}"
                    runner.running == MIC && auto -> "Picked by Auto for the ${runner.autoSection.label}"
                    else -> blurb(sel)
                },
                modifier = Modifier.padding(top = 8.dp),
            )
            T(if (!on) "Not running" else if (live.bpm > 0) "${live.bpm} BPM" else "Listening", color = Dim)
        }
    }

    if (runner.running == MIC && (auto || (patterns && runner.lock == null))) {
        val keeping = if (runner.holding) "Keeping ${runner.autoName.ifEmpty { sel.name }}. Tap to let Auto go on." else "Keep this"
        Pill(keeping, runner.holding, { runner.holdStyle(!runner.holding) }, Modifier.fillMaxWidth(), lines = 2)
    }

    SectionHead("Styles", "See all") { go("styles") }
    val stripes = remember(pal, custom, tuned) { pickableModes(custom, tuned).map { it to styleStripes(it, pal, tunedPresets(tuned)) } }
    Row(Modifier.bleed(4.dp).horizontalScroll(rememberScrollState()).height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
        stripes.forEach { (m, cols) ->
            StripeTile(m.name, cols, Modifier.width(112.dp).fillMaxHeight(), on = m.name == sel.name) { pickMode(runner, store, m) }
        }
    }

    var editing by remember { mutableStateOf<Int?>(null) }
    val pals = runner.palette
    if (patterns) PatternBlock(runner, go) else {
        FlowRow(Modifier.bleed(8.dp)) {
            pals.forEachIndexed { i, c ->
                Dot(hexColor(c), "Sync colour ${i + 1}. Tap to edit, long-press to remove", { editing = i }, {
                    if (pals.size > 2) runner.changePalette(pals.filterIndexed { j, _ -> j != i })
                })
            }
            if (pals.size < 12) AddDot("Add sync colour") { runner.changePalette(pals + pals.last()); editing = pals.size }
        }
        var art by remember { mutableStateOf(store.artPal) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            Pill("Album art", art, { art = !art; runner.useArt(art) }, Modifier.weight(1f))
            Pill("Photo", false, { ui.pickPhoto() }, Modifier.weight(1f))
        }
        if (art && !ui.listenerGranted()) {
            T("Album art needs notification access to read the current track.", 12, Dim)
            Pill("Allow notification access", true, { ui.openListenerSettings() }, Modifier.fillMaxWidth())
        } else if (art) T("Using the colours of the current cover" + (if (runner.art == null) " (nothing playing yet)" else ""), 12, Dim)
        if (auto) {
            Pill("Include patterns", runner.autoPatterns, { runner.useAutoPatterns(!runner.autoPatterns) }, Modifier.fillMaxWidth())
            T("Auto mixes in moving patterns that match your colours.", 12, Dim)
        }
    }

    if (auto || patterns) {
        var pace by remember { mutableIntStateOf(store.autoPace) }
        T("Pattern colour changes")
        Segmented(listOf("Slower" to 0, "Normal" to 1, "Faster" to 2), pace) { pace = it; store.autoPace = it }
        var energy by remember { mutableIntStateOf(store.autoEnergy) }
        Labeled("Energy", "$energy") { GSlider(energy.toFloat(), 0f..100f, "Energy") { energy = it.toInt(); store.autoEnergy = energy } }
        T("Higher reaches peak more easily", 12, Dim)
        Pill("Flashing patterns at peaks", runner.flashy, { runner.useFlashy(!runner.flashy) }, Modifier.fillMaxWidth())
        T("Turn off for guests sensitive to flashing lights", 12, Dim)
    }

    Labeled("Brightness", "${runner.bright}%") { GSlider(runner.bright.toFloat(), 1f..100f, "Brightness") { runner.changeBright(it.toInt()) } }
    var psens by remember { mutableIntStateOf(store.psens) }
    Labeled("Sensitivity", "%+.0f dB".format((psens - 50) / 50f * 12f)) {
        GSlider(psens.toFloat(), 1f..100f, "Sensitivity") { psens = it.toInt(); store.psens = psens }
    }
    if (source == "phone") {
        var delay by remember { mutableIntStateOf(store.lightDelay) }
        Labeled("Light delay", "$delay ms") { GSlider(delay.toFloat(), 0f..400f, "Light delay") { delay = it.toInt(); store.lightDelay = delay } }
        T("Raise it if the lights run ahead of a Bluetooth speaker.", 12, Dim)
    }
    Segmented(listOf("Mic" to "mic", "Phone audio" to "phone", "Screen" to "screen"), source) { source = it; store.source = it }
    if (source == "screen") T("Screen colour follows what is on the display. DRM apps (Netflix, Prime, Disney+, Hotstar) show as black.", 12, Dim)
    Btn(if (on) "Stop sync" else "Start sync", { if (on) runner.stop() else ui.startSync() }, Modifier.fillMaxWidth())
    T("Audio is analysed live and never saved.", 12, Dim, modifier = Modifier.fillMaxWidth(), align = TextAlign.Center)

    editing?.let { i ->
        if (i < pals.size) HueSatDialog("Sync colour ${i + 1}", pals[i], { c ->
            runner.changePalette(pals.mapIndexed { j, old -> if (j == i) c else old }); editing = null
        }, { editing = null })
    }
}

@Composable
private fun StylesPage(store: Store, runner: Runner, go: (String) -> Unit, back: () -> Unit) {
    val custom = remember { store.syncModes }
    val tuned = remember { store.tuned }
    val pal = remember(runner.palette, runner.art) { (runner.art ?: runner.palette).map(::hexRgb) }
    PageHead("Styles", back) { Pill("New style", false, { go("edit:") }) }
    val stripes = remember(pal, custom, tuned) { pickableModes(custom, tuned).map { it to styleStripes(it, pal, tunedPresets(tuned)) } }
    Column(Modifier.bleed(4.dp), Arrangement.spacedBy(8.dp)) {
        stripes.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
                row.forEach { (m, cols) ->
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        val now = m.name == runner.syncMode.name && (m.name == AUTO.name || m.name == PATTERN_STYLE.name)
                        val sub = if (now && runner.running == MIC && runner.autoName.isNotEmpty()) "Now playing ${runner.autoName}" else blurb(m)
                        StripeTile(m.name, cols, Modifier.fillMaxWidth(), sub, m.name == runner.syncMode.name) { pickMode(runner, store, m) }
                        if (!m.builtin) Pill("Edit", false, { go("edit:${m.name}") }, Modifier.fillMaxWidth().semantics { contentDescription = "Edit ${m.name}" })
                        else if (m.name != AUTO.name && m.name != PATTERN_STYLE.name)
                            Pill("Tune", false, { go("tune:${m.name}") }, Modifier.fillMaxWidth().semantics { contentDescription = "Tune ${m.name}" })
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// Stands in for the sync colours: pattern colours are fixed.
@Composable
private fun PatternBlock(runner: Runner, go: (String) -> Unit) {
    val locked = runner.lock?.let(::findPattern)
    SectionHead("Pattern", "Choose") { go("patterns") }
    Segmented(listOf("Lantern picks" to false, "Locked" to true), runner.lock != null) { lock ->
        if (!lock) runner.lockPattern(null)
        // keep what is playing; tapping Locked again must not replace the choice
        else if (runner.lock == null) runner.lockPattern(PATTERNS.firstOrNull { it.name == runner.autoName }?.id ?: 0x27)
    }
    T(locked?.name ?: "Changes with the song", 12, Dim)
    if (locked != null) T("Keeps this movement, colours follow the beat", 12, Dim)
}

@Composable
private fun ChoosePage(runner: Runner, back: () -> Unit) {
    PageHead("Choose a pattern", back)
    T("Tap one to lock it. Previews show the colours, not the movement.", 12, Dim)
    PatternPicker(runner.lock) { runner.lockPattern(it) }
}

// The editor's settings on a fake 120 BPM beat, through the same syncFrame() as the real sync. Never touches the strip.
@Composable
private fun ModePreview(mode: SyncMode, pal: List<FloatArray>) {
    val reduced = LocalReduced.current
    val life = (LocalContext.current as ComponentActivity).lifecycle
    var cols by remember { mutableStateOf(List(32) { FloatArray(3) }) }
    LaunchedEffect(mode, pal) {
        val st = SyncState(); var t = 0L
        val p = if (mode.jumps) beatPalette(pal) else pal
        fun step() { t += 60; cols = cols.drop(1) + syncFrame(mode, st, fakeAudio(t, t - 60), p, 60, 1f) }
        repeat(32) { step() }
        if (!reduced) life.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { delay(60); step() } } // idle while off screen
    }
    Stripes(cols, Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(24.dp)).semantics { contentDescription = "Style preview" })
}

// Auto's parts, colour steps and brightness dip: the same for a tuned built-in and for your own style.
@Composable
private fun StyleControls(m: SyncMode, onChange: (SyncMode) -> Unit) {
    T("Use in Auto")
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Section.entries.forEach { s ->
            val on = s in m.parts
            Pill(s.label.replaceFirstChar { it.uppercase() }, on, { onChange(m.copy(parts = if (on) m.parts - s else m.parts + s)) })
        }
    }
    if (m.reacts == Reacts.BEAT && m.name != "Kick & snare" && !m.harmony) {
        T("Change colour every")
        Segmented(listOf("1 beat" to 1, "2 beats" to 2, "4 beats" to 4), m.every) { onChange(m.copy(every = it)) }
    }
    Labeled("Brightness dip", "${m.dip}%") { GSlider(m.dip.toFloat(), 0f..100f, "Brightness dip") { onChange(m.copy(dip = it.toInt())) } }
}

private val NO_FADE = listOf("Ember", "Tempo wash", "Slow beat", "Sparkle") // their speed setting does nothing

@Composable
private fun TunePage(store: Store, runner: Runner, name: String, back: () -> Unit) {
    var m by remember { mutableStateOf(tunedPresets(store.tuned).first { it.name == name }) }
    val pal = remember(runner.palette, runner.art) { (runner.art ?: runner.palette).map(::hexRgb) }
    fun save(n: SyncMode) {
        m = n
        store.tuned = store.tuned.filterNot { it.name == name } + n
        runner.restyle()
    }

    PageHead("Tune $name", back)
    ModePreview(m, pal)
    T("Preview on a 120 BPM beat. The strip isn't touched.", 12, Dim)
    StyleControls(m, ::save)
    if (name !in NO_FADE) {
        val label = if (m.harmony) "Melody amount" else "Fade speed"
        Labeled(label, "${m.speed}%") { GSlider(m.speed.toFloat(), 0f..100f, label) { save(m.copy(speed = it.toInt())) } }
        if (m.harmony) T("0 = chords only", 12, Dim)
    }
    Btn("Reset to default", {
        m = PRESETS.first { it.name == name }
        store.tuned = store.tuned.filterNot { it.name == name }
        runner.restyle()
    }, Modifier.fillMaxWidth(), primary = false)
}

@Composable
private fun EditorPage(store: Store, runner: Runner, editing: String, back: () -> Unit) {
    val custom = remember { store.syncModes }
    val orig = custom.firstOrNull { it.name == editing }
    // a new style starts from the selected one (Auto and Patterns have no settings of their own)
    val presets = tunedPresets(store.tuned)
    val base = orig ?: presets.firstOrNull { it.name == runner.syncMode.name } ?: custom.firstOrNull { it.name == runner.syncMode.name } ?: presets[0]
    var name by rememberSaveable {
        mutableStateOf(orig?.name ?: generateSequence(1) { it + 1 }.map { if (it == 1) "Mine" else "Mine $it" }.first { n -> custom.none { it.name == n } })
    }
    var from by rememberSaveable { mutableStateOf(base.from) }
    var reacts by rememberSaveable { mutableStateOf(base.reacts) }
    var motion by rememberSaveable { mutableStateOf(base.motion) }
    var speed by rememberSaveable { mutableIntStateOf(if (base.harmony) 50 else base.speed) } // Harmony's speed is its melody amount
    var every by rememberSaveable { mutableIntStateOf(base.every) }
    var dip by rememberSaveable { mutableIntStateOf(base.dip) }
    var parts by rememberSaveable { mutableStateOf(orig?.parts ?: emptySet()) } // a new style joins Auto only when ticked
    val clean = name.replace("|", " ").replace("\n", " ").trim()
    val builtIn = pickableModes(emptyList()).any { it.name == clean }
    val pal = remember(runner.palette) { runner.palette.map(::hexRgb) }

    PageHead(if (orig == null) "New style" else "Edit style", back)
    val m = SyncMode(clean, from, reacts, motion, speed, every = every, dip = dip, parts = parts)
    ModePreview(m, pal)
    T("Preview on a 120 BPM beat. The strip isn't touched.", 12, Dim)
    OutlinedTextField(
        name, { name = it.take(30) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
        label = { T("Name", 12, Dim) }, textStyle = TextStyle(color = Frost, fontFamily = Inter),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Frost, unfocusedBorderColor = Edge, cursorColor = Frost, focusedTextColor = Frost, unfocusedTextColor = Frost),
    )
    if (builtIn) T("That name belongs to a built-in style.", 12, Dim)
    T("Colours from")
    Segmented(listOf("Your colours" to From.PALETTE, "Spectrum" to From.SPECTRUM), from) { from = it }
    T("Reacts to")
    Segmented(listOf("Beat" to Reacts.BEAT, "Volume" to Reacts.VOLUME), reacts) { reacts = it }
    T("Motion")
    Segmented(listOf("Step" to Motion.STEP, "Flash" to Motion.FLASH, "Drift" to Motion.DRIFT), motion) { motion = it }
    Labeled("Speed", "$speed%") { GSlider(speed.toFloat(), 0f..100f, "Style speed") { speed = it.toInt() } }
    StyleControls(m) { every = it.every; dip = it.dip; parts = it.parts }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Btn(if (orig == null) "Cancel" else "Delete", {
            if (orig != null) {
                store.syncModes = custom - orig
                runner.restyle()
                if (runner.syncMode.name == orig.name) pickMode(runner, store, PRESETS[0])
            }
            back()
        }, Modifier.weight(1f), primary = false)
        Btn("Save style", {
            // drop the renamed original, then replace a same-named style in place
            val list = custom.filterNot { orig != null && it.name == orig.name && orig.name != clean }
            store.syncModes = if (list.any { it.name == clean }) list.map { if (it.name == clean) m else it } else list + m
            runner.restyle()
            pickMode(runner, store, m); back()
        }, Modifier.weight(1f), enabled = clean.isNotEmpty() && !builtIn)
    }
}
