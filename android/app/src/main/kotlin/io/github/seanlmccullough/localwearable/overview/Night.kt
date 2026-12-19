package io.github.seanlmccullough.localwearable.overview

import io.github.seanlmccullough.localwearable.data.Reading
import localwearable.protocol.SleepStage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class Stage {
    AWAKE,
    LIGHT,
    DEEP,

    /** A code we don't know. Counted as sleep, because the ring marks being awake with 0. */
    OTHER,
    ;

    companion object {
        fun of(code: Int): Stage =
            when (code) {
                SleepStage.Awake.code -> AWAKE
                SleepStage.Light.code -> LIGHT
                SleepStage.Deep.code -> DEEP
                else -> OTHER
            }
    }
}

/** A stretch in one stage. Times are UTC epoch seconds, and [until] is exclusive. */
data class StageRun(
    val stage: Stage,
    val from: Long,
    val until: Long,
)

/** One period of sleep, from falling asleep to waking up. */
data class Night(
    val runs: List<StageRun>,
) {
    val from: Long = runs.first().from
    val until: Long = runs.last().until

    fun minutes(stage: Stage): Int = runs.filter { it.stage == stage }.sumOf { (it.until - it.from) / 60 }.toInt()

    val minutesAsleep: Int = Stage.entries.filter { it != Stage.AWAKE }.sumOf(::minutes)
}

private const val MINUTE = 60L

/** Being up for longer than this makes it two sleeps. */
private const val LONGEST_INTERRUPTION = 60 * MINUTE

/** A night belongs to the day it ends on. Starting at 6 pm keeps afternoon naps with their own day. */
fun nightWindow(
    day: LocalDate,
    zone: ZoneId,
): LongRange {
    val from =
        day
            .minusDays(1)
            .atTime(18, 0)
            .atZone(zone)
            .toEpochSecond()
    val until = day.atTime(18, 0).atZone(zone).toEpochSecond()
    return from until until
}

/** The day whose [nightWindow] includes [at]. */
fun nightOf(
    at: Long,
    zone: ZoneId,
): LocalDate {
    val local = Instant.ofEpochSecond(at).atZone(zone)
    return if (local.hour < 18) local.toLocalDate() else local.toLocalDate().plusDays(1)
}

/** The longest sleep in [window], so a nap doesn't stretch the night. Null if there was none. */
fun nightIn(
    readings: List<Reading>,
    window: LongRange,
): Night? {
    val minutes = readings.filter { it.at in window }.sortedBy { it.at }.distinctBy { it.at }
    val sleeps = mutableListOf<MutableList<Reading>>()
    for (minute in minutes.filter { Stage.of(it.value) != Stage.AWAKE }) {
        val previous = sleeps.lastOrNull()?.last()
        if (previous == null || minute.at - previous.at > LONGEST_INTERRUPTION) sleeps += mutableListOf<Reading>()
        sleeps.last() += minute
    }
    val longest = sleeps.maxByOrNull { it.size } ?: return null
    return Night(runs(minutes.filter { it.at in longest.first().at..longest.last().at }))
}

private fun runs(minutes: List<Reading>): List<StageRun> {
    val runs = mutableListOf<StageRun>()

    fun add(
        stage: Stage,
        from: Long,
        until: Long,
    ) {
        val last = runs.lastOrNull()
        if (last?.stage == stage) runs[runs.lastIndex] = last.copy(until = until) else runs += StageRun(stage, from, until)
    }
    for (minute in minutes) {
        val end = runs.lastOrNull()?.until ?: minute.at
        // The ring leaves out quarter hours when the wearer was up.
        if (minute.at > end) add(Stage.AWAKE, end, minute.at)
        add(Stage.of(minute.value), minute.at, minute.at + MINUTE)
    }
    return runs
}
