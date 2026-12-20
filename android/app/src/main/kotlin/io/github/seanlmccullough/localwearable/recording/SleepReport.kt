package io.github.seanlmccullough.localwearable.recording

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.TimeSpan

/** How long blood oxygen spent in each range. Plain ranges, because it isn't ours to call one normal. */
data class OxygenShares(
    val from95: Float,
    val from90: Float,
    val below90: Float,
)

data class OxygenSummary(
    val count: Int,
    val typical: Int,
    val lowest: Int,
    /** The lowest level that two readings in a row agree on. Null with fewer than two. */
    val lowestTwice: Int?,
    val shares: OxygenShares,
)

data class HeartRateSummary(
    val typical: Int,
    /** The lowest level held for about five minutes. */
    val lowest: Int,
    /** Times it climbed quickly and stayed up for a while. */
    val rises: Int,
    /** Percent of readings about twice as high as those around them, which are probably beats counted twice. */
    val doubtful: Int,
)

/** What a detailed sleep recording shows. Describes the readings, and never what they might mean. */
data class SleepReport(
    /** Percent of minutes with at least one heart rate. */
    val complete: Int,
    /** The longest stretch without any heart rate, in minutes. */
    val longestGap: Int,
    val gaps: List<TimeSpan>,
    /** What the ring logged by itself during [gaps], every few minutes. Not used in the summary. */
    val ringHeartRate: List<Sample>,
    /** One for each minute, to draw. */
    val heartRateByMinute: List<Sample>,
    /** Those of [heartRateByMinute] about twice as high as the minutes around them. */
    val doubtfulMinutes: Set<Long>,
    val oxygen: List<Sample>,
    val heartRateSummary: HeartRateSummary?,
    val oxygenSummary: OxygenSummary?,
)

private const val MINUTE = 60L

fun sleepReport(
    recording: Recording,
    minutes: List<RecordingMinute>,
    ringLog: List<Sample> = emptyList(),
): SleepReport {
    val heartRate = minutes.samples(Metric.HEART_RATE)
    val oxygen = minutes.samples(Metric.BLOOD_OXYGEN)
    val from = recording.startedAt
    val until = maxOf(recording.endedAt ?: recording.plannedUntil, from + MINUTE)
    val byMinute = summarised(heartRate, MINUTE)
    val gaps = gaps(heartRate.map { it.at }, from, until)
    val expected = ((until - 1) / MINUTE - from / MINUTE + 1).toInt()
    return SleepReport(
        complete = (byMinute.size * 100 / expected).coerceAtMost(100),
        longestGap = gaps.maxOfOrNull { ((it.until - it.from) / MINUTE).toInt() } ?: 0,
        gaps = gaps,
        ringHeartRate = ringLog.within(gaps),
        heartRateByMinute = byMinute,
        doubtfulMinutes = doubtful(byMinute),
        oxygen = oxygen,
        heartRateSummary = heartRateSummary(heartRate, byMinute),
        oxygenSummary = oxygenSummary(oxygen),
    )
}

/** A blood oxygen reading pauses heart rate for up to 45 seconds, so only longer silences are gaps. */
private const val SHORTEST_GAP = 90L

/** The ring keeps logging without the phone, so this is what can still be known about the gaps. */
internal fun List<Sample>.within(gaps: List<TimeSpan>): List<Sample> =
    filter { sample -> gaps.any { it.from < sample.at && sample.at < it.until } }

/** Silences longer than [shortest] seconds. */
internal fun gaps(
    times: List<Long>,
    from: Long,
    until: Long,
    shortest: Long = SHORTEST_GAP,
): List<TimeSpan> = (listOf(from) + times + until).zipWithNext(::TimeSpan).filter { it.until - it.from > shortest }

private fun oxygenSummary(oxygen: List<Sample>): OxygenSummary? {
    if (oxygen.isEmpty()) return null
    val values = oxygen.map { it.value }

    fun share(range: IntRange) = values.count { it in range }.toFloat() / values.size
    return OxygenSummary(
        count = values.size,
        typical = middle(values),
        lowest = values.min(),
        lowestTwice = values.zipWithNext(::maxOf).minOrNull(),
        shares = OxygenShares(from95 = share(95..100), from90 = share(90..94), below90 = share(1..89)),
    )
}

private fun heartRateSummary(
    samples: List<Sample>,
    byMinute: List<Sample>,
): HeartRateSummary? {
    if (samples.isEmpty()) return null
    val fiveMinutes =
        byMinute
            .windowed(5)
            .filter { it.last().at - it.first().at == 4 * MINUTE }
            .map { some -> middle(some.map { it.value }) }
    val (rises, doubtful) = changes(samples)
    return HeartRateSummary(
        typical = middle(byMinute.map { it.value }),
        lowest = fiveMinutes.minOrNull() ?: byMinute.minOf { it.value },
        rises = rises,
        doubtful = doubtful,
    )
}

private val DOUBLE = 1.8f..2.2f

private fun doubtful(byMinute: List<Sample>): Set<Long> =
    byMinute.indices
        .filter { i ->
            val around = byMinute.subList((i - 5).coerceAtLeast(0), (i + 6).coerceAtMost(byMinute.size)).map { it.value }
            byMinute[i].value.toFloat() / middle(around) in DOUBLE
        }.mapTo(mutableSetOf()) { byMinute[it].at }

/** How far above the last two minutes heart rate has to go, and for how many seconds, to count as a rise. */
private const val RISE = 12
private const val RISE_LASTS = 10

/** Compares each second with the two minutes before it. Returns the number of rises, and percent doubtful. */
private fun changes(samples: List<Sample>): Pair<Int, Int> {
    val before = RollingMiddle()
    var first = 0
    var rises = 0
    var doubtful = 0
    var above = 0
    var isUp = false
    samples.forEachIndexed { i, sample ->
        while (samples[first].at < sample.at - 2 * MINUTE) before.remove(samples[first++].value)
        val usual = if (i - first >= 30) before.value() else null
        before.add(sample.value)
        if (usual == null) return@forEachIndexed
        val ratio = sample.value.toFloat() / usual
        when {
            ratio in DOUBLE -> {
                doubtful++
            }

            sample.value >= usual + RISE -> {
                above++
                if (above == RISE_LASTS && !isUp) {
                    rises++
                    isUp = true
                }
            }

            else -> {
                above = 0
                if (sample.value < usual + RISE / 2) isUp = false
            }
        }
    }
    return rises to doubtful * 100 / samples.size
}

/** The middle of a changing set of heart rates, quick enough to ask for at every second of a night. */
private class RollingMiddle {
    private val counts = IntArray(256)
    private var size = 0

    fun add(value: Int) {
        counts[value]++
        size++
    }

    fun remove(value: Int) {
        counts[value]--
        size--
    }

    fun value(): Int {
        var seen = 0
        return counts.indices.first {
            seen += counts[it]
            seen * 2 >= size
        }
    }
}

private fun middle(values: List<Int>): Int = values.sorted()[values.size / 2]
