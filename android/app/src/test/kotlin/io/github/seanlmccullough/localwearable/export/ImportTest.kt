package io.github.seanlmccullough.localwearable.export

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import io.github.seanlmccullough.localwearable.location.LocationPoint
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private const val START = 1_767_286_800L

class ImportTest {
    private class Source(
        private val readings: List<Reading>,
    ) : ExportSource {
        override suspend fun rings() = listOf(Ring("02:00:00:00:00:01", "Anko, \"43721191\"", id = 1))

        override suspend fun page(
            metric: Metric,
            from: Long,
            until: Long,
            after: Reading?,
            limit: Int,
        ) = readings.filter { it.metric == metric && it.at > (after?.at ?: -1) }.sortedBy { it.at }.take(limit)

        override suspend fun activeEnergy(
            from: Long,
            until: Long,
        ) = mapOf(START / 60 to 1.5)

        override suspend fun locations(
            from: Long,
            until: Long,
            after: Long,
            limit: Int,
        ) = listOf(LocationPoint(START, -33.5, 151.25, 5f, null)).filter { it.at > after }
    }

    private fun import(file: ByteArray): List<ImportedReading> {
        val found = mutableListOf<ImportedReading>()
        val count = runBlocking { Import(Instant.ofEpochSecond(START + 86_400)).readFrom(file.inputStream()) { found += it } }
        assertEquals(found.size, count)
        return found
    }

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, text) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
        }
        return bytes.toByteArray()
    }

    @Test
    fun `reads back everything an export holds, across batches`() {
        val readings =
            List(2_500) { Reading(1, Metric.HEART_RATE, START + it * 60, 50 + it % 60) } +
                Reading(1, Metric.STEPS, START, 30) +
                Reading(1, Metric.BLOOD_OXYGEN, START, 97) +
                Reading(1, Metric.SLEEP_STAGE, START, 0)
        val file = ByteArrayOutputStream()
        runBlocking { Export(Source(readings), ZoneId.of("Australia/Brisbane"), null, true, true).writeTo(file) }
        assertEquals(readings.map { ImportedReading(it.metric, it.at, it.value) }.toSet(), import(file.toByteArray()).toSet())
    }

    @Test
    fun `skips damaged and impossible lines`() {
        val csv =
            """
            time_utc,time_local,bpm,ring
            2026-01-01T17:00:00Z,x,61,ring #1
            yesterday,x,61,ring #1
            2026-01-01T17:05:00Z,x,900,ring #1
            2026-01-01T17:10:00Z,x,,ring #1
            1970-01-01T00:00:00Z,x,61,ring #1
            2099-01-01T00:00:00Z,x,61,ring #1

            2026-01-01T17:15:00Z
            """.trimIndent()
        assertEquals(listOf(61), import(zip("heart_rate.csv" to csv)).map { it.value })
    }

    @Test
    fun `refuses other files`() {
        assertFailsWith<NotAnExport> { import("not a zip".toByteArray()) }
        assertFailsWith<NotAnExport> { import(zip("photo.jpg" to "x")) }
        assertFailsWith<NotAnExport> { import(zip("heart_rate.csv" to "date;pulse\n1;2")) }
    }
}
