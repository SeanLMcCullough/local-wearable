package io.github.seanlmccullough.localwearable.insights

import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.WornTime
import io.github.seanlmccullough.localwearable.overview.Night
import io.github.seanlmccullough.localwearable.overview.SETTLES_AFTER
import io.github.seanlmccullough.localwearable.overview.Stage
import io.github.seanlmccullough.localwearable.overview.nightIn
import io.github.seanlmccullough.localwearable.overview.nightWindow
import io.github.seanlmccullough.localwearable.overview.sleepPatternOf
import io.github.seanlmccullough.localwearable.overview.times
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What a night tells, by the day it ends on. Each part is null when the ring didn't record enough. */
data class NightFigures(
    val day: LocalDate,
    val night: Night,
    /**
     * The lower quarter of readings while asleep. The ring counts some time awake in bed as asleep, and
     * readings then are much higher, so an average would mostly measure how long someone lay awake.
     */
    val overnightHeartRate: Double?,
    val highestHeartRate: Int?,
    /** Minutes from the midnight that starts [day], negative before it. */
    val middle: Int,
    /** Deep minutes as a share of minutes asleep, from 0 to 1. The ring's own estimate. */
    val deepShare: Double,
    val lowOxygenReadings: Int,
    /** The sleep regularity index over the week ending with this night, 0 to 100. */
    val regularity: Int?,
) {
    val minutesAsleep: Int get() = night.minutesAsleep
    val minutesAwake: Int get() = night.minutes(Stage.AWAKE)
}

/** What a whole day of activity tells. Null fields mean the ring wasn't worn enough to say. */
data class DayFigures(
    val day: LocalDate,
    val steps: Int,
    val activeMinutes: Int,
    val stillHours: Int,
)

/** Readings for one person, in time order, from which each day's figures come. */
class Readings(
    private val heartRate: List<Reading>,
    private val steps: List<Reading>,
    private val sleep: List<Reading>,
    private val oxygen: List<Reading>,
    private val zone: ZoneId,
) {
    private val worn = WornTime.of(heartRate, steps)

    /** Null until the night has settled, as the ring reports sleep late. */
    fun night(
        day: LocalDate,
        now: Instant,
    ): NightFigures? {
        val night = nightIn(sleep, nightWindow(day, zone)) ?: return null
        if (now.epochSecond - night.until < SETTLES_AFTER) return null
        val during = heartRate.filter { it.at in night.from until night.until }.map { it.value }
        val asleep = night.minutesAsleep.coerceAtLeast(1)
        return NightFigures(
            day = day,
            night = night,
            overnightHeartRate =
                during.takeIf { it.size >= Tuning.FEWEST_NIGHT_READINGS }?.let {
                    it.sorted()[
                        it.size *
                            Tuning.OVERNIGHT_QUANTILE /
                            100,
                    ].toDouble()
                },
            highestHeartRate = during.maxOrNull(),
            middle = night.times(day, zone).middle,
            deepShare = night.minutes(Stage.DEEP).toDouble() / asleep,
            lowOxygenReadings = oxygen.count { it.at in night.from until night.until && it.value < Tuning.Unusual.LOW_OXYGEN },
            regularity = regularity(day),
        )
    }

    private fun regularity(day: LocalDate): Int? {
        val first = day.minusDays(Tuning.Sleep.REGULARITY_NIGHTS - 1L)
        val nights = (0 until Tuning.Sleep.REGULARITY_NIGHTS).map { nightIn(sleep, nightWindow(first.plusDays(it.toLong()), zone)) }
        return sleepPatternOf(first, nights, sleep, worn, zone, emptySet()).regularity
    }

    /** Null for today, which isn't over, and for days the ring was off for most of. */
    fun day(
        day: LocalDate,
        now: Instant,
    ): DayFigures? {
        val from = day.atStartOfDay(zone).toEpochSecond()
        val until = day.plusDays(1).atStartOfDay(zone).toEpochSecond()
        if (now.epochSecond < until || worn.seconds(from, until) < HALF_DAY) return null
        val today = steps.filter { it.at in from until until }
        val active = today.count { it.value >= Tuning.Activity.ACTIVE_STEPS_PER_MINUTE }
        val still =
            (Tuning.Activity.DAY_STARTS until Tuning.Activity.DAY_ENDS).count { hour ->
                val start = day.atTime(hour, 0).atZone(zone).toEpochSecond()
                val end = start + HOUR
                worn.seconds(start, end) >= HOUR * 3 / 4 &&
                    today.filter { it.at in start until end }.sumOf { it.value } < Tuning.Activity.STILL_STEPS_PER_HOUR
            }
        return DayFigures(day, today.sumOf { it.value }, active, still)
    }

    private companion object {
        const val HOUR = 3600L
        const val HALF_DAY = 12 * HOUR
    }
}
