package io.github.seanlmccullough.localwearable.updates

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateCheckTest {
    @Test
    fun `versions are compared as numbers`() {
        assertTrue(isNewer("0.16.0", than = "0.9.3"))
        assertTrue(isNewer("1.0.0", than = "0.99.99"))
        assertFalse(isNewer("0.16.0", than = "0.16.0"))
        assertFalse(isNewer("0.15.9", than = "0.16.0"))
    }

    @Test
    fun `only this project's releases name a version`() {
        val releases = "https://github.com/SeanLMcCullough/local-wearable/releases"
        assertEquals("0.16.0", versionIn("$releases/tag/v0.16.0"))
        for (other in listOf(null, releases, "$releases/tag/v0.16.0-beta", "https://example.com/releases/tag/v9.0.0")) {
            assertNull(versionIn(other), other)
        }
    }
}
