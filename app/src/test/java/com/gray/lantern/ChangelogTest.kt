package com.gray.lantern

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangelogTest {
    @Test fun headingsBulletsAndPlainText() {
        assertEquals(
            listOf(NoteKind.MINOR to "4.5", NoteKind.PATCH to "4.5.3", NoteKind.BULLET to "New", NoteKind.TEXT to "Full changelog: https://x"),
            parseNotes("## 4.5\r\n\r\n### 4.5.3\r\n- New\r\n\r\nFull changelog: https://x\r\n").map { it.kind to it.text },
        )
        assertEquals(listOf(NoteKind.TEXT, NoteKind.BULLET), parseNotes("Lantern 4.5\n\n- Old body").map { it.kind })
    }

    // Unit tests run in the app module's folder.
    @Test fun theBundledFile() {
        val md = File("src/main/assets/CHANGELOG.md").readText()
        val log = changelog(md)
        assertEquals(md.lineSequence().first { it.startsWith("## ") }.removePrefix("## "), log.first().first().text)
        assertEquals(parseNotes(md), log.flatten()) // nothing before the first heading
        assertTrue(log.flatten().none { it.kind == NoteKind.TEXT })
        // every heading has bullets: a minor may go through its patches, a patch may not be empty
        for (section in log) {
            section.forEachIndexed { i, line ->
                val next = section.getOrNull(i + 1)?.kind
                if (line.kind == NoteKind.MINOR) assertTrue(line.text, next == NoteKind.BULLET || next == NoteKind.PATCH)
                if (line.kind == NoteKind.PATCH) assertTrue(line.text, next == NoteKind.BULLET)
            }
        }
    }
}
