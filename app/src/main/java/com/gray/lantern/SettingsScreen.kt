package com.gray.lantern

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val ORDERS = listOf("RGB", "RBG", "GRB", "GBR", "BRG", "BGR")
private val CH = listOf('R' to "Red", 'G' to "Green", 'B' to "Blue")

// A row of the settings list: title, small print, control on the right, hairline underneath.
@Composable
private fun SetLine(title: String, sub: String, modifier: Modifier = Modifier, control: @Composable () -> Unit) =
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { T(title); T(sub, 12, Dim) }
            control()
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Frost.copy(alpha = 0.08f)))
    }

@Composable
private fun SetRow(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) = SetLine(title, sub) { Toggle(on, title, onChange = onChange) }

@Composable
private fun LinkRow(title: String, sub: String, onClick: () -> Unit) =
    SetLine(title, sub, Modifier.press(onClick)) { Box(Modifier.offset(x = 6.dp)) { Ico("M9 5l7 7-7 7", 18.dp, Dim) } } // flush with the switches

@Composable
private fun Updates(updater: Updater) {
    T("Installed version ${updater.version}")
    val s = updater.state
    when (s) {
        UpdateState.None -> {}
        UpdateState.Checking -> T("Checking…", 13, Dim)
        UpdateState.UpToDate -> T("You have the latest version.", 13, Dim)
        is UpdateState.Available -> {
            T("${s.release.name} is available")
            if (s.release.notes.isNotBlank()) Notes(parseNotes(s.release.notes))
            Btn("Update now", { updater.install(s.release) }, Modifier.fillMaxWidth())
        }
        is UpdateState.Downloading -> {
            T("Downloading ${(s.fraction * 100).toInt()}%", 13, Dim)
            LinearProgressIndicator(progress = { s.fraction }, modifier = Modifier.fillMaxWidth())
        }
        is UpdateState.Failed -> T(s.message, 13, Dim)
    }
    Btn("Check for updates", { updater.check() }, Modifier.fillMaxWidth(), primary = false, enabled = s != UpdateState.Checking && s !is UpdateState.Downloading)
    T("Lantern uses the internet only to look for updates on GitHub. Audio never leaves your phone.", 12, Dim)
    WhatsNew()
}

// The changelog that came with this build: the newest version open, older ones behind a button.
@Composable
private fun WhatsNew() {
    val context = LocalContext.current
    val log by produceState(emptyList<List<NoteLine>>()) {
        value = withContext(Dispatchers.IO) { changelog(context.assets.open("CHANGELOG.md").bufferedReader().use { it.readText() }) }
    }
    var older by remember { mutableStateOf(false) }
    if (log.isEmpty()) return
    SectionHead("What's new")
    Notes(log.first())
    Btn(if (older) "Hide older versions" else "Show older versions", { older = !older }, Modifier.fillMaxWidth(), primary = false)
    if (older) log.drop(1).forEach { Notes(it) }
}

@Composable
private fun Notes(lines: List<NoteLine>) =
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        val title = Modifier.padding(top = 8.dp).semantics { heading() }
        lines.forEach {
            when (it.kind) {
                NoteKind.MINOR -> T(it.text, 16, head = true, modifier = title)
                NoteKind.PATCH -> T(it.text, 14, bold = true, modifier = title)
                NoteKind.BULLET -> T("• ${it.text}", 13, Dim)
                NoteKind.TEXT -> T(it.text, 12, Dim)
            }
        }
    }

private val SUBPAGES = mapOf(
    "strip" to "Strip and connection", "order" to "Colour order", "startup" to "Startup",
    "notify" to "Notification and tile", "rates" to "Send rates", "backup" to "Back up and restore",
    "updates" to "Updates",
)

// [page] is "" for the list, otherwise a key of SUBPAGES.
@Composable
fun SettingsScreen(ble: Ble, store: Store, runner: Runner, ui: Ui, page: String, go: (String) -> Unit, back: () -> Unit) {
    var ver by remember { mutableIntStateOf(0) } // bumped by reset so every remembered value re-reads the store
    key(ver) {
        var pins by remember { mutableStateOf(store.pins) }
        var fmt by remember { mutableStateOf(store.fmt) }
        var wm by remember { mutableIntStateOf(store.writeMode) }
        var idle by remember { mutableIntStateOf(store.idleMin) }
        var mr by remember { mutableIntStateOf(store.modeRate) }
        var sr by remember { mutableIntStateOf(store.syncRate) }
        var onOpen by remember { mutableStateOf(store.connectOnOpen) }
        var drops by remember { mutableStateOf(store.drops) }
        var autoSync by remember { mutableStateOf(store.autoSync) }
        var art by remember { mutableStateOf(store.artPal) }
        var onConn by remember { mutableStateOf(store.onConnect) }
        var startTab by remember { mutableIntStateOf(store.startTab) }
        var showLab by remember { mutableStateOf(store.showLab) }
        var nc by remember { mutableStateOf(store.notifControls) }
        var tileAct by remember { mutableStateOf(store.tileAction) }
        var confirm by remember { mutableStateOf(false) }
        var step by remember { mutableIntStateOf(0) } // Find pin order: 0 = idle, else the slot being shown (1..3)
        var seen by remember { mutableStateOf("") }
        var bad by remember { mutableStateOf(false) }
        val updater = (LocalContext.current.applicationContext as LanternApp).updater

        fun repush() { if (runner.running == null) runner.sendSaved() }
        fun applyCmd() { store.applyCmd(); repush() }
        fun lit(slot: Int) { runner.stop(); ble.send("c", Cmd.rawFmt(Cmd.fmt1, Cmd.fmt7, if (slot == 1) 255 else 0, if (slot == 2) 255 else 0, if (slot == 3) 255 else 0)) }
        fun answer(c: Char) {
            seen += c
            if (seen.length < 3) { step = seen.length + 1; lit(step); return }
            if (seen.toSet().size == 3) { pins = seen; store.pins = seen; step = 0; applyCmd() }
            else { bad = true; seen = ""; step = 1; lit(1) }
        }

        PageHead(SUBPAGES[page] ?: "Settings", if (page.isEmpty()) null else back)
        when (page) {
            "order" -> {
                T("If Red doesn't look red, run Find pin order below, or pick the order that makes the test colours right.", 12, Dim)
                Segmented(ORDERS.map { it to it }, pins) { pins = it; store.pins = it; applyCmd() }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                    CH.forEach { (c, n) ->
                        val rgb = intArrayOf(if (c == 'R') 255 else 0, if (c == 'G') 255 else 0, if (c == 'B') 255 else 0)
                        Btn(n, { runner.stop(); ble.send("c", Cmd.color(rgb[0], rgb[1], rgb[2])) }, Modifier.weight(1f), primary = false, enabled = ble.connected)
                    }
                }
                if (step == 0) {
                    Btn("Find pin order", { bad = false; seen = ""; step = 1; lit(1) }, Modifier.fillMaxWidth(), primary = false, enabled = ble.connected)
                    if (bad) T("Not a valid order, try again", 12)
                } else {
                    T("Step $step of 3: which colour is the strip showing?")
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { CH.forEach { (c, n) -> Btn(n, { answer(c) }, Modifier.weight(1f), primary = false) } }
                    Btn("Cancel", { step = 0; seen = ""; repush() }, Modifier.fillMaxWidth(), primary = false)
                }
                SectionHead("Colour format")
                T("Bytes 1 and 7 of the colour command. Leave on 00/00 unless the colours look wrong in every order.", 12, Dim)
                Segmented(FORMATS.map { it to it }, fmt) { fmt = it; store.fmt = it; applyCmd() }
            }
            "strip" -> {
                T(ble.state)
                T("Saved strip ${store.mac}", 12, Dim, mono = true)
                Btn(if (ble.connected) "Disconnect" else "Connect", { if (ble.connected) ble.disconnect() else ui.connect() }, Modifier.fillMaxWidth(), primary = !ble.connected)
                Btn("Pair a different strip", { ui.pair() }, Modifier.fillMaxWidth(), primary = false)
                T("Write type")
                Segmented(listOf("Auto" to Ble.WRITE_AUTO, "With response" to Ble.WRITE_WITH_RESPONSE, "Without" to Ble.WRITE_NO_RESPONSE), wm) { wm = it; store.writeMode = it; ble.writeMode = it }
                T("Disconnect when idle (minutes)")
                Segmented(listOf("1" to 1, "5" to 5, "15" to 15, "30" to 30, "Never" to 0), idle) { idle = it; store.idleMin = it }
            }
            "rates" -> {
                T("Evening modes, updates per second")
                Segmented(listOf(5, 10, 15, 20).map { "$it" to it }, mr) { mr = it; store.modeRate = it }
                T("Mic and phone sync, updates per second")
                Segmented(listOf(10, 15, 20).map { "$it" to it }, sr) { sr = it; store.syncRate = it }
                T("Takes effect the next time a mode or sync starts.", 12, Dim)
            }
            "startup" -> {
                T("When the strip connects")
                Segmented(listOf("Restore colour" to "restore", "Restore + turn on" to "on", "Do nothing" to "none"), onConn) { onConn = it; store.onConnect = it }
                T("Open on tab")
                Segmented(TABS.mapIndexed { i, t -> t.first to i }, startTab) { startTab = it; store.startTab = it }
            }
            "notify" -> {
                SetRow("Notification controls", "Buttons and media style on the running notification. Takes effect the next time a mode starts.", nc) { nc = it; store.notifControls = it }
                T("Tile tap")
                Segmented(listOf("Power" to "power", "Last mode" to "last"), tileAct) { tileAct = it; store.tileAction = it }
                T("Last mode starts (or stops) the last evening mode you ran; with none yet it opens the app.", 12, Dim)
            }
            "backup" -> {
                T("Saves every setting, scene, preset, palette, sync style and the saved strip to a file you choose. Restore replaces all of them.", 12, Dim)
                Btn("Save to a file", { ui.backup() }, Modifier.fillMaxWidth(), primary = false)
                Btn("Restore from a file", { ui.restore() }, Modifier.fillMaxWidth(), primary = false)
            }
            "updates" -> Updates(updater)
            else -> {
                Column {
                    SetRow("Connect when the app opens", "Goes straight to your strip", onOpen) { onOpen = it; store.connectOnOpen = it }
                    SetRow("Auto-start sync", "Offers sync when music starts; stops 10 s after it ends", autoSync) { autoSync = it; ui.setAutoSync(it) }
                    SetRow("Drop burst", "White flash when the drop lands", drops) { drops = it; store.drops = it }
                    SetRow("Album art palette", "Sync colours follow the playing track's cover", art) { art = it; runner.useArt(it) }
                    SetRow("Show Lab", "Test tools and live stats", showLab) { showLab = it; ui.setShowLab(it) }
                }
                Column(Modifier.padding(top = 8.dp)) {
                    LinkRow("Strip and connection", "Pairing, write type, idle disconnect") { go("strip") }
                    LinkRow("Colour order", "Fix wrong colours, now $pins") { go("order") }
                    LinkRow("Startup", "What happens on connect, which tab opens") { go("startup") }
                    LinkRow("Notification and tile", "Buttons and what the tile does") { go("notify") }
                    LinkRow("Send rates", "Effects $mr a second, music $sr") { go("rates") }
                    LinkRow("Back up and restore", "Save everything to a file") { go("backup") }
                    LinkRow("Updates", if (updater.state is UpdateState.Available) "Update available" else "Version ${updater.version}") { go("updates") }
                }
                T("Reset keeps the saved strip, scenes, presets and palettes.", 12, Dim)
                Btn(if (confirm) "Tap again to reset" else "Reset settings", {
                    if (!confirm) confirm = true
                    else {
                        store.resetSettings(); ui.setAutoSync(false); runner.useArt(false)
                        ui.setShowLab(true); store.applyCmd(); ble.writeMode = store.writeMode; repush(); ver++
                    }
                }, Modifier.fillMaxWidth(), primary = confirm)
            }
        }
    }
}
