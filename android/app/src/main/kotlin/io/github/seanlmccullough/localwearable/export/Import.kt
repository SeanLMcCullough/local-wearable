package io.github.seanlmccullough.localwearable.export

import io.github.seanlmccullough.localwearable.data.Metric
import java.io.BufferedReader
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.util.zip.ZipInputStream

/** One reading from an export. [at] is UTC epoch seconds. */
data class ImportedReading(
    val metric: Metric,
    val at: Long,
    val value: Int,
)

/** The file isn't an export from this app. */
class NotAnExport : Exception()

/**
 * Reads back the ZIP that [Export] writes. Energy is skipped because it is worked out again, and
 * location because it is kept apart from readings.
 */
class Import(
    private val now: Instant,
) {
    /** Passes readings to [save] a batch at a time. Returns how many there were. */
    suspend fun readFrom(
        input: InputStream,
        save: suspend (List<ImportedReading>) -> Unit,
    ): Int {
        var count = 0
        var isExport = false
        ZipInputStream(Limited(input)).use { zip ->
            // One reader for everything would read past the end of an entry, so each gets its own.
            while (true) {
                val entry = zip.nextEntry ?: break
                val (metric, details) = Export.FILES.entries.find { "${it.value.name}.csv" == entry.name } ?: continue
                val csv = Limited(zip, closes = false).bufferedReader()
                if (csv.readLine()?.startsWith("time_utc,time_local,${details.column}") != true) throw NotAnExport()
                isExport = true
                count += readings(csv, metric, save)
            }
        }
        if (!isExport) throw NotAnExport()
        return count
    }

    private suspend fun readings(
        csv: BufferedReader,
        metric: Metric,
        save: suspend (List<ImportedReading>) -> Unit,
    ): Int {
        var count = 0
        val batch = mutableListOf<ImportedReading>()
        while (true) {
            val line = csv.readLine()
            if (line != null) parse(line, metric)?.let(batch::add)
            if (batch.size == BATCH || (line == null && batch.isNotEmpty())) {
                save(batch.toList())
                count += batch.size
                batch.clear()
            }
            if (line == null) return count
        }
    }

    /** Null for lines that were damaged or edited into something impossible. */
    private fun parse(
        line: String,
        metric: Metric,
    ): ImportedReading? {
        val fields = line.split(',', limit = 4)
        val at =
            try {
                Instant.parse(fields[0])
            } catch (_: DateTimeException) {
                return null
            }
        val value = fields.getOrNull(2)?.toIntOrNull() ?: return null
        val isPossible = at in EARLIEST..now + Duration.ofDays(1) && value in possible(metric)
        return if (isPossible) ImportedReading(metric, at.epochSecond, value) else null
    }

    private fun possible(metric: Metric) =
        when (metric) {
            Metric.HEART_RATE -> 1..300
            Metric.STEPS -> 1..1_000
            Metric.BLOOD_OXYGEN -> 1..100
            Metric.SLEEP_STAGE -> 0..255
        }

    /** Stops a tiny file that unpacks into a huge one from filling the phone. */
    private class Limited(
        input: InputStream,
        private val closes: Boolean = true,
    ) : FilterInputStream(input) {
        private var left = LARGEST

        override fun read(): Int = super.read().also { if (it >= 0) use(1) }

        override fun read(
            buffer: ByteArray,
            offset: Int,
            length: Int,
        ): Int = super.read(buffer, offset, length).also { if (it > 0) use(it) }

        private fun use(bytes: Int) {
            left -= bytes
            if (left < 0) throw IOException("The file is too large")
        }

        override fun close() {
            if (closes) super.close()
        }
    }

    private companion object {
        const val BATCH = 1_000

        /** More than ten years of readings. */
        const val LARGEST = 500_000_000L
        val EARLIEST: Instant = Instant.parse("2020-01-01T00:00:00Z")
    }
}
