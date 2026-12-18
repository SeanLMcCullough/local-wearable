package localwearable.protocol

import java.io.File
import java.time.Instant
import java.time.ZoneOffset

/** 2026-01-02 03:04:05 at +10:00, the time in every fixture. */
internal val FIXTURE_TIME: Instant = Instant.parse("2026-01-01T17:04:05Z")
internal val PLUS_10 = RingClock(ZoneOffset.ofHours(10))

internal object Fixtures {
    private val frames: Map<String, ByteArray> =
        File(System.getProperty("fixtures"))
            .readLines()
            .filterNot { it.startsWith("#") }
            .associate { line ->
                val (name, hex) = line.split("\t")
                name to hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            }

    val names: Set<String> get() = frames.keys

    operator fun get(name: String): ByteArray = frames.getValue(name)
}
