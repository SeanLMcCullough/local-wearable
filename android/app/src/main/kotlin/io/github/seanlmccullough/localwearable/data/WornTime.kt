package io.github.seanlmccullough.localwearable.data

import java.time.Duration

/** The ring reads heart rate at least every 10 minutes or so while worn, so a longer pause means it was off. */
val LONGEST_PAUSE: Duration = Duration.ofMinutes(15)

/** How long one reading vouches for. */
private val READING_COVERS = Duration.ofMinutes(5).seconds

/** A stretch of time in UTC epoch seconds. [until] is exclusive. */
data class TimeSpan(
    val from: Long,
    val until: Long,
)

/**
 * When the ring was on a finger. The ring doesn't say, so this comes from when it took readings.
 * Without it, a day in a drawer looks like a day without a single step.
 */
class WornTime(
    /** In order, and not touching. */
    val spans: List<TimeSpan>,
) {
    fun seconds(
        from: Long,
        until: Long,
    ): Long = spans.sumOf { (minOf(it.until, until) - maxOf(it.from, from)).coerceAtLeast(0) }

    /** Pauses longer than [LONGEST_PAUSE] between [from] and [until]. */
    fun gaps(
        from: Long,
        until: Long,
    ): List<TimeSpan> {
        val edges = spans.filter { it.until > from && it.from < until }
        val starts = listOf(from) + edges.map { it.until }
        val ends = edges.map { it.from } + until
        return starts.zip(ends, ::TimeSpan).filter { it.until - it.from > LONGEST_PAUSE.seconds }
    }

    companion object {
        /** Both lists must be in time order. Steps count too, because they can't happen on a table. */
        fun of(
            heartRate: List<Reading>,
            steps: List<Reading>,
        ): WornTime {
            val spans = mutableListOf<TimeSpan>()
            for (at in merged(heartRate, steps)) {
                val last = spans.lastOrNull()
                if (last != null && at - (last.until - READING_COVERS) <= LONGEST_PAUSE.seconds) {
                    spans[spans.lastIndex] = last.copy(until = at + READING_COVERS)
                } else {
                    spans += TimeSpan(at, at + READING_COVERS)
                }
            }
            return WornTime(spans)
        }

        private fun merged(
            a: List<Reading>,
            b: List<Reading>,
        ): Sequence<Long> =
            sequence {
                var i = 0
                var j = 0
                while (i < a.size || j < b.size) {
                    val fromA = j == b.size || (i < a.size && a[i].at <= b[j].at)
                    yield(if (fromA) a[i++].at else b[j++].at)
                }
            }
    }
}
