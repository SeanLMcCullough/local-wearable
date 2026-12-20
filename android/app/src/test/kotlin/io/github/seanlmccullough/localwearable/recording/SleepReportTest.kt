package io.github.seanlmccullough.localwearable.recording

import io.github.seanlmccullough.localwearable.data.Metric
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val START = 1_767_276_000L

class SleepReportTest {
    private fun recording(minutes: Int) =
        Recording(1, RecordingKind.SLEEP, START, START + 36_000, oxygenEvery = 120, endedAt = START + minutes * 60)

    private fun rows(
        metric: Metric,
        values: Map<Int, Int>,
    ) = values.entries.groupBy { (START + it.key) / 60 }.map { (minute, some) ->
        val bytes = ByteArray(60)
        for ((second, value) in some) bytes[((START + second) % 60).toInt()] = value.toByte()
        RecordingMinute(1, metric, minute, bytes)
    }

    private fun heartRate(
        seconds: IntRange,
        bpm: (Int) -> Int,
    ) = rows(Metric.HEART_RATE, seconds.associateWith(bpm))

    private fun oxygen(vararg percent: Int) = rows(Metric.BLOOD_OXYGEN, percent.withIndex().associate { it.index * 120 to it.value })

    @Test
    fun `a full recording is complete, even with pauses for blood oxygen`() {
        val report = sleepReport(recording(60), rows(Metric.HEART_RATE, (0 until 3600).filter { it % 120 >= 25 }.associateWith { 60 }))
        assertEquals(100, report.complete)
        assertEquals(emptyList(), report.gaps)
    }

    @Test
    fun `missing time is counted, including at the end`() {
        val report = sleepReport(recording(60), heartRate(0 until 1800) { 60 })
        assertEquals(50, report.complete)
        assertEquals(30, report.longestGap)
        assertEquals(1, report.gaps.size)
    }

    @Test
    fun `the ring's own log shows up in gaps only, and leaves the summary alone`() {
        val minutes = heartRate(0 until 1800) { 60 }
        val ringLog = (0 until 60 step 4).map { Sample(START + it * 60, 90) }
        val report = sleepReport(recording(60), minutes, ringLog)
        assertEquals((32 until 60 step 4).map { START + it * 60 }, report.ringHeartRate.map { it.at })
        assertEquals(sleepReport(recording(60), minutes), report.copy(ringHeartRate = emptyList()))
    }

    @Test
    fun `nothing measured is reported as nothing, not as zeros`() {
        val report = sleepReport(recording(60), emptyList())
        assertEquals(0, report.complete)
        assertNull(report.heartRateSummary)
        assertNull(report.oxygenSummary)
    }

    @Test
    fun `a single low blood oxygen is told apart from a repeated one`() {
        val summary = checkNotNull(sleepReport(recording(60), oxygen(97, 96, 84, 97, 92, 91, 96, 97)).oxygenSummary)
        assertEquals(84, summary.lowest)
        assertEquals(92, summary.lowestTwice)
        assertEquals(96, summary.typical)
        assertEquals(OxygenShares(from95 = 5 / 8f, from90 = 2 / 8f, below90 = 1 / 8f), summary.shares)
    }

    @Test
    fun `rises are climbs that last, not single odd readings`() {
        val rising = setOf(600, 1500, 2400)
        val values =
            heartRate(0 until 3600) { second ->
                when {
                    rising.any { second in it until it + 40 } -> 78
                    second % 300 == 7 -> 80
                    else -> 60
                }
            }
        val summary = checkNotNull(sleepReport(recording(60), values).heartRateSummary)
        assertEquals(3, summary.rises)
        assertEquals(60, summary.typical)
        assertEquals(0, summary.doubtful)
    }

    @Test
    fun `beats counted twice are doubtful, and not a rise`() {
        val values = heartRate(0 until 3600) { if (it % 300 in 200 until 230) 108 else 54 }
        val summary = checkNotNull(sleepReport(recording(60), values).heartRateSummary)
        assertEquals(0, summary.rises)
        assertEquals(10, summary.doubtful)
        assertEquals(54, summary.lowest)
        val wholeMinutes = heartRate(0 until 3600) { if (it / 60 % 20 == 10) 110 else 55 }
        assertEquals(3, sleepReport(recording(60), wholeMinutes).doubtfulMinutes.size)
    }

    @Test
    fun `the lowest heart rate has to last`() {
        val values =
            heartRate(0 until 3600) {
                if (it in 1200 until 1260) {
                    40
                } else if (it in 2400 until 2760) {
                    52
                } else {
                    60
                }
            }
        assertEquals(52, sleepReport(recording(60), values).heartRateSummary?.lowest)
    }
}
