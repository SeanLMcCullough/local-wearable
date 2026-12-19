package io.github.seanlmccullough.localwearable.overview

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.WornTime
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SleepPatternTest {
    private val sydney = ZoneId.of("Australia/Sydney")

    /** A Monday. */
    private val monday = LocalDate.of(2026, 1, 5)

    /** Asleep from [from] to [until], in minutes from the midnight that starts [day]. */
    private fun asleep(
        day: LocalDate,
        from: Int,
        until: Int,
    ) = (from until until).map {
        val at =
            day
                .atStartOfDay()
                .plusMinutes(it.toLong())
                .atZone(sydney)
                .toEpochSecond()
        Reading(1, Metric.SLEEP_STAGE, at, 0x28)
    }

    private fun pattern(
        first: LocalDate,
        days: Int,
        wornHours: LongRange = 0L..23L,
        times: (LocalDate) -> Pair<Int, Int>?,
    ): SleepPattern {
        val all = (0L until days).map { first.plusDays(it) }
        val sleep = (all + first.plusDays(days.toLong())).flatMap { day -> times(day)?.let { asleep(day, it.first, it.second) }.orEmpty() }
        val nights = all.map { nightIn(sleep, nightWindow(it, sydney)) }
        val heartRate =
            (all + first.plusDays(days.toLong())).flatMap { day ->
                wornHours.flatMap { hour ->
                    val from = day.atTime(hour.toInt(), 0).atZone(sydney).toEpochSecond()
                    (0L until 3600 step 300).map { Reading(1, Metric.HEART_RATE, from + it, 60) }
                }
            }
        return sleepPatternOf(first, nights, sleep, WornTime.of(heartRate, emptyList()), sydney, WEEKEND)
    }

    @Test
    fun `the same times every day is perfectly regular`() {
        val pattern = pattern(monday, 14) { -60 to 400 }
        assertEquals(SleepPattern(SleepTimes(-60, 400), regularity = 100, laterOnDaysOff = 0), pattern)
    }

    @Test
    fun `sleeping at opposite times each day scores nothing`() {
        val pattern = pattern(monday, 14) { if (it.toEpochDay() % 2 == 0L) 0 to 700 else 720 to 1080 }
        assertEquals(0, pattern.regularity)
    }

    @Test
    fun `an hour of difference costs some regularity`() {
        // Each pair of days differs by an hour at both ends, which is 120 of 1440 minutes.
        val pattern = pattern(monday, 14) { if (it.toEpochDay() % 2 == 0L) 0 to 420 else 60 to 480 }
        assertEquals(83, pattern.regularity)
    }

    @Test
    fun `sleep moves on days off`() {
        val pattern = pattern(monday, 14) { if (it.dayOfWeek in WEEKEND) 30 to 540 else -60 to 390 }
        assertEquals(120, pattern.laterOnDaysOff)
        assertEquals(SleepTimes(-60, 390), pattern.usual)
    }

    @Test
    fun `a daylight saving change is not a change of habit`() {
        assertEquals(100, pattern(LocalDate.of(2026, 3, 30), 14) { 240 to 600 }.regularity)
    }

    @Test
    fun `says nothing from too little`() {
        assertEquals(SleepPattern(), pattern(monday, 2) { 0 to 420 })
        val noWeekend = pattern(monday, 5) { 0 to 420 }
        assertNull(noWeekend.laterOnDaysOff)
        assertNull(noWeekend.regularity)
        assertEquals(SleepTimes(0, 420), noWeekend.usual)
    }

    @Test
    fun `days when the ring was mostly off say nothing about regularity`() {
        assertNull(pattern(monday, 14, wornHours = 0L..7L) { 0 to 420 }.regularity)
    }

    @Test
    fun `nights without a reading are left out`() {
        val pattern = pattern(monday, 14) { if (it.dayOfMonth % 3 == 0) null else 0 to 420 }
        assertEquals(SleepTimes(0, 420), pattern.usual)
        assertTrue(checkNotNull(pattern.regularity) < 100)
    }
}
