package io.github.seanlmccullough.localwearable.insights

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.energy.Sex
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InsightsTest {
    private val zone: ZoneId = ZoneOffset.ofHours(10)
    private val today: LocalDate = LocalDate.of(2026, 12, 25)
    private val now = today.atTime(12, 0).atZone(zone).toInstant()

    /** A night from 11 pm to 7 am, with heart rate every 6 minutes, and a day of steps before it. */
    private class Person {
        val heartRate = mutableListOf<Reading>()
        val steps = mutableListOf<Reading>()
        val sleep = mutableListOf<Reading>()
        val oxygen = mutableListOf<Reading>()
    }

    private fun Person.night(
        day: LocalDate,
        bpm: Int = 55,
        hours: Double = 7.5,
        spikeAt: Int? = null,
        lowOxygen: Int = 0,
    ) {
        val from =
            day
                .minusDays(1)
                .atTime(23, 0)
                .atZone(zone)
                .toEpochSecond()
        val minutes = (hours * 60).toInt()
        for (m in 0 until minutes) sleep += Reading(1, Metric.SLEEP_STAGE, from + m * 60, if (m % 90 < 20) 0x63 else 0x28)
        for (m in 0 until minutes step 6) heartRate += Reading(1, Metric.HEART_RATE, from + m * 60, if (m == spikeAt) 120 else bpm)
        repeat(lowOxygen) { oxygen += Reading(1, Metric.BLOOD_OXYGEN, from + 3600L * (it + 1), 88) }
    }

    private fun Person.walk(
        day: LocalDate,
        perMinute: Int = 12,
    ) {
        val from = day.atTime(7, 0).atZone(zone).toEpochSecond()
        for (m in 0 until 15 * 60) {
            steps += Reading(1, Metric.STEPS, from + m * 60, if (m % 60 < 10) 110 else perMinute)
            if (m % 6 == 0) heartRate += Reading(1, Metric.HEART_RATE, from + m * 60, 75)
        }
    }

    /** [days] ordinary days and nights ending today, with [change] applied to some of them. */
    private fun person(
        days: Int,
        change: Person.(LocalDate, Int) -> Boolean = { _, _ -> false },
    ): Person =
        Person().apply {
            for (back in days - 1 downTo 0) {
                val day = today.minusDays(back.toLong())
                walk(day.minusDays(1))
                if (!change(day, back)) night(day)
            }
        }

    private fun insights(
        p: Person,
        sex: Sex? = Sex.MALE,
        age: Int? = 45,
    ): DayInsights {
        fun sorted(list: List<Reading>) = list.sortedBy { it.at }
        return Insights(Readings(sorted(p.heartRate), sorted(p.steps), sorted(p.sleep), sorted(p.oxygen), zone), sex, age).on(today, now)
    }

    @Test
    fun `weights add up to 100`() {
        with(Tuning.Readiness) { assertEquals(100, OVERNIGHT_HEART_RATE + SLEEP + ACTIVITY_BALANCE + REGULARITY) }
        with(Tuning.Sleep) { assertEquals(100, TIME_ASLEEP + TIMING + REGULARITY + UNBROKEN + DEEP) }
        with(Tuning.Activity) { assertEquals(100, STEPS + ACTIVE_MINUTES + STILL_HOURS) }
    }

    @Test
    fun `every source is listed for the Sources page`() {
        val listed = JSONObject(File("../../docs/sources.json").readText()).getJSONArray("sources")
        val ids = (0 until listed.length()).map { listed.getJSONObject(it).getString("id") }.toSet()
        assertEquals(emptySet(), Tuning.SOURCES - ids)
    }

    @Test
    fun `a steady month scores well and has finished learning`() {
        val result = insights(person(30))
        assertFalse(result.isLearning)
        assertTrue(result.readiness!!.value >= 85, "readiness ${result.readiness}")
        assertTrue(result.sleep!!.value >= 85, "sleep ${result.sleep}")
        assertNotNull(result.activity)
        assertNotNull(result.resilience)
        assertEquals(emptyList(), result.notes)
    }

    @Test
    fun `the first night already has scores, marked as learning`() {
        val result = insights(person(1))
        assertTrue(result.isLearning)
        assertEquals(0, result.ownNights)
        assertNotNull(result.readiness)
        assertNull(result.resilience)
    }

    @Test
    fun `a raised heart rate two nights running is noted, and one night isn't`() {
        val twice = person(30) { day, back -> back <= 1 && true.also { night(day, bpm = 61) } }
        assertEquals(listOf(NoteKind.RAISED_HEART_RATE), insights(twice).notes.map { it.kind })
        val once = person(30) { day, back -> back == 0 && true.also { night(day, bpm = 61) } }
        assertEquals(emptyList(), insights(once).notes)
        assertTrue(insights(once).readiness!!.value < insights(person(30)).readiness!!.value)
    }

    @Test
    fun `a short night, a spike and low oxygen are each noted`() {
        val short = person(30) { day, back -> back == 0 && true.also { night(day, hours = 5.0) } }
        assertEquals(listOf(NoteKind.SHORT_NIGHT), insights(short).notes.map { it.kind })
        assertTrue(insights(short).sleep!!.value < 70)
        val spike = person(30) { day, back -> back == 0 && true.also { night(day, spikeAt = 120) } }
        assertEquals(listOf(NoteKind.HEART_RATE_SPIKE), insights(spike).notes.map { it.kind })
        val oneLow = person(30) { day, back -> back == 0 && true.also { night(day, lowOxygen = 1) } }
        assertEquals(emptyList(), insights(oneLow).notes)
        val twoLow = person(30) { day, back -> back == 0 && true.also { night(day, lowOxygen = 2) } }
        assertEquals(listOf(NoteKind.LOW_OXYGEN), insights(twoLow).notes.map { it.kind })
    }

    @Test
    fun `without a profile it starts from all adults`() {
        val result = insights(person(1), sex = null, age = null)
        assertFalse(result.hasProfile)
        assertNotNull(result.readiness)
    }

    private fun checkIns(
        days: Int,
        capable: Int,
    ) = (1..days).associate {
        val day = today.minusDays(it.toLong()).toEpochDay()
        day to
            io.github.seanlmccullough.localwearable.data
                .CheckIn(day, 0, 3, 3, 3, 3, capable, "", null, null, null)
    }

    private fun withCheckIns(
        p: Person,
        days: Int,
        capable: Int,
    ): DayInsights {
        fun sorted(list: List<Reading>) = list.sortedBy { it.at }
        return Insights(
            Readings(sorted(p.heartRate), sorted(p.steps), sorted(p.sleep), sorted(p.oxygen), zone),
            Sex.MALE,
            45,
            checkIns(days, capable),
        ).on(today, now)
    }

    @Test
    fun `check-ins pull Readiness towards how someone feels, after a week`() {
        val plain = insights(person(30)).readiness!!.value
        val few = withCheckIns(person(30), 5, capable = 2)
        assertEquals(plain, few.readiness!!.value, "too few to adjust")
        assertTrue(few.seemsOff, "but enough to see the score is off")
        val many = withCheckIns(person(30), 14, capable = 2)
        assertTrue(many.readiness!!.value < plain, "${many.readiness} against $plain")
        assertEquals(-Tuning.CheckIns.MOST_POINTS, many.readiness!!.adjustment, "never more than the most")
        val agree = withCheckIns(person(30), 14, capable = 5)
        assertFalse(agree.seemsOff)
        assertTrue(agree.readiness!!.adjustment in 0..10)
    }

    @Test
    fun `bands match the dial`() {
        assertEquals(listOf(Band.PAY_ATTENTION, Band.FAIR, Band.GOOD, Band.OPTIMAL), listOf(59, 60, 70, 85).map(Band::of))
    }
}
