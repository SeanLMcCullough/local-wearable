package io.github.seanlmccullough.localwearable.ui.history

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistoryTest {
    private val sydney = ZoneId.of("Australia/Sydney")
    private val date = LocalDate.of(2026, 1, 15)

    private fun reading(
        day: LocalDate,
        hour: Int,
        minute: Int,
        value: Int,
    ) = Reading(1, Metric.HEART_RATE, day.atTime(hour, minute).atZone(sydney).toEpochSecond(), value)

    @Test
    fun `days have 23 or 25 hours when daylight saving changes`() {
        assertEquals(24, hours(date, sydney).size)
        assertEquals(25, hours(LocalDate.of(2026, 4, 5), sydney).size)
        assertEquals(23, hours(LocalDate.of(2026, 10, 4), sydney).size)
    }

    @Test
    fun `a day adds up steps by local hour`() {
        val steps = listOf(reading(date, 0, 0, 5), reading(date, 9, 1, 10), reading(date, 9, 59, 20), reading(date, 23, 59, 7))
        val bars = historyOf(Span.DAY, date, true, sydney, emptyList(), steps).stepBars
        assertEquals(mapOf(0 to 5, 9 to 30, 23 to 7), bars.filter { (it.value ?: 0) > 0 }.associate { it.start.hour to it.value })
    }

    @Test
    fun `a week groups by local day across a daylight saving change`() {
        val sunday = LocalDate.of(2026, 4, 5)
        val readings = listOf(reading(sunday, 1, 0, 60), reading(sunday, 12, 0, 70), reading(sunday, 23, 30, 90))
        val week = historyOf(Span.WEEK, sunday.plusDays(1), true, sydney, readings, readings)
        assertEquals(LocalDate.of(2026, 3, 31), week.first)
        assertEquals(listOf(null, null, null, null, null, 220, null), week.stepBars.map { it.value })
        assertEquals(HeartRateRange(sunday.atStartOfDay(sydney), low = 60, typical = 70, high = 90), week.heartRateRanges[5])
        assertNull(week.heartRateRanges[6])
    }

    @Test
    fun `a year averages each week over the days that have steps`() {
        val steps = listOf(reading(date.minusDays(8), 9, 0, 500), reading(date.minusDays(2), 9, 0, 1000), reading(date, 9, 0, 3000))
        val year = historyOf(Span.YEAR, date, true, sydney, steps, steps)
        assertEquals(52, year.stepBars.size)
        assertEquals(listOf(500, 2000), year.stepBars.takeLast(2).map { it.value })
        assertEquals(listOf(500, 3000), year.heartRateRanges.takeLast(2).map { it?.high })
        assertEquals(364, year.nights.size)
    }

    /** A reading every 5 minutes, as when the ring is worn. */
    private fun worn(
        day: LocalDate,
        from: Int,
        until: Int,
    ) = (from * 12 until until * 12).map { reading(day, it / 12, it % 12 * 5, 60) }

    @Test
    fun `an hour without steps is zero if the ring was worn, and unknown if not`() {
        val day = historyOf(Span.DAY, date, false, sydney, worn(date, 8, 12), listOf(reading(date, 9, 0, 50)))
        assertEquals(listOf(null, 0, 50, 0, 0, null), day.stepBars.subList(7, 13).map { it.value })
        assertEquals(50, day.stepsPerDay)
        assertEquals(240, day.wornMinutes)
        assertEquals(listOf(0f..8 / 24f, 12 / 24f..1f), day.notWorn)
    }

    @Test
    fun `a day that isn't over yet is only shaded up to the last reading`() {
        val today = historyOf(Span.DAY, date, true, sydney, worn(date, 0, 6), emptyList())
        assertEquals(emptyList(), today.notWorn)
        assertEquals(0, today.stepsPerDay)
    }

    @Test
    fun `nothing is shaded from before there was a ring`() {
        val first = reading(date, 12, 0, 60)
        val day = historyOf(Span.DAY, date, true, sydney, worn(date, 12, 15), emptyList(), ringSince = first.at)
        assertEquals(emptyList(), day.notWorn)
        assertEquals(
            emptyList(),
            historyOf(Span.WEEK, date, true, sydney, worn(date, 0, 15), emptyList(), ringSince = reading(date, 0, 0, 60).at).notWorn,
        )
        assertNull(historyOf(Span.DAY, date.minusDays(1), false, sydney, emptyList(), emptyList(), ringSince = first.at).stepsPerDay)
    }

    @Test
    fun `today only counts towards the average when there is nothing else`() {
        val yesterday = date.minusDays(1)
        val steps = listOf(reading(yesterday, 9, 0, 8000), reading(date, 9, 0, 2000))
        val both = historyOf(Span.WEEK, date, true, sydney, worn(yesterday, 0, 24) + worn(date, 0, 12), steps)
        assertEquals(8000, both.stepsPerDay)
        assertEquals(2000, historyOf(Span.WEEK, date, true, sydney, worn(date, 0, 12), steps.drop(1)).stepsPerDay)
    }

    @Test
    fun `averages leave out days when the ring was mostly off`() {
        val yesterday = date.minusDays(1)
        val heartRate = worn(yesterday, 7, 22) + worn(date, 8, 9)
        val steps = listOf(reading(yesterday, 9, 0, 8000), reading(date, 8, 30, 100))
        val week = historyOf(Span.WEEK, date, true, sydney, heartRate, steps)
        assertEquals(8000, week.stepsPerDay)
        assertEquals(listOf(8000, 100), week.stepBars.takeLast(2).map { it.value })
        assertEquals(5, week.notWorn.size)
    }

    @Test
    fun `a range of readings includes its start but not its end`() {
        val readings = listOf(0, 5, 5, 10, 15).map { reading(date, 8, it, it) }
        assertEquals(listOf(5, 5, 10), readings.between(readings[1].at, readings[4].at).map { it.value })
        assertEquals(emptyList(), readings.between(0, 1))
        assertEquals(emptyList(), emptyList<Reading>().between(0, 1))
    }

    @Test
    fun `lines break where readings are missing`() {
        val readings = listOf(0, 5, 11, 40, 45).map { reading(date, 8, it, 70) }
        assertEquals(listOf(3, 2), splitAtGaps(readings).map { it.size })
        assertEquals(emptyList(), splitAtGaps(emptyList()))
    }

    @Test
    fun `a trend ignores lone odd readings but follows lasting changes`() {
        fun trend(vararg bpm: Int) = smoothed(bpm.mapIndexed { i, value -> reading(date, 8, i * 5, value) }).map { it.value }
        assertEquals(listOf(54, 54, 54, 54, 54), trend(54, 54, 108, 54, 54))
        assertEquals(listOf(60, 60, 60, 90, 90, 90), trend(60, 60, 60, 90, 90, 90))
    }

    @Test
    fun `axes use round numbers and cover the data`() {
        assertEquals(listOf(0, 1, 2, 3, 4), Axis.fromZero(1).ticks)
        assertEquals(listOf(0, 1000, 2000, 3000, 4000), Axis.fromZero(3900).ticks)
        assertEquals(listOf(50, 60, 70, 80, 90), Axis.around(58, 90).ticks)
        assertEquals(listOf(0, 120, 240, 360, 480), Axis.hours(445).ticks)
        assertEquals(listOf(85, 90, 95, 100), Axis.percent(93).ticks)
        assertEquals(listOf(80, 85, 90, 95, 100), Axis.percent(82).ticks)
        assertEquals(listOf(65, 75, 85, 95, 100), Axis.percent(66).ticks)
        for (low in 30..120) {
            for (high in low..220) {
                val ticks = Axis.around(low, high).ticks
                assertTrue(ticks.first() <= low && ticks.last() >= high && ticks.size in 3..6, "$low to $high: $ticks")
            }
        }
    }
}
