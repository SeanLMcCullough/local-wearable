package io.github.seanlmccullough.localwearable.overview

import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.WornTime
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Falling asleep and waking up, in minutes on the clock from the midnight that starts the day the night
 * belongs to. Before midnight is negative.
 */
data class SleepTimes(
    val from: Int,
    val until: Int,
) {
    val middle: Int = (from + until) / 2
}

fun Night.times(
    day: LocalDate,
    zone: ZoneId,
): SleepTimes {
    fun minutes(at: Long) =
        Duration.between(day.atStartOfDay(), LocalDateTime.ofInstant(Instant.ofEpochSecond(at), zone)).toMinutes().toInt()
    return SleepTimes(minutes(from), minutes(until))
}

/** The middle time of falling asleep and of waking up. Null without any nights. */
fun typical(nights: List<SleepTimes>): SleepTimes? =
    nights.takeIf { it.isNotEmpty() }?.let { SleepTimes(middle(it.map(SleepTimes::from)), middle(it.map(SleepTimes::until))) }

/** When someone sleeps, rather than how long. Each part is null until there is enough to go by. */
data class SleepPattern(
    val usual: SleepTimes? = null,
    /**
     * The sleep regularity index: how often the wearer is asleep, or awake, at both of two times 24 hours
     * apart. 100 is the same every day, and 0 is no better than chance.
     */
    val regularity: Int? = null,
    /** Minutes that sleep moves on days off, often called social jetlag. Negative is earlier. */
    val laterOnDaysOff: Int? = null,
)

private const val FEWEST_NIGHTS = 3
private const val FEWEST_NIGHTS_OFF = 2
private const val FEWEST_PAIRS = 5
private const val DAY_MINUTES = 24 * 60

/** Two days are only compared if the ring was worn at the same times for at least this many minutes. */
private const val FEWEST_SHARED_MINUTES = 12 * 60

/** The ring has been seen taking up to 3 hours to report that the wearer fell asleep. */
private const val CERTAIN_AFTER = 3 * 60

/**
 * @param nights one for each day from [first], or null for days without sleep
 * @param sleep in order of time, as is [worn]
 * @param daysOff days that don't start with work. A night counts by the day it ends on.
 */
fun sleepPatternOf(
    first: LocalDate,
    nights: List<Night?>,
    sleep: List<Reading>,
    worn: WornTime,
    zone: ZoneId,
    daysOff: Set<DayOfWeek>,
): SleepPattern {
    val times = nights.mapIndexedNotNull { i, night -> first.plusDays(i.toLong()).let { day -> night?.let { day to it.times(day, zone) } } }
    val (off, other) = times.partition { (day, _) -> day.dayOfWeek in daysOff }
    val later =
        if (off.size >= FEWEST_NIGHTS_OFF && other.size >= FEWEST_NIGHTS) {
            middle(off.map { it.second.middle }) - middle(other.map { it.second.middle })
        } else {
            null
        }
    return SleepPattern(
        usual = typical(times.map { it.second }).takeIf { times.size >= FEWEST_NIGHTS },
        regularity = regularity(first, nights.size, sleep, worn, zone),
        laterOnDaysOff = later,
    )
}

private enum class State { ASLEEP, AWAKE }

private fun regularity(
    first: LocalDate,
    days: Int,
    sleep: List<Reading>,
    worn: WornTime,
    zone: ZoneId,
): Int? {
    val start = first.atStartOfDay(zone).toEpochSecond() / 60
    val end = first.plusDays(days.toLong()).atStartOfDay(zone).toEpochSecond() / 60
    val states = arrayOfNulls<State>((end - start).toInt())
    val certainUntil = (worn.spans.lastOrNull() ?: return null).until / 60 - CERTAIN_AFTER
    for (span in worn.spans) {
        for (minute in maxOf(span.from / 60, start) until minOf(span.until / 60, certainUntil, end)) {
            states[(minute - start).toInt()] = State.AWAKE
        }
    }
    for (reading in sleep) {
        val minute = reading.at / 60
        if (minute in start until end && Stage.of(reading.value) != Stage.AWAKE) states[(minute - start).toInt()] = State.ASLEEP
    }
    // Compared by the clock, so a daylight saving change doesn't look like a change of habit.
    val clocks =
        (0 until days).map { day ->
            val date = first.plusDays(day.toLong())
            val hours = IntArray(24) { (date.atTime(it, 0).atZone(zone).toEpochSecond() / 60 - start).toInt() }
            Array(DAY_MINUTES) { states.getOrNull(hours[it / 60] + it % 60) }
        }
    var pairs = 0
    var shared = 0
    var same = 0
    for ((day, next) in clocks.zipWithNext()) {
        val known = (0 until DAY_MINUTES).filter { day[it] != null && next[it] != null }
        if (known.size < FEWEST_SHARED_MINUTES) continue
        pairs++
        shared += known.size
        same += known.count { day[it] == next[it] }
    }
    if (pairs < FEWEST_PAIRS) return null
    return (200.0 * same / shared - 100).roundToInt().coerceAtLeast(0)
}
