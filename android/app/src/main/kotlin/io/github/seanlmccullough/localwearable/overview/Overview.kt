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
    /** Whether it is well outside how much this normally varies for the wearer. */
    val isUnusual: Boolean = false,
) {
    val comparison: Comparison? =
        usual?.let {
            val tolerance = tolerance(topic, it)
            when {
                abs(value - it) <= tolerance -> Comparison.SAME
                value > it -> Comparison.MORE
                else -> Comparison.LESS
            }
        }
}

/** Differences up to this are called the same. */
private fun tolerance(
    topic: Topic,
    usual: Int,
): Int =
    when (topic) {
        Topic.SLEEP -> 30
        Topic.NIGHT_HEART_RATE -> 3
        Topic.STEPS -> maxOf(500, usual / 5)
    }

const val DAYS_COMPARED = 28L
private const val FEWEST_DAYS = 3

/** How much something varies takes longer to learn than what is usual. */
private const val FEWEST_DAYS_FOR_SPREAD = 14
private const val HOUR = 3600L
private const val FEWEST_NIGHT_READINGS = 12

/** The ring has been seen reporting sleep up to 45 minutes late, so a night is summed up after that. */
internal const val SETTLES_AFTER = 60 * 60L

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
    ): Insight? {
        val value = measure(today) ?: return null
        val others = earlier.mapNotNull(measure)
        val usual = usual(others) ?: return Insight(topic, value, usual = null)
        return Insight(topic, value, usual, isUnusual(topic, value, usual, others))
    }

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

/**
 * Uses the middle distance from [usual], which one odd night can't shift. Multiplied by 1.48 it matches a
 * standard deviation, so about 1 in 80 ordinary nights would still be flagged.
 */
private fun isUnusual(
    topic: Topic,
    value: Int,
    usual: Int,
    others: List<Int>,
): Boolean {
    // Walking more or less is a choice, and the comparison already says so.
    if (topic == Topic.STEPS || others.size < FEWEST_DAYS_FOR_SPREAD) return false
    val spread = 1.48 * middle(others.map { abs(it - usual) })
    return abs(value - usual) > maxOf(2.5 * spread, 2.0 * tolerance(topic, usual))
}

internal fun middle(values: List<Int>): Int {
    val sorted = values.sorted()
    return ((sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2.0).roundToInt()
}
