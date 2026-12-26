package com.gray.lantern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdaterTest {
    private val url = "https://github.com/Gray010/Lantern/releases/download/build-70/lantern.apk"
    private fun json(tag: String = "build-70", name: String = "lantern.apk", digest: String = "\"sha256:ab12\"", link: String = url) =
        """{"tag_name":"$tag","name":"Lantern build 70","body":"New","assets":[{"name":"$name","digest":$digest,"browser_download_url":"$link","size":5}]}"""

    @Test fun aNewerBuildIsOffered() {
        val r = newer(json(), 69)!!
        assertEquals(listOf("Lantern build 70", url, "ab12", "New"), listOf(r.name, r.url, r.sha256, r.notes))
        assertEquals(5L, r.size)
    }

    @Test fun sameOrOlderIsNot() {
        assertNull(newer(json(), 70))
        assertNull(newer(json(), 71))
    }

    @Test fun anythingOddIsNot() {
        assertNull(newer(json(name = "other.apk"), 1))
        assertNull(newer(json(digest = "null"), 1))
        assertNull(newer(json(digest = "\"md5:ab\""), 1))
        assertNull(newer(json(link = "https://example.com/lantern.apk"), 1))
        assertNull(newer(json(tag = "v4.5"), 1))
        assertNull(newer(json(tag = "build-x"), 1))
        assertNull(newer("""{"message":"API rate limit exceeded"}""", 1))
    }

    @Test(expected = org.json.JSONException::class) fun notJsonThrows() { newer("<html>", 1) }
}
