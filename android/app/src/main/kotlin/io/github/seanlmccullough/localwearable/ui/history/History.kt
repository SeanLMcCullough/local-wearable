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
import java.util.TreeMap
import kotlin.math.roundToInt

/** @param daysPerBar null for a bar each hour */
enum class Span(
    val days: Long,
    val daysPerBar: Long?,
) {
    DAY(1, null),
    WEEK(7, 1),
    MONTH(30, 1),

    /** 52 whole weeks. */
    YEAR(364, 7),
}

/** When one covers several days, [value] is the average for the days that have any. */
data class Bar(
    val start: ZonedDateTime,
    val value: Int,
)

/** Energy above resting, in [unit]. */
data class EnergyBars(
    val unit: EnergyUnit,
    val bars: List<Bar>,
)

/** Heart rate over one bar. */
data class HeartRateRange(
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
    /** One for each day, oldest first, or null for days without sleep. */
    val nights: List<Night?> = emptyList(),
) {
    private val start = first.atStartOfDay(zone).toEpochSecond()
    private val end = last.plusDays(1).atStartOfDay(zone).toEpochSecond()

    /** One for each bar, or null where there are no readings. */
    val heartRateRanges: List<HeartRateRange?> =
        stepBars.mapIndexed { i, bar ->
            val until = stepBars.getOrNull(i + 1)?.start?.toEpochSecond() ?: end
            val values = heartRate.between(bar.start.toEpochSecond(), until).map { it.value }.sorted()
            if (values.isEmpty()) null else HeartRateRange(bar.start, values.first(), values[values.size / 2], values.last())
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
        if (span.daysPerBar == null) {
            hours(first, zone)
        } else {
            days(first, last, span.daysPerBar).map { it.atStartOfDay(zone) }
        }
    val ends = starts.drop(1) + last.plusDays(1).atStartOfDay(zone)

    /** Adds up each bar, or averages it over the days that have anything. */
    fun bars(total: (from: Long, until: Long) -> Double): List<Pair<ZonedDateTime, Double>> =
        starts.zip(ends) { start, end ->
            if (span.daysPerBar == null || span.daysPerBar == 1L) return@zip start to total(start.toEpochSecond(), end.toEpochSecond())
            val daily =
                days(start.toLocalDate(), end.toLocalDate().minusDays(1))
                    .map { total(it.atStartOfDay(zone).toEpochSecond(), it.plusDays(1).atStartOfDay(zone).toEpochSecond()) }
                    .filter { it > 0 }
            start to if (daily.isEmpty()) 0.0 else daily.average()
        }
    val stepBars =
        bars {
            from,
            until,
            ->
            steps.between(from, until).sumOf { it.value }.toDouble()
        }.map { (start, count) -> Bar(start, count.roundToInt()) }
    val energy =
        active?.let { (unit, kcalByMinute) ->
            val sorted = TreeMap(kcalByMinute)
            val energyBars =
                bars { from, until -> sorted.subMap(from / 60, until / 60).values.sum() }
                    .map { (start, kcal) -> Bar(start, unit.fromKcal(kcal)) }
            EnergyBars(unit, energyBars)
        }
    val nights =
        days(first, last).map {
            val window = nightWindow(it, zone)
            nightIn(sleep.between(window.first, window.last + 1), window)
        }
    return History(span, first, last, zone, isLatest, heartRate, stepBars, energy, nights)
}

private fun days(
    first: LocalDate,
    last: LocalDate,
    step: Long = 1,
): List<LocalDate> = generateSequence(first) { it.plusDays(step) }.takeWhile { it <= last }.toList()

/** Has 23 or 25 entries when daylight saving changes. */
internal fun hours(
    date: LocalDate,
    zone: ZoneId,
): List<ZonedDateTime> = generateSequence(date.atStartOfDay(zone)) { it.plusHours(1) }.takeWhile { it.toLocalDate() == date }.toList()

/** Expects readings in order of time. Doesn't look at each one, because a year has hundreds of thousands. */
internal fun List<Reading>.between(
    from: Long,
    until: Long,
): List<Reading> {
    fun firstAt(time: Long) = binarySearch { if (it.at < time) -1 else 1 }.inv()
    return subList(firstAt(from), firstAt(until))
}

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
