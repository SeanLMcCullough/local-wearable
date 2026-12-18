package io.github.seanlmccullough.localwearable.debug

import android.util.Log
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * A rolling log for diagnosing connection problems, kept in private storage until shared.
 * Don't log readings. Known ring addresses are masked on the way in.
 */
class EventLog(
    directory: File,
    private val maxBytes: Long = 256 * 1024,
    private val now: () -> Instant = Instant::now,
) {
    private val current = File(directory, "events.log")
    private val previous = File(directory, "events.old.log")

    @Volatile
    private var secrets: List<Regex> = emptyList()

    /** Hides [address] in text and in raw frames. */
    fun mask(address: String) {
        secrets = listOf(address, address.replace(":", "")).map { Regex(Regex.escape(it), RegexOption.IGNORE_CASE) }
    }

    @Synchronized
    fun add(message: String) {
        val safe = secrets.fold(message) { text, secret -> text.replace(secret, "[ring]") }
        Log.i("LocalWearable", safe)
        try {
            if (current.length() > maxBytes) {
                previous.delete()
                current.renameTo(previous)
            }
            current.appendText("${now().truncatedTo(ChronoUnit.MILLIS)} $safe\n")
        } catch (e: IOException) {
            Log.w("LocalWearable", "Couldn't write the event log", e)
        }
    }

    @Synchronized
    fun read(): String = listOf(previous, current).filter { it.exists() }.joinToString("") { it.readText() }
}
