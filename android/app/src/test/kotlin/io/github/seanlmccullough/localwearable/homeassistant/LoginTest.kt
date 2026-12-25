package io.github.seanlmccullough.localwearable.homeassistant

import kotlin.test.Test
import kotlin.test.assertEquals

class LoginTest {
    @Test
    fun `the host is hidden as well as the token`() {
        assertEquals(listOf("secret", "ha.example.net"), Login("https://ha.example.net:8123", "secret").secrets)
    }
}
