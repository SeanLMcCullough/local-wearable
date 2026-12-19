package io.github.seanlmccullough.localwearable.ui.history

import io.github.seanlmccullough.localwearable.data.LONGEST_PAUSE
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.WornTime
import io.github.seanlmccullough.localwearable.energy.EnergyUnit
import io.github.seanlmccullough.localwearable.overview.Night
import io.github.seanlmccullough.localwearable.overview.SleepPattern
import io.github.seanlmccullough.localwearable.overview.SleepTimes
import io.github.seanlmccullough.localwearable.overview.WEEKEND
import io.github.seanlmccullough.localwearable.overview.nightIn
import io.github.seanlmccullough.localwearable.overview.nightWindow
import io.github.seanlmccullough.localwearable.overview.sleepPatternOf
import io.github.seanlmccullough.localwearable.overview.times
import io.github.seanlmccullough.localwearable.overview.typical
import java.time.DayOfWeek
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

/**
 * When one covers several days, [value] is a day's average. It is null if the ring wasn't worn, which
 * is different from 0.
 */
data class Bar(
    val start: ZonedDateTime,
    val value: Int?,
)

/** Energy above resting, in [unit]. */
data class EnergyBars(
    val unit: EnergyUnit,
    val bars: List<Bar>,
    /** The average day, or the total if there is only one. */
    val perDay: Int? = null,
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
    /** Null for a single day. */
    val sleepPattern: SleepPattern? = null,
    /** The average day, or the total if there is only one. Null if the ring wasn't worn. */
    val stepsPerDay: Int? = null,
    private val worn: WornTime = WornTime(emptyList()),
    /** The first reading there has ever been. Before it, there was no ring to wear. */
    private val ringSince: Long = 0,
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

    /** One for each bar: the night, or the middle of a week of them. */
    val sleepTimes: List<SleepTimes?> =
        nights
            .mapIndexed { i, night -> night?.times(first.plusDays(i.toLong()), zone) }
            .chunked(span.daysPerBar?.toInt() ?: 1) { typical(it.filterNotNull()) }

    val wornMinutes: Int = (worn.seconds(start, end) / 60).toInt()

    /** Parts of the chart where the ring wasn't worn, from 0 to 1. Leaves out what hasn't been synced yet. */
    val notWorn: List<ClosedFloatingPointRange<Float>> =
        worn.run {
            val knownUntil = if (isLatest) spans.lastOrNull()?.until ?: start else end
            val from = maxOf(start, ringSince)
            when {
                knownUntil <= from -> {
                    emptyList()
                }

                span == Span.DAY -> {
                    gaps(from, knownUntil).map { position(Instant.ofEpochSecond(it.from))..position(Instant.ofEpochSecond(it.until)) }
                }

                else -> {
                    val width = 1f / stepBars.size
                    stepBars.mapIndexedNotNull { i, bar ->
                        val isKnown =
                            bar.start.toEpochSecond() < knownUntil && (stepBars.getOrNull(i + 1)?.start?.toEpochSecond() ?: end) > from
                        if (bar.value == null && isKnown) i * width..(i + 1) * width else null
                    }
                }
            }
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
    ringSince: Long = 0,
    daysOff: Set<DayOfWeek> = WEEKEND,
): History {
    val first = last.minusDays(span.days - 1)
    val starts =
        if (span.daysPerBar == null) {
            hours(first, zone)
        } else {
            days(first, last, span.daysPerBar).map { it.atStartOfDay(zone) }
        }
    val ends = starts.drop(1) + last.plusDays(1).atStartOfDay(zone)

    val worn = WornTime.of(heartRate, steps)
    val stepTotals = totals(span, starts, ends, worn, isLatest) { from, until -> steps.between(from, until).sumOf { it.value }.toDouble() }
    val stepBars = starts.zip(stepTotals.bars) { start, count -> Bar(start, count?.roundToInt()) }
    val energy =
        active?.let { (unit, kcalByMinute) ->
            val sorted = TreeMap(kcalByMinute)
            val energyTotals =
                totals(span, starts, ends, worn, isLatest) { from, until -> sorted.subMap(from / 60, until / 60).values.sum() }
            val energyBars = starts.zip(energyTotals.bars) { start, kcal -> Bar(start, kcal?.let(unit::fromKcal)) }
            EnergyBars(unit, energyBars, energyTotals.perDay?.let(unit::fromKcal))
        }
    val nights =
        days(first, last).map {
            val window = nightWindow(it, zone)
            nightIn(sleep.between(window.first, window.last + 1), window)
        }
    return History(
        span,
        first,
        last,
        zone,
        isLatest,
        heartRate,
        stepBars,
        energy,
        nights,
        sleepPattern = if (span == Span.DAY) null else sleepPatternOf(first, nights, sleep, worn, zone, daysOff),
        stepsPerDay = stepTotals.perDay?.roundToInt(),
        worn = worn,
        ringSince = ringSince,
    )
}

/** Null where the ring wasn't worn. */
private class Totals(
    val bars: List<Double?>,
    val perDay: Double?,
)

/** Days worn for less than this, and today, would pull averages down. They only count if there is nothing better. */
private val FULL_DAY = Duration.ofHours(10).seconds

/** Adds [amount] up over each bar, or averages it over the bar's days if it covers several. */
private fun totals(
    span: Span,
    starts: List<ZonedDateTime>,
    ends: List<ZonedDateTime>,
    worn: WornTime,
    isLatest: Boolean,
    amount: (from: Long, until: Long) -> Double,
): Totals {
    if (span.daysPerBar == null) {
        val hours =
            starts.zip(ends) { start, end ->
                val (from, until) = start.toEpochSecond() to end.toEpochSecond()
                if (worn.seconds(from, until) > 0) amount(from, until) else null
            }
        return Totals(hours, perDay = hours.filterNotNull().takeIf { it.isNotEmpty() }?.sum())
    }

    class Day(
        val isFull: Boolean,
        val amount: Double,
    )

    fun average(days: List<Day?>): Double? {
        val known = days.filterNotNull()
        return known
            .filter { it.isFull }
            .ifEmpty { known }
            .takeIf { it.isNotEmpty() }
            ?.map { it.amount }
            ?.average()
    }
    val zone = starts.first().zone
    val last = ends.last().toLocalDate().minusDays(1)
    val days =
        days(starts.first().toLocalDate(), last).map {
            val from = it.atStartOfDay(zone).toEpochSecond()
            val until = it.plusDays(1).atStartOfDay(zone).toEpochSecond()
            val seconds = worn.seconds(from, until)
            // Today isn't over, so it can't be compared with whole days.
            val isFull = seconds >= FULL_DAY && !(isLatest && it == last)
            if (seconds > 0) Day(isFull, amount(from, until)) else null
        }
    return Totals(days.chunked(span.daysPerBar.toInt()).map(::average), average(days))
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
