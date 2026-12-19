package io.github.seanlmccullough.localwearable.overview

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val AWAKE = 0x00
private const val LIGHT = 0x28
private const val DEEP = 0x63

class OverviewTest {
    private val brisbane = ZoneId.of("Australia/Brisbane")
    private val today = LocalDate.of(2026, 1, 15)

    private fun at(
        day: LocalDate,
        time: String,
    ) = day.atTime(LocalTime.parse(time)).atZone(brisbane).toInstant()

    private fun sleep(
        day: LocalDate,
        from: String,
        vararg stages: Pair<Int, Int>,
    ): List<Reading> {
        var start = at(day, from).epochSecond
        return stages.flatMap { (code, minutes) ->
            List(minutes) { Reading(1, Metric.SLEEP_STAGE, start + it * 60, code) }.also { start += minutes * 60 }
        }
    }

    private fun night(readings: List<Reading>) = nightIn(readings, nightWindow(today, brisbane))

    @Test
    fun `a night runs from falling asleep to waking up`() {
        val night = checkNotNull(night(sleep(today, "00:30", AWAKE to 10, LIGHT to 60, AWAKE to 5, DEEP to 30, AWAKE to 20)))
        assertEquals(at(today, "00:40").epochSecond, night.from)
        assertEquals(at(today, "02:15").epochSecond, night.until)
        assertEquals(listOf(Stage.LIGHT, Stage.AWAKE, Stage.DEEP), night.runs.map { it.stage })
        assertEquals(90, night.minutesAsleep)
        assertEquals(5, night.minutes(Stage.AWAKE))
    }

    @Test
    fun `a nap does not stretch the night`() {
        val readings = sleep(today, "00:30", LIGHT to 400) + sleep(today, "09:15", LIGHT to 30)
        assertEquals(400, night(readings)?.minutesAsleep)
    }

    @Test
    fun `quarter hours the ring left out count as awake`() {
        val night = checkNotNull(night(sleep(today, "01:00", LIGHT to 60) + sleep(today, "02:15", DEEP to 45)))
        assertEquals(105, night.minutesAsleep)
        assertEquals(15, night.minutes(Stage.AWAKE))
        assertEquals(listOf(Stage.LIGHT, Stage.AWAKE, Stage.DEEP), night.runs.map { it.stage })
    }

    @Test
    fun `a night belongs to the day it ends on`() {
        val evening = sleep(today.minusDays(1), "22:00", LIGHT to 120)
        assertEquals(120, night(evening)?.minutesAsleep)
        assertNull(nightIn(evening, nightWindow(today.minusDays(1), brisbane)))
    }

    @Test
    fun `every moment belongs to the night whose window it is in`() {
        for (time in listOf("00:00", "17:59", "18:00", "23:59")) {
            val moment = at(today, time).epochSecond
            assertTrue(moment in nightWindow(nightOf(moment, brisbane), brisbane), time)
        }
    }

    @Test
    fun `lying awake all night is not sleep`() {
        assertNull(night(sleep(today, "01:00", AWAKE to 60)))
    }

    @Test
    fun `unknown codes count as sleep`() {
        val night = checkNotNull(night(sleep(today, "01:00", 0x42 to 20)))
        assertEquals(20, night.minutes(Stage.OTHER))
        assertEquals(20, night.minutesAsleep)
    }

    private fun heartRate(
        day: LocalDate,
        bpm: Int,
    ) = List(20) { Reading(1, Metric.HEART_RATE, at(day, "01:00").epochSecond + it * 300, bpm) }

    private fun steps(
        day: LocalDate,
        time: String,
        count: Int,
    ) = Reading(1, Metric.STEPS, at(day, time).epochSecond, count)

    @Test
    fun `says nothing about usual until there are three earlier days`() {
        val days = (0L..2L).map { today.minusDays(it) }
        val insights = overviewOf(at(today, "12:00"), brisbane, days.flatMap { heartRate(it, 55) }, emptyList(), emptyList())
        assertEquals(listOf(Insight(Topic.NIGHT_HEART_RATE, 55, usual = null)), insights)
    }

    @Test
    fun `compares with the middle of earlier days`() {
        val earlier = listOf(54, 55, 80).flatMapIndexed { i, bpm -> heartRate(today.minusDays(i + 1L), bpm) }
        val insight = overviewOf(at(today, "12:00"), brisbane, earlier + heartRate(today, 60), emptyList(), emptyList()).first()
        assertEquals(55, insight.usual)
        assertEquals(Comparison.MORE, insight.comparison)
    }

    private fun nightsBefore(bpm: (Int) -> Int) = (28 downTo 1).flatMap { heartRate(today.minusDays(it.toLong()), bpm(it)) }

    private fun tonight(
        before: List<Reading>,
        bpm: Int,
    ) = overviewOf(at(today, "12:00"), brisbane, before + heartRate(today, bpm), emptyList(), emptyList()).first()

    @Test
    fun `only says unusual outside the wearer's own spread`() {
        val steady = nightsBefore { 55 + it % 2 }
        assertEquals(listOf(false, true, true), listOf(61, 63, 48).map { tonight(steady, it).isUnusual })
        val varied = nightsBefore { 50 + it % 11 }
        assertEquals(listOf(false, true), listOf(63, 70).map { tonight(varied, it).isUnusual })
    }

    @Test
    fun `does not say unusual before two weeks of nights`() {
        assertEquals(false, tonight(nightsBefore { 55 }.takeLast(20 * 13), 90).isUnusual)
        assertEquals(true, tonight(nightsBefore { 55 }.takeLast(20 * 14), 90).isUnusual)
    }

    @Test
    fun `steps are compared at the same time of day, and only with days the ring was worn`() {
        val days = (0L..3L).map { today.minusDays(it) }
        val steps = days.flatMap { listOf(steps(it, "09:00", 3000), steps(it, "20:00", 9000)) }.sortedBy { it.at }
        val worn = days.flatMap { heartRate(it, 55) }.sortedBy { it.at }
        val insight = overviewOf(at(today, "12:00"), brisbane, worn, steps, emptyList()).last()
        assertEquals(Insight(Topic.STEPS, 3000, usual = 3000), insight)
        assertEquals(Comparison.SAME, insight.comparison)
    }

    @Test
    fun `days when the ring was mostly off are not used as usual`() {
        fun wornFor(
            day: LocalDate,
            readings: Int,
        ) = List(readings) { Reading(1, Metric.HEART_RATE, at(day, "07:00").epochSecond + it * 300, 60) }
        val days = (0L..3L).map { today.minusDays(it) }
        val steps = days.map { steps(it, "09:00", 3000) }.sortedBy { it.at }
        val barelyWorn = days.flatMap { wornFor(it, if (it == today) 60 else 6) }.sortedBy { it.at }
        assertEquals(emptyList(), overviewOf(at(today, "12:00"), brisbane, barelyWorn, steps, emptyList()))
    }

    @Test
    fun `waits until the night is over`() {
        val readings = sleep(today, "00:00", LIGHT to 180)
        assertEquals(emptyList(), overviewOf(at(today, "03:40"), brisbane, emptyList(), emptyList(), readings))
        assertEquals(180, overviewOf(at(today, "04:00"), brisbane, emptyList(), emptyList(), readings).single().value)
    }
}
