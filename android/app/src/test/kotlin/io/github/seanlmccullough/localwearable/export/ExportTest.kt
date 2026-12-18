package io.github.seanlmccullough.localwearable.export

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import kotlinx.coroutines.test.runTest
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val ADDRESS = "02:00:00:00:00:01"

private class FakeSource(
    private val readings: List<Reading>,
) : ExportSource {
    val energyDays = mutableListOf<Pair<Long, Long>>()

    override suspend fun rings() = listOf(Ring("02:00:00:00:00:02", "Anko43721191", id = 1), Ring(ADDRESS, ADDRESS, id = 2))

    override suspend fun page(
        metric: Metric,
        from: Long,
        until: Long,
        after: Reading?,
        limit: Int,
    ) = readings
        .filter { it.metric == metric && it.at >= from && it.at < until }
        .sortedWith(compareBy({ it.at }, { it.ring }))
        .filter { after == null || it.at > after.at || (it.at == after.at && it.ring > after.ring) }
        .take(limit)

    override suspend fun activeEnergy(
        from: Long,
        until: Long,
    ): Map<Long, Double> {
        energyDays += from to until
        return mapOf(from / 60 to 1.5, from / 60 + 1 to 0.0)
    }
}

class ExportTest {
    private val sydney = ZoneId.of("Australia/Sydney")

    private fun heartRate(
        time: String,
        value: Int,
        ring: Long = 1,
    ) = Reading(ring, Metric.HEART_RATE, Instant.parse(time).epochSecond, value)

    private suspend fun export(
        source: ExportSource,
        dates: DateRange? = null,
        includeEnergy: Boolean = false,
    ): Pair<Int, Map<String, List<String>>> {
        val output = ByteArrayOutputStream()
        val count = Export(source, sydney, dates, includeEnergy).writeTo(output)
        val zip = ZipInputStream(ByteArrayInputStream(output.toByteArray()))
        val files =
            generateSequence { zip.nextEntry }.associate {
                it.name to
                    zip
                        .readBytes()
                        .decodeToString()
                        .trimEnd()
                        .lines()
            }
        return count to files
    }

    @Test
    fun `local times show the offset across a daylight saving change`() =
        runTest {
            // Clocks in Sydney go back an hour at 16:00 UTC, so 2:30 am happens twice.
            val source = FakeSource(listOf(heartRate("2026-04-04T15:30:00Z", 60), heartRate("2026-04-04T16:30:00Z", 61)))
            val (count, files) = export(source)
            assertEquals(2, count)
            assertEquals(
                listOf(
                    "time_utc,time_local,bpm,ring",
                    "2026-04-04T15:30:00Z,2026-04-05T02:30:00+11:00,60,Anko43721191 #1",
                    "2026-04-04T16:30:00Z,2026-04-05T02:30:00+10:00,61,Anko43721191 #1",
                ),
                files["heart_rate.csv"],
            )
        }

    @Test
    fun `nothing is lost or repeated between pages`() =
        runTest {
            val start = Instant.parse("2026-01-01T00:00:00Z").epochSecond
            val readings = (0 until 4_500).flatMap { i -> listOf(1L, 2L).map { Reading(it, Metric.STEPS, start + i * 60, i + 1) } }
            val (count, files) = export(FakeSource(readings))
            val rows = files.getValue("steps.csv").drop(1)
            assertEquals(9_000, count)
            assertEquals(9_000, rows.toSet().size)
            assertEquals(readings.sumOf { it.value }, rows.sumOf { it.split(",")[2].toInt() })
        }

    @Test
    fun `a ring's address is never written`() =
        runTest {
            val (_, files) = export(FakeSource(listOf(heartRate("2026-01-01T00:00:00Z", 60, ring = 2))))
            assertTrue(files.getValue("heart_rate.csv")[1].endsWith(",ring #2"))
            assertFalse(files.values.flatten().any { ADDRESS in it })
        }

    @Test
    fun `dates are whole days where the person is`() =
        runTest {
            val source =
                FakeSource(
                    listOf(
                        heartRate("2026-01-14T12:59:59Z", 1), // the last second of the 14th in Sydney
                        heartRate("2026-01-14T13:00:00Z", 2),
                        heartRate("2026-01-15T12:59:59Z", 3),
                        heartRate("2026-01-15T13:00:00Z", 4),
                    ),
                )
            val day = LocalDate.of(2026, 1, 15)
            val (_, files) = export(source, DateRange(day, day), includeEnergy = true)
            assertEquals(listOf("2", "3"), files.getValue("heart_rate.csv").drop(1).map { it.split(",")[2] })
            assertEquals(1, source.energyDays.size)
            assertEquals(
                listOf("2026-01-14T13:00:00Z,2026-01-15T00:00:00+11:00,1.50"),
                files.getValue("active_energy_estimate.csv").drop(1),
            )
        }

    @Test
    fun `energy is left out unless asked for`() =
        runTest {
            val (_, files) = export(FakeSource(emptyList()))
            assertEquals(setOf("README.txt", "heart_rate.csv", "steps.csv", "blood_oxygen.csv", "sleep_stages.csv"), files.keys)
        }
}
