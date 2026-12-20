package io.github.seanlmccullough.localwearable.recording

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.TimeSpan
import io.github.seanlmccullough.localwearable.energy.Profile

/** Stored by name. */
enum class Activity {
    WALK,
    RUN,
    RIDE,
    WEIGHTS,
    OTHER,
    ;

    companion object {
        fun of(name: String?): Activity = entries.find { it.name == name } ?: OTHER
    }
}

/** How hard the heart is working, as a share of its estimated maximum. */
enum class Effort(
    val fromPercent: Int,
) {
    RESTING(0),
    LIGHT(50),
    MODERATE(60),
    BRISK(70),
    HARD(80),
    MAXIMUM(90),
    ;

    companion object {
        /** The maximum comes from age alone (Tanaka et al., 2001), and can be off by 10 bpm or more. */
        fun of(
            bpm: Int,
            maximum: Int,
        ): Effort = entries.last { bpm * 100 >= it.fromPercent * maximum }
    }
}

fun Profile.maximumHeartRate(year: Int): Int = (208 - 0.7 * (year - birthYear)).toInt()

data class ExerciseReport(
    val span: TimeSpan,
    /** Percent of minutes with at least one heart rate. */
    val complete: Int,
    val gaps: List<TimeSpan>,
    /** What the ring logged by itself during [gaps], every few minutes. Not used in the summary. */
    val ringHeartRate: List<Sample>,
    /** The middle of every ten seconds, to draw. */
    val heartRate: List<Sample>,
    /** Null without any heart rate. */
    val average: Int?,
    /** The highest level held for about ten seconds, because single readings can be well off. */
    val highest: Int?,
    /** Seconds at each level. Null without a profile. */
    val efforts: Map<Effort, Int>?,
)

private const val TEN_SECONDS = 10L

/** @param maximum the person's estimated maximum heart rate, or null without a profile */
fun exerciseReport(
    recording: Recording,
    minutes: List<RecordingMinute>,
    maximum: Int?,
    ringLog: List<Sample> = emptyList(),
): ExerciseReport {
    val samples = minutes.samples(Metric.HEART_RATE)
    val heartRate = summarised(samples, TEN_SECONDS)
    val span = TimeSpan(recording.startedAt, maxOf(recording.endedAt ?: recording.plannedUntil, recording.startedAt + 1))
    val efforts =
        maximum?.let {
            val counts = heartRate.groupingBy { sample -> Effort.of(sample.value, it) }.eachCount()
            Effort.entries.associateWith { effort -> (counts[effort] ?: 0) * TEN_SECONDS.toInt() }
        }
    val gaps = gaps(samples.map { it.at }, span.from, span.until, shortest = 30)
    val expected = ((span.until - 1) / 60 - span.from / 60 + 1).toInt()
    return ExerciseReport(
        span = span,
        complete = (samples.map { it.at / 60 }.distinct().size * 100 / expected).coerceAtMost(100),
        gaps = gaps,
        ringHeartRate = ringLog.within(gaps),
        heartRate = heartRate,
        average = heartRate.takeIf { it.isNotEmpty() }?.let { some -> some.sumOf { it.value } / some.size },
        highest = heartRate.maxOfOrNull { it.value },
        efforts = efforts,
    )
}
