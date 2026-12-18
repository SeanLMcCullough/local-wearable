package io.github.seanlmccullough.localwearable.debug

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EventLogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val now = Instant.parse("2026-01-02T03:04:05Z")

    @Test
    fun `masks the ring's address in text and frames`() {
        val log = EventLog(folder.root) { now }
        log.mask("02:00:00:00:00:0A")
        log.add("Connecting to 02:00:00:00:00:0a, got f602000000000a00")
        assertEquals("2026-01-02T03:04:05Z Connecting to [hidden], got f6[hidden]00\n", log.read())
    }

    @Test
    fun `drops the oldest events when full`() {
        val log = EventLog(folder.root, maxBytes = 200) { now }
        repeat(100) { log.add("event $it") }
        val lines = log.read().lines()
        assertTrue(lines.size in 5..20, "kept ${lines.size}")
        assertTrue(lines[lines.size - 2].endsWith("event 99"))
    }
}
