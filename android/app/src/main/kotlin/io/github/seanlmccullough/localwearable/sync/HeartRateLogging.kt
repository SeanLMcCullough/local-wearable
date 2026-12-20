package io.github.seanlmccullough.localwearable.sync

import java.time.Duration
import java.time.Instant
import java.time.LocalTime

/**
 * Minutes between background heart rate readings that people can choose. The ring only starts them on
 * even minutes. Slower than 10 looks like not wearing the ring.
 */
val HEART_RATE_CHOICES = 2..10 step 2

/** Readings this close together are stored as one run. */
private const val CONTINUOUS = 2

/** The shortest pause between separate readings that stays clear of [MOST_RUNS] all day. */
const val RECOMMENDED_HEART_RATE = 6

/** A ring can't send more separate runs of readings than this for one day. See docs/protocol.md. */
private const val MOST_RUNS = 255
private const val DAY_MINUTES = 24 * 60
private val LONGEST_WORN_GAP = Duration.ofMinutes(15)
private const val FEWEST_GAPS = 12
private const val TOLERANCE_MINUTES = 0.6

/** About when a ring worn since midnight runs out of what it can send. Null if it lasts all day. */
fun heartRateEnds(everyMinutes: Int): LocalTime? =
    if (everyMinutes <= CONTINUOUS || DAY_MINUTES / everyMinutes <= MOST_RUNS) {
        null
    } else {
        LocalTime.MIDNIGHT.plusMinutes(MOST_RUNS * everyMinutes.toLong())
    }

/**
 * Whether readings clearly come at another pace than [everyMinutes], for example because another app
 * changed it. Expects [starts] in order, and only from after the ring was last set.
 */
internal fun isOffPace(
    starts: List<Instant>,
    everyMinutes: Int,
): Boolean {
    // Longer gaps are when the ring was off.
    val gaps = starts.zipWithNext { a, b -> Duration.between(a, b) }.filter { it <= LONGEST_WORN_GAP }
    if (gaps.size < FEWEST_GAPS) return false
    return kotlin.math.abs(gaps.map { it.seconds / 60.0 }.average() - everyMinutes) > TOLERANCE_MINUTES
}
