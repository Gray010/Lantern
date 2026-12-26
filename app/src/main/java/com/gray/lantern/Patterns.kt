package com.gray.lantern

// The controller's built-in patterns (no Android imports so PatternsTest can run on the JVM).
// Numbers and names from lotus-lamp-rs, MIT, Copyright (c) 2026 bombpersons.

// [back] is the same pattern running the other way; [cols] are the preview's colour letters.
class Pattern(val id: Int, val back: Int?, val name: String, val group: String, val cols: String)

private val COLOURS = mapOf(
    'R' to ("red" to rgbF(255, 0, 0)), 'G' to ("green" to rgbF(0, 255, 0)), 'B' to ("blue" to rgbF(0, 0, 255)),
    'Y' to ("yellow" to rgbF(255, 255, 0)), 'C' to ("cyan" to rgbF(0, 255, 255)), 'P' to ("purple" to rgbF(255, 0, 255)),
    'W' to ("white" to rgbF(255, 255, 255)),
)

private fun label(cols: String) =
    if (cols == "7") "7-colour" else cols.map { COLOURS.getValue(it).first }.joinToString("-").replaceFirstChar { it.uppercase() }

private fun pairs(group: String, first: Int, suffix: String, vararg cols: String) =
    cols.mapIndexed { i, c -> Pattern(first + 2 * i, first + 2 * i + 1, "${label(c)} $suffix", group, c) }

private fun singles(group: String, first: Int, suffix: String, vararg cols: String) =
    cols.mapIndexed { i, c -> Pattern(first + i, null, "${label(c)} $suffix", group, c) }

// Each entry is the dot colour, then the background.
private fun dots(group: String, first: Int, vararg cols: String) = cols.mapIndexed { i, c ->
    val id = first + 2 * i
    val dot = c.substring(0, 1); val bg = c.substring(1)
    val name = (if (dot == "7") "7-colour" else "${label(dot)} dot") + " in ${label(bg).lowercase()}"
    // GR and CY come twice; the second set is numbered
    Pattern(id, id + 1, if (id == 0xA9 || id == 0xAD) "$name 2" else name, group, bg + dot + bg)
}

private fun fadeTo(group: String, first: Int, vararg cols: String) =
    cols.mapIndexed { i, c -> Pattern(first + 2 * i, first + 2 * i + 1, "6-colour to ${label(c).lowercase()}", group, "7$c") }

val PATTERN_GROUPS = listOf("Water", "Flow", "Tails", "Running", "Fades", "Open & close", "More")

val PATTERNS: List<Pattern> = listOf(
    pairs("Water", 0x27, "water", "7", "RGB", "YCP", "RG", "GB", "YB", "YC", "CP", "W"),
    pairs("Flow", 0x8F, "flow", "WRW", "WGW", "WBW", "WYW", "WCW", "WPW", "RWR", "GWG", "BWB", "YWY", "CWC", "PWP"),
    pairs("Tails", 0x17, "tail", "7", "R", "G", "B", "Y", "C", "P", "W"),
    pairs("Running", 0x59, "running", "R", "G", "B", "Y", "C", "P", "W", "7", "RGB", "YCP", "BPCY", "BGCY"),
    dots("Running", 0x71, "RW", "GR", "BG", "YB", "CY", "PC", "WP", "WR"),
    dots("Running", 0x81, "7R", "7G", "7B", "7Y", "7C", "7P", "7W"),
    dots("Running", 0xA7, "GB", "GR", "RB", "CY", "YP", "WY", "YW"),
    pairs("Fades", 0x03, "fade", "7", "RGB", "YCP"),
    fadeTo("Fades", 0x09, "R", "G", "B", "C", "Y", "P", "W"),
    singles("Fades", 0xC7, "gradual", "7", "RY", "RP", "GC", "GY", "BP"),
    pairs("Open & close", 0x39, "open/close", "7", "RGB", "YCP", "R", "G", "B", "Y", "C", "P", "W"),
    pairs("Open & close", 0xBB, "flush open/close", "7", "RGB", "YCP"),
    listOf(Pattern(0x00, null, "Auto play", "More", "7"), Pattern(0x01, 0x02, "Magic", "More", "7")),
    pairs("More", 0x4D, "race", "7", "RGB", "YCP"),
    pairs("More", 0x53, "wave", "7", "RGB", "YCP"),
    pairs("More", 0xB5, "flush", "7", "RGB", "YCP"),
    singles("More", 0xC1, "jump", "7", "RGB", "YCP"),
    singles("More", 0xC4, "strobe", "7", "RGB", "YCP"),
    singles("More", 0xCD, "marquee", "R", "G", "B", "Y", "C", "P", "W"),
    singles("More", 0xD4, "energy", "7"),
).flatten()

private val MOVES = listOf("flush open/close", "open/close", "water", "flow", "tail", "running", "fade", "gradual", "race", "wave", "flush", "jump", "strobe", "marquee")

// The same movement in another colour has the same value.
val Pattern.move: String
    get() = MOVES.firstOrNull { name.endsWith(" $it") }
        ?: if (group == "Running") "dots" else if (name.startsWith("6-colour to ")) "fade-to" else name

// This pattern, running the same way as pattern number [id] does, or with [flip] the other way.
fun Pattern.sameWay(id: Int, flip: Boolean = false): Int = inDirection((findPattern(id)?.back == id) != flip)

fun findPattern(id: Int): Pattern? = PATTERNS.firstOrNull { it.id == id || it.back == id }

fun Pattern.inDirection(reverse: Boolean): Int = if (reverse) back ?: id else id

// A scene's mode "pattern:39"; null for anything else or an unknown number.
fun scenePattern(mode: String): Int? =
    if (mode.startsWith("pattern:")) mode.removePrefix("pattern:").toIntOrNull()?.takeIf { findPattern(it) != null } else null

// One stripe per letter; 7 stands for all seven colours.
fun patternStripes(p: Pattern): List<FloatArray> =
    p.cols.flatMap { if (it == '7') "RYGCBPW".toList() else listOf(it) }.map { COLOURS.getValue(it).second }
