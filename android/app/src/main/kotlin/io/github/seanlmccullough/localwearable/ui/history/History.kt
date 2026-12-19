package io.github.seanlmccullough.localwearable.ui.history

import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.energy.EnergyUnit
import io.github.seanlmccullough.localwearable.overview.Night
import io.github.seanlmccullough.localwearable.overview.nightIn
import io.github.seanlmccullough.localwearable.overview.nightWindow
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

enum class Span(
    val days: Long,
) {
    DAY(1),
    WEEK(7),
}

data class Bar(
    val start: ZonedDateTime,
    val value: Int,
)

/** Energy above resting, in [unit]. */
data class EnergyBars(
    val unit: EnergyUnit,
    val bars: List<Bar>,
)

data class DayRange(
    val start: ZonedDateTime,
    val low: Int,
    val typical: Int,
    val high: Int,
)

/** What the charts show for [first] to [last], inclusive. Days are in the viewer's time zone. */
data class History(
    val span: Span,
    val first: LocalDate,
    val last: LocalDate,
    val zone: ZoneId,
    val isLatest: Boolean,
    val heartRate: List<Reading>,
    val stepBars: List<Bar>,
    /** Null without a profile. */
    val activeEnergy: EnergyBars? = null,
    /** One for each day, or null for days without sleep. */
    val nights: List<Night?> = emptyList(),
) {
    private val start = first.atStartOfDay(zone).toEpochSecond()
    private val end = last.plusDays(1).atStartOfDay(zone).toEpochSecond()

    /** Null for days without readings. */
    val heartRateByDay: List<DayRange?> =
        days(first, last).map { date ->
            val day = date.atStartOfDay(zone)
            val values = heartRate.between(day, day.plusDays(1)).map { it.value }.sorted()
            if (values.isEmpty()) null else DayRange(day, values.first(), values[values.size / 2], values.last())
        }

    /** Where [at] falls between the ends of the chart, from 0 to 1. */
    fun position(at: Instant): Float = (at.epochSecond - start).toFloat() / (end - start)
}

fun historyOf(
    span: Span,
    last: LocalDate,
    isLatest: Boolean,
    zone: ZoneId,
    heartRate: List<Reading>,
    steps: List<Reading>,
    /** The unit to show, and kcal for each minute. */
    active: Pair<EnergyUnit, Map<Long, Double>>? = null,
    sleep: List<Reading> = emptyList(),
): History {
    val first = last.minusDays(span.days - 1)
    val starts =
        when (span) {
            Span.DAY -> hours(first, zone)
            Span.WEEK -> days(first, last).map { it.atStartOfDay(zone) }
        }
    val ends = starts.drop(1) + last.plusDays(1).atStartOfDay(zone)
    val bars = starts.zip(ends) { start, end -> Bar(start, steps.between(start, end).sumOf { it.value }) }
    val energy =
        active?.let { (unit, kcalByMinute) ->
            val energyBars =
                starts.zip(ends) { start, end ->
                    val minutes = start.toEpochSecond() / 60 until end.toEpochSecond() / 60
                    Bar(start, unit.fromKcal(kcalByMinute.filterKeys { it in minutes }.values.sum()))
                }
            EnergyBars(unit, energyBars)
        }
    val nights = days(first, last).map { nightIn(sleep, nightWindow(it, zone)) }
    return History(span, first, last, zone, isLatest, heartRate, bars, energy, nights)
}

private fun days(
    first: LocalDate,
    last: LocalDate,
): List<LocalDate> = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.toList()

/** Has 23 or 25 entries when daylight saving changes. */
internal fun hours(
    date: LocalDate,
    zone: ZoneId,
): List<ZonedDateTime> = generateSequence(date.atStartOfDay(zone)) { it.plusHours(1) }.takeWhile { it.toLocalDate() == date }.toList()

private fun List<Reading>.between(
    start: ZonedDateTime,
    end: ZonedDateTime,
) = filter { it.at >= start.toEpochSecond() && it.at < end.toEpochSecond() }

/** The ring reads every 4 to 6 minutes, so a longer pause means readings were missed. */
private val LONGEST_PAUSE: Duration = Duration.ofMinutes(15)

/** Splits readings where some are missing, so charts don't draw a line across the gap. */
internal fun splitAtGaps(readings: List<Reading>): List<List<Reading>> {
    val runs = mutableListOf<MutableList<Reading>>()
    for (reading in readings) {
        val previous = runs.lastOrNull()?.last()
        if (previous == null || reading.at - previous.at > LONGEST_PAUSE.seconds) runs += mutableListOf<Reading>()
        runs.last() += reading
    }
    return runs
}

/**
 * Replaces each reading with the middle of the five around it. Single readings from the ring can be
 * far off, and unlike an average, the middle ignores them.
 */
internal fun smoothed(run: List<Reading>): List<Reading> =
    run.mapIndexed { i, reading ->
        val around = run.subList((i - 2).coerceAtLeast(0), (i + 3).coerceAtMost(run.size)).map { it.value }.sorted()
        reading.copy(value = around[around.size / 2])
    }
