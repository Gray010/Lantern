package com.gray.lantern

// The little markdown of assets/CHANGELOG.md and of release notes: "## ", "### ", "- ", anything else is plain text.
enum class NoteKind { MINOR, PATCH, BULLET, TEXT }

data class NoteLine(val kind: NoteKind, val text: String)

fun parseNotes(md: String): List<NoteLine> = md.lines().map { it.trim() }.filter { it.isNotEmpty() }.map {
    when {
        it.startsWith("## ") -> NoteLine(NoteKind.MINOR, it.drop(3))
        it.startsWith("### ") -> NoteLine(NoteKind.PATCH, it.drop(4))
        it.startsWith("- ") -> NoteLine(NoteKind.BULLET, it.drop(2))
        else -> NoteLine(NoteKind.TEXT, it)
    }
}

// The changelog cut at each "## ", newest first.
fun changelog(md: String): List<List<NoteLine>> {
    val out = mutableListOf<MutableList<NoteLine>>()
    for (line in parseNotes(md)) {
        if (line.kind == NoteKind.MINOR) out.add(mutableListOf())
        out.lastOrNull()?.add(line)
    }
    return out
}
