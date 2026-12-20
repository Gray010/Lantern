package com.gray.lantern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {
    @Test fun roundtrip() {
        val m = mapOf("s" to "hi", "i" to 7, "b" to true, "f" to 0.1f, "l" to 5_000_000_000L)
        assertEquals(m, decodeBackup(encodeBackup(m)))
    }

    @Test fun rejects() {
        fun f(app: String = "lantern", v: String = "1", e: String = """{"t":"i","v":1}""") = """{"app":"$app","v":$v,"prefs":{"k":$e}}"""
        assertNull(decodeBackup(f(app = "other")))
        assertNull(decodeBackup(f(v = "2")))
        assertNull(decodeBackup(f(e = """{"t":"x","v":1}""")))
        assertNull(decodeBackup(f(e = """{"t":"i","v":"nope"}""")))
        assertNull(decodeBackup(f(e = """{"t":"b","v":1}""")))
        assertNull(decodeBackup("""{"app":"lantern","v":1}"""))
        assertNull(decodeBackup("garbage"))
    }
}
