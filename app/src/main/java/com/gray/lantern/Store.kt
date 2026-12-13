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

data class Scene(val name: String, val color: String, val bright: Int, val mode: String)

class Store(private val p: SharedPreferences) {
    var color: String get() = p.getString("color", null) ?: "#ff8a3d"; set(v) = p.edit().putString("color", v).apply()
    var bright: Int get() = p.getInt("bright", 60); set(v) = p.edit().putInt("bright", v).apply()
    var fix: FloatArray // Match wizard correction table, see ColorFix
        get() = ColorFix.parse(p.getString("fix", null))
        set(v) { ColorFix.table = v; p.edit().putString("fix", v.joinToString(",")).apply() }
    var pinOrder: IntArray // slot 4,5,6 channels as digits, e.g. "120"; commit() so a kill right after can't lose it
        get() = (p.getString("pinOrder", null) ?: "").map { it - '0' }.toIntArray().takeIf { Cmd.validOrder(it) } ?: intArrayOf(1, 2, 0)
        set(v) { if (Cmd.validOrder(v)) { p.edit().putString("pinOrder", v.joinToString("")).commit(); Cmd.order = v.copyOf() } }
    var fx: Int get() = p.getInt("fx", 39); set(v) = p.edit().putInt("fx", v).apply()
    var fspeed: Int get() = p.getInt("fspeed", 50); set(v) = p.edit().putInt("fspeed", v).apply()
    var csens: Int get() = p.getInt("csens", 50); set(v) = p.edit().putInt("csens", v).apply()
    var mspeed: Int get() = p.getInt("mspeed", 40); set(v) = p.edit().putInt("mspeed", v).apply()
    var psens: Int get() = p.getInt("psens", 60); set(v) = p.edit().putInt("psens", v).apply()
    var syncDelayMs: Int get() = p.getInt("syncDelayMs", 0); set(v) = p.edit().putInt("syncDelayMs", v).apply() // -300..300, + = light later
    var sunsetMin: Int get() = p.getInt("sunsetMin", 20); set(v) = p.edit().putInt("sunsetMin", v).apply()
    var source: String // "mic", "phone" or "screen"; v3.1 stored a phoneAudio boolean
        get() = p.getString("source", null) ?: if (p.getBoolean("phoneAudio", true)) "phone" else "mic"
        set(v) = p.edit().putString("source", v).apply()
    var stripDraws: Boolean get() = p.getBoolean("stripDraws", true); set(v) = p.edit().putBoolean("stripDraws", v).apply()
    var stripFx: Int get() = p.getInt("stripFx", -1); set(v) = p.edit().putInt("stripFx", v).apply() // -1 = send none, else 0x80..0x87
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

    init { ColorFix.table = fix; Cmd.order = pinOrder }
}
