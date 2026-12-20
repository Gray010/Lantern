@file:OptIn(ExperimentalLayoutApi::class)

package com.gray.lantern

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val ORDERS = listOf("RGB", "RBG", "GRB", "GBR", "BRG", "BGR")
private val CH = listOf('R' to "Red", 'G' to "Green", 'B' to "Blue")

@Composable
private fun SetRow(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T(title, 13); T(sub, 11, Dim) }
        Toggle(on, title, onChange = onChange)
    }

@Composable
private fun <V> Choice(opts: List<Pair<String, V>>, cur: V, onPick: (V) -> Unit) =
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(0.dp)) { opts.forEach { (l, v) -> Pill(l, cur == v, { onPick(v) }) } }

@Composable
fun SettingsScreen(ble: Ble, store: Store, runner: Runner, ui: Ui) {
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

        fun repush() { if (runner.running == null) runner.sendSaved() }
        fun applyCmd() { store.applyCmd(); repush() }
        fun lit(slot: Int) { runner.stop(); ble.send("c", Cmd.rawFmt(Cmd.fmt1, Cmd.fmt7, if (slot == 1) 255 else 0, if (slot == 2) 255 else 0, if (slot == 3) 255 else 0)) }
        fun answer(c: Char) {
            seen += c
            if (seen.length < 3) { step = seen.length + 1; lit(step); return }
            if (seen.toSet().size == 3) { pins = seen; store.pins = seen; step = 0; applyCmd() }
            else { bad = true; seen = ""; step = 1; lit(1) }
        }

        Cap("PIN SEQUENCE")
        Glass {
            T("If Red doesn't look red, run Find pin order below, or pick the order that makes the test colours right.", 12, Dim)
            Choice(ORDERS.map { it to it }, pins) { pins = it; store.pins = it; applyCmd() }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                CH.forEach { (c, n) ->
                    val rgb = intArrayOf(if (c == 'R') 255 else 0, if (c == 'G') 255 else 0, if (c == 'B') 255 else 0)
                    Pill(n, false, { runner.stop(); ble.send("c", Cmd.color(rgb[0], rgb[1], rgb[2])) }, Modifier.weight(1f), enabled = ble.connected)
                }
            }
            if (step == 0) {
                Pill("Find pin order", false, { bad = false; seen = ""; step = 1; lit(1) }, Modifier.fillMaxWidth(), enabled = ble.connected)
                if (bad) T("Not a valid order, try again", 12, Magenta)
            } else {
                T("Step $step of 3: which colour is the strip showing?", 13)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { CH.forEach { (c, n) -> Pill(n, false, { answer(c) }, Modifier.weight(1f)) } }
                Pill("Cancel", false, { step = 0; seen = ""; repush() }, Modifier.fillMaxWidth())
            }
        }

        Cap("COLOUR FORMAT")
        Glass {
            T("Bytes 1 and 7 of the colour command. Leave on 00/00 unless the colours look wrong in every order.", 12, Dim)
            Choice(FORMATS.map { it to it }, fmt) { fmt = it; store.fmt = it; applyCmd() }
        }

        Cap("STRIP & CONNECTION")
        Glass {
            T("Saved strip ${store.mac}", 12, Dim, mono = true)
            SetRow("Connect when the app opens", "Goes straight to the saved strip", onOpen) { onOpen = it; store.connectOnOpen = it }
            Pill("Pair a different strip", false, { ui.pair() }, Modifier.fillMaxWidth())
            T("Write type", 13)
            Choice(listOf("Auto" to Ble.WRITE_AUTO, "With response" to Ble.WRITE_WITH_RESPONSE, "Without" to Ble.WRITE_NO_RESPONSE), wm) { wm = it; store.writeMode = it; ble.writeMode = it }
            T("Disconnect when idle (minutes)", 13)
            Choice(listOf("1" to 1, "5" to 5, "15" to 15, "30" to 30, "Never" to 0), idle) { idle = it; store.idleMin = it }
        }

        Cap("MUSIC")
        Glass {
            SetRow("Drop detection", "White burst when the drop lands", drops) { drops = it; store.drops = it }
            SetRow("Auto-start sync", "Offers sync when music starts; stops 10 s after it ends", autoSync) { autoSync = it; ui.setAutoSync(it) }
            SetRow("Album art palette", "Sync colours follow the playing track's cover", art) { art = it; runner.useArt(it) }
        }

        Cap("SEND RATES")
        Glass {
            T("Evening modes, updates per second", 13)
            Choice(listOf(5, 10, 15, 20).map { "$it" to it }, mr) { mr = it; store.modeRate = it }
            T("Mic and phone sync, updates per second", 13)
            Choice(listOf(10, 15, 20).map { "$it" to it }, sr) { sr = it; store.syncRate = it }
            T("Takes effect the next time a mode or sync starts.", 11, Dim)
        }

        Cap("STARTUP")
        Glass {
            T("When the strip connects", 13)
            Choice(listOf("Restore colour" to "restore", "Restore + turn on" to "on", "Do nothing" to "none"), onConn) { onConn = it; store.onConnect = it }
            T("Open on tab", 13)
            Choice(TABS.mapIndexed { i, t -> t.first to i }, startTab) { startTab = it; store.startTab = it }
            SetRow("Show Lab tab", "Hides the Lab tab from the bar", showLab) { showLab = it; ui.setShowLab(it) }
        }

        Cap("NOTIFICATION & TILE")
        Glass {
            SetRow("Notification controls", "Buttons and media style on the running notification. Takes effect the next time a mode starts.", nc) { nc = it; store.notifControls = it }
            T("Tile tap", 13)
            Choice(listOf("Power" to "power", "Last mode" to "last"), tileAct) { tileAct = it; store.tileAction = it }
            T("Last mode starts (or stops) the last evening mode you ran; with none yet it opens the app.", 11, Dim)
        }

        Cap("BACKUP & RESTORE")
        Glass {
            T("Saves every setting, scene, preset, palette, sync mode and the saved strip to a file you choose. Restore replaces all of them.", 12, Dim)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Pill("Back up", false, { ui.backup() }, Modifier.weight(1f))
                Pill("Restore", false, { ui.restore() }, Modifier.weight(1f))
            }
        }

        Cap("RESET")
        Glass {
            T("Resets this page only. Saved strip, scenes, presets and palettes are kept.", 12, Dim)
            Pill(if (confirm) "Tap again to reset" else "Reset settings", confirm, {
                if (!confirm) confirm = true
                else {
                    store.resetSettings(); ui.setAutoSync(false); runner.useArt(false)
                    ui.setShowLab(true); store.applyCmd(); ble.writeMode = store.writeMode; repush(); ver++
                }
            }, Modifier.fillMaxWidth())
        }
    }
}
