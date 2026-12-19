package io.github.seanlmccullough.localwearable.overview

import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.WornTime
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Topic {
    /** Minutes asleep last night. */
    SLEEP,

    /** Typical beats per minute between midnight and 6 am. */
    NIGHT_HEART_RATE,

    /** Steps so far today, against other days at the same time. */
    STEPS,
}

enum class Comparison {
    LESS,
    SAME,
    MORE,
}

/** One fact for the top of Today. */
data class Insight(
    val topic: Topic,
    val value: Int,
    /** The middle value of earlier days. Null until there are enough of them. */
    val usual: Int?,
) {
    val comparison: Comparison? =
        usual?.let {
            val tolerance =
                when (topic) {
                    Topic.SLEEP -> 30
                    Topic.NIGHT_HEART_RATE -> 3
                    Topic.STEPS -> maxOf(500, it / 5)
                }
            when {
                abs(value - it) <= tolerance -> Comparison.SAME
                value > it -> Comparison.MORE
                else -> Comparison.LESS
            }
        }
}

const val DAYS_COMPARED = 14L
private const val FEWEST_DAYS = 3
private const val HOUR = 3600L
private const val FEWEST_NIGHT_READINGS = 12

/** The ring has been seen reporting sleep up to 45 minutes late, so a night is summed up after that. */
private const val SETTLES_AFTER = 60 * 60L

/** Looks at readings from today and the [DAYS_COMPARED] days before it. */
fun overviewOf(
    now: Instant,
    zone: ZoneId,
    heartRate: List<Reading>,
    steps: List<Reading>,
    sleep: List<Reading>,
): List<Insight> {
    val local = now.atZone(zone)
    val today = local.toLocalDate()
    val worn = WornTime.of(heartRate, steps)
    val earlier = (1..DAYS_COMPARED).map { today.minusDays(it) }

    fun insight(
        topic: Topic,
        measure: (LocalDate) -> Int?,
    ): Insight? = measure(today)?.let { Insight(topic, it, usual(earlier.mapNotNull(measure))) }

    val slept =
        insight(Topic.SLEEP) { day ->
            nightIn(sleep, nightWindow(day, zone))?.takeIf { now.epochSecond - it.until >= SETTLES_AFTER }?.minutesAsleep
        }
    val atNight =
        insight(Topic.NIGHT_HEART_RATE) { day ->
            val from = day.atStartOfDay(zone).toEpochSecond()
            val until = day.atTime(6, 0).atZone(zone).toEpochSecond()
            heartRate
                .filter { it.at in from until until }
                .map { it.value }
                .takeIf { it.size >= FEWEST_NIGHT_READINGS && now.epochSecond >= until }
                ?.let(::middle)
        }
    val walked =
        insight(Topic.STEPS) { day ->
            val from = day.atStartOfDay(zone).toEpochSecond()
            val sameTime = day.atTime(local.toLocalTime()).atZone(zone).toEpochSecond()
            // A day when the ring was off for much longer than today would make today look better than it is.
            val enough = maxOf(HOUR, worn.seconds(today.atStartOfDay(zone).toEpochSecond(), now.epochSecond) * 6 / 10)
            if (worn.seconds(from, sameTime) >= enough) steps.filter { it.at in from..sameTime }.sumOf { it.value } else null
        }
    // Steps already have their own card, so they only appear here as a comparison.
    return listOfNotNull(slept, atNight, walked?.takeIf { it.usual != null })
}

private fun usual(values: List<Int>): Int? = values.takeIf { it.size >= FEWEST_DAYS }?.let(::middle)

private fun middle(values: List<Int>): Int {
    val sorted = values.sorted()
    return ((sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2.0).roundToInt()
}
