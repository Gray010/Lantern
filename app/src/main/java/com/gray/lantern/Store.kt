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

const val ON_CONNECT = "restore"
val ON_CONNECTS = listOf("restore", "on", "none")

// Backup file: {"app":"lantern","v":1,"prefs":{key:{"t":s|i|b|f|l,"v":value}}}. Anything that does not match exactly is rejected.
fun encodeBackup(all: Map<String, *>): String {
    val prefs = JSONObject()
    all.forEach { (k, v) ->
        val t = when (v) { is String -> "s"; is Int -> "i"; is Boolean -> "b"; is Float -> "f"; is Long -> "l"; else -> return@forEach }
        prefs.put(k, JSONObject().put("t", t).put("v", if (v is Float) v.toDouble() else v))
    }
    return JSONObject().put("app", "lantern").put("v", 1).put("prefs", prefs).toString()
}

fun decodeBackup(text: String): Map<String, Any>? = runCatching {
    val o = JSONObject(text)
    if (o.optString("app") != "lantern" || o.optInt("v", -1) != 1) return null
    val prefs = o.getJSONObject("prefs")
    val out = HashMap<String, Any>()
    for (k in prefs.keys()) {
        val e = prefs.getJSONObject(k); val v = e.get("v")
        out[k] = when (e.getString("t")) {
            "s" -> v as? String
            "i" -> v as? Int
            "b" -> v as? Boolean
            "f" -> (v as? Number)?.toFloat()
            "l" -> (v as? Number)?.takeIf { it is Int || it is Long }?.toLong()
            else -> null
        } ?: return null
    }
    out
}.getOrNull()

data class Scene(val name: String, val color: String, val bright: Int, val mode: String)

class Store(private val p: SharedPreferences) {
    var color: String get() = p.getString("color", null) ?: "#ff8a3d"; set(v) = p.edit().putString("color", v).apply()
    var bright: Int get() = p.getInt("bright", 80); set(v) = p.edit().putInt("bright", v).apply()
    var fx: Int get() = p.getInt("fx", 39); set(v) = p.edit().putInt("fx", v).apply()
    var pattern: Int get() = p.getInt("pattern", -1); set(v) = p.edit().putInt("pattern", v).apply() // controller pattern playing, -1 = none
    var syncPattern: Int get() = p.getInt("syncPattern", -1); set(v) = p.edit().putInt("syncPattern", v).apply() // Patterns style: locked pattern, -1 = Lantern picks
    var fspeed: Int get() = p.getInt("fspeed", 50); set(v) = p.edit().putInt("fspeed", v).apply()
    var csens: Int get() = p.getInt("csens", 50); set(v) = p.edit().putInt("csens", v).apply()
    var mspeed: Int get() = p.getInt("mspeed", 40); set(v) = p.edit().putInt("mspeed", v).apply()
    var psens: Int get() = p.getInt("psens", 60); set(v) = p.edit().putInt("psens", v).apply()
    var lightDelay: Int get() = p.getInt("lightDelay", 150).coerceIn(0, 400); set(v) = p.edit().putInt("lightDelay", v).apply() // ms, phone audio only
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
    var onConnect: String get() = p.getString("onConnect", null)?.takeIf { it in ON_CONNECTS } ?: ON_CONNECT; set(v) = p.edit().putString("onConnect", v).apply()
    var startTab: Int get() = p.getInt("startTab", 0).coerceIn(0, 4); set(v) = p.edit().putInt("startTab", v).apply()
    var showLab: Boolean get() = p.getBoolean("showLab", true); set(v) = p.edit().putBoolean("showLab", v).apply()
    var notifControls: Boolean get() = p.getBoolean("notifControls", true); set(v) = p.edit().putBoolean("notifControls", v).apply()
    var tileAction: String get() = p.getString("tileAction", null)?.takeIf { it == "last" } ?: "power"; set(v) = p.edit().putString("tileAction", v).apply() // "power" or "last"
    var lastMode: String get() = p.getString("lastMode", null) ?: ""; set(v) = p.edit().putString("lastMode", v).apply() // last evening mode started, for the tile
    // Run at start and after a restore. An updated install that never touched brightness keeps the old 60; new installs get 80.
    fun migrate(updated: Boolean) {
        if (!p.contains("bright")) bright = if (updated) 60 else 80
        val (modes, sel) = unclash(syncModes, syncSel)
        if (modes != syncModes) { syncModes = modes; syncSel = sel }
    }
    fun exportAll() = encodeBackup(p.all)
    fun importAll(m: Map<String, Any>) = p.edit().apply {
        clear()
        m.forEach { (k, v) -> when (v) { is String -> putString(k, v); is Int -> putInt(k, v); is Boolean -> putBoolean(k, v); is Float -> putFloat(k, v); is Long -> putLong(k, v) } }
    }.commit()
    fun applyCmd() { Cmd.pins = pins; fmt.split("/").let { Cmd.fmt1 = it[0].toInt(16); Cmd.fmt7 = it[1].toInt(16) } }
    // Only the keys the Settings page owns (autoSync and artPal are reset through Ui / Runner so their listeners follow).
    fun resetSettings() = p.edit().remove("pins").remove("fmt").remove("writeMode").remove("idleMin").remove("modeRate").remove("syncRate").remove("connectOnOpen").remove("drops").remove("onConnect").remove("startTab").remove("showLab").remove("notifControls").remove("tileAction").apply()
    var drops: Boolean get() = p.getBoolean("drops", false); set(v) = p.edit().putBoolean("drops", v).apply()
    var autoSync: Boolean get() = p.getBoolean("autoSync", false); set(v) = p.edit().putBoolean("autoSync", v).apply()
    var artPal: Boolean get() = p.getBoolean("artPal", false); set(v) = p.edit().putBoolean("artPal", v).apply()
    var autoPatterns: Boolean get() = p.getBoolean("autoPatterns", true); set(v) = p.edit().putBoolean("autoPatterns", v).apply()
    var autoPace: Int get() = p.getInt("autoPace", 1); set(v) = p.edit().putInt("autoPace", v).apply() // pattern colour changes: 0 slower, 1 normal, 2 faster
    var autoEnergy: Int get() = p.getInt("autoEnergy", 50); set(v) = p.edit().putInt("autoEnergy", v).apply()
    var flashy: Boolean get() = p.getBoolean("flashy", true); set(v) = p.edit().putBoolean("flashy", v).apply()
    var scenes: List<Scene> // one per line: name|colour|brightness|mode ("", "evening:Candle", "sync:Pulse" or "pattern:39")
        get() = runCatching { (p.getString("scenes", "") ?: "").lines().filter { it.isNotBlank() }.map { l -> l.split("|").let { Scene(it[0], it[1], it[2].toInt(), it[3]) } } }.getOrDefault(emptyList())
        set(v) = p.edit().putString("scenes", v.joinToString("\n") { "${it.name}|${it.color}|${it.bright}|${it.mode}" }).apply()
    var syncSel: String get() = p.getString("syncSel", null) ?: "Pulse"; set(v) = p.edit().putString("syncSel", v).apply()
    var syncModes: List<SyncMode> get() = modes("syncModes"); set(v) = putModes("syncModes", v) // custom modes only
    var tuned: List<SyncMode> get() = modes("tuned"); set(v) = putModes("tuned", v) // built-ins the user has tuned
    // one mode per line
    private fun modes(key: String) =
        runCatching { (p.getString(key, "") ?: "").lines().filter { it.isNotBlank() }.map(::decodeMode) }.getOrDefault(emptyList())
    private fun putModes(key: String, v: List<SyncMode>) = p.edit().putString(key, v.joinToString("\n") { it.encode() }).apply()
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
