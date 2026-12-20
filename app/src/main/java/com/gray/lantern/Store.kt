package com.gray.lantern

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

private val DEFAULT_PRESETS = listOf(
    "Candle" to "#ff7a1a", "Amber" to "#ffb347", "Dusk" to "#ff5e62",
    "Lavender" to "#9b7bff", "Warm white" to "#ffd6a0",
)
private val DEFAULT_SYNC_PAL = listOf("#FF0040", "#FF8A00", "#FFE600", "#3DFF6A", "#00F0FF", "#3A5BFF", "#B000FF", "#FF00A8")
private val DEFAULT_FADE = listOf("#ff7a1a", "#ff3d5e", "#9b5cff", "#ffb347")

val FORMATS = listOf("00/00", "07/10", "07/20")

data class Scene(val name: String, val color: String, val bright: Int, val mode: String)

class Store(private val p: SharedPreferences) {
    var color: String get() = p.getString("color", null) ?: "#ff8a3d"; set(v) = p.edit().putString("color", v).apply()
    var bright: Int get() = p.getInt("bright", 60); set(v) = p.edit().putInt("bright", v).apply()
    var fx: Int get() = p.getInt("fx", 39); set(v) = p.edit().putInt("fx", v).apply()
    var fspeed: Int get() = p.getInt("fspeed", 50); set(v) = p.edit().putInt("fspeed", v).apply()
    var csens: Int get() = p.getInt("csens", 50); set(v) = p.edit().putInt("csens", v).apply()
    var mspeed: Int get() = p.getInt("mspeed", 40); set(v) = p.edit().putInt("mspeed", v).apply()
    var psens: Int get() = p.getInt("psens", 60); set(v) = p.edit().putInt("psens", v).apply()
    var source: String // "mic", "phone" or "screen"; v3.1 stored a phoneAudio boolean
        get() = p.getString("source", null) ?: if (p.getBoolean("phoneAudio", true)) "phone" else "mic"
        set(v) = p.edit().putString("source", v).apply()
    // The strip picked in the pairing dialog, saved so every later connect goes straight to it (no scan, no picker).
    var mac: String get() = p.getString("mac", null) ?: Ble.DEFAULT_MAC; set(v) = p.edit().putString("mac", v).apply()
    var connectOnOpen: Boolean get() = p.getBoolean("connectOnOpen", true); set(v) = p.edit().putBoolean("connectOnOpen", v).apply()
    var pins: String // a permutation of RGB, see Cmd.pins
        get() = (p.getString("pins", null) ?: "GBR").takeIf { it.toSet() == setOf('R', 'G', 'B') && it.length == 3 } ?: "GBR"
        set(v) = p.edit().putString("pins", v).apply()
    var fmt: String get() = p.getString("fmt", null)?.takeIf { it in FORMATS } ?: "00/00"; set(v) = p.edit().putString("fmt", v).apply() // Cmd b1/b7
    var writeMode: Int get() = p.getInt("writeMode", Ble.WRITE_AUTO); set(v) = p.edit().putInt("writeMode", v).apply()
    var idleMin: Int get() = p.getInt("idleMin", 5); set(v) = p.edit().putInt("idleMin", v).apply() // 0 = never
    var modeRate: Int get() = p.getInt("modeRate", 10); set(v) = p.edit().putInt("modeRate", v).apply() // evening-mode frames per second
    var syncRate: Int get() = p.getInt("syncRate", 20); set(v) = p.edit().putInt("syncRate", v).apply() // mic / phone sync sends per second
    fun applyCmd() { Cmd.pins = pins; fmt.split("/").let { Cmd.fmt1 = it[0].toInt(16); Cmd.fmt7 = it[1].toInt(16) } }
    // Only the keys the Settings page owns (autoSync and artPal are reset through Ui / Runner so their listeners follow).
    fun resetSettings() = p.edit().remove("pins").remove("fmt").remove("writeMode").remove("idleMin").remove("modeRate").remove("syncRate").remove("connectOnOpen").remove("drops").apply()
    var drops: Boolean get() = p.getBoolean("drops", false); set(v) = p.edit().putBoolean("drops", v).apply()
    var autoSync: Boolean get() = p.getBoolean("autoSync", false); set(v) = p.edit().putBoolean("autoSync", v).apply()
    var artPal: Boolean get() = p.getBoolean("artPal", false); set(v) = p.edit().putBoolean("artPal", v).apply()
    var scenes: List<Scene> // one per line: name|colour|brightness|mode ("", "evening:Candle" or "sync:Pulse")
        get() = runCatching { (p.getString("scenes", "") ?: "").lines().filter { it.isNotBlank() }.map { l -> l.split("|").let { Scene(it[0], it[1], it[2].toInt(), it[3]) } } }.getOrDefault(emptyList())
        set(v) = p.edit().putString("scenes", v.joinToString("\n") { "${it.name}|${it.color}|${it.bright}|${it.mode}" }).apply()
    var syncSel: String get() = p.getString("syncSel", null) ?: "Pulse"; set(v) = p.edit().putString("syncSel", v).apply()
    var syncModes: List<SyncMode> // custom modes only, one per line
        get() = runCatching { (p.getString("syncModes", "") ?: "").lines().filter { it.isNotBlank() }.map(::decodeMode) }.getOrDefault(emptyList())
        set(v) = p.edit().putString("syncModes", v.joinToString("\n") { it.encode() }).apply()
    var fade: List<String>
        get() = runCatching {
            val a = JSONArray(p.getString("fade", null) ?: return DEFAULT_FADE)
            List(a.length()) { a.getString(it) }
        }.getOrDefault(DEFAULT_FADE)
        set(v) = p.edit().putString("fade", JSONArray(v).toString()).apply()
    var syncPal: List<String> // palette for music sync, separate from the evening fade colours
        get() = runCatching {
            val a = JSONArray(p.getString("syncPal", null) ?: return DEFAULT_SYNC_PAL)
            List(a.length()) { a.getString(it) }
        }.getOrDefault(DEFAULT_SYNC_PAL)
        set(v) = p.edit().putString("syncPal", JSONArray(v).toString()).apply()
    var presets: List<Pair<String, String>>
        get() = runCatching {
            val a = JSONArray(p.getString("presets", null) ?: return DEFAULT_PRESETS)
            List(a.length()) { a.getJSONObject(it).let { o -> o.getString("n") to o.getString("c") } }
        }.getOrDefault(DEFAULT_PRESETS)
        set(v) = p.edit().putString("presets", JSONArray(v.map { JSONObject().put("n", it.first).put("c", it.second) }).toString()).apply()
}
