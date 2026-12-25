package io.github.seanlmccullough.localwearable.insights

import io.github.seanlmccullough.localwearable.data.CheckIn
import io.github.seanlmccullough.localwearable.energy.Sex
import java.time.Instant
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** Someone's usual value and how much it varies, partly published values while [ownWeight] is under 1. */
data class Usual(
    val value: Double,
    val spread: Double,
    /** How much of [value] is the person's own, from 0 to 1. */
    val ownWeight: Double,
)

/** Dial bands, lowest first. */
enum class Band {
    PAY_ATTENTION,
    FAIR,
    GOOD,
    OPTIMAL,
    ;

    companion object {
        fun of(score: Int): Band = entries[Tuning.BAND_EDGES.count { score >= it }]
    }
}

enum class Part {
    OVERNIGHT_HEART_RATE,
    SLEEP,
    ACTIVITY_BALANCE,
    REGULARITY,
    TIME_ASLEEP,
    TIMING,
    UNBROKEN,
    DEEP,
    STEPS,
    ACTIVE_MINUTES,
    STILL_HOURS,
}

/** One input to a score, with what it was compared with, so the detail page can show it. */
data class Contributor(
    val part: Part,
    val weight: Int,
    val score: Int,
    val value: Double?,
    val usual: Usual?,
)

data class Score(
    val value: Int,
    val contributors: List<Contributor>,
    /** Points added, or taken off, to match how the wearer has said they feel. */
    val adjustment: Int = 0,
) {
    val band: Band get() = Band.of(value)
}

enum class ResilienceLevel { LIMITED, ADEQUATE, SOLID, STRONG, EXCEPTIONAL }

enum class NoteKind { RAISED_HEART_RATE, HEART_RATE_SPIKE, LOW_OXYGEN, SHORT_NIGHT }

/** Something unusual for the person. [value] and [usual] are in the kind's own unit. */
data class Note(
    val kind: NoteKind,
    val day: LocalDate,
    val value: Double,
    val usual: Double?,
)

/** Everything the insights show for one morning. */
data class DayInsights(
    val day: LocalDate,
    val readiness: Score?,
    val sleep: Score?,
    /** For the day before [day], the last whole one. */
    val activity: Score?,
    val resilience: ResilienceLevel?,
    val notes: List<Note>,
    /** True while published values still shape the usual ranges. */
    val isLearning: Boolean,
    val ownNights: Int,
    /** Whether the published values came from the person's own age and sex. */
    val hasProfile: Boolean,
    val hasCheckedIn: Boolean = false,
    /** How many check-ins Readiness learnt from. */
    val checkIns: Int = 0,
    /** Recent check-ins often disagreed with Readiness, so asking again would help. */
    val seemsOff: Boolean = false,
)

/**
 * Works out the scores. Each input is compared with the person's usual range, which starts from published
 * values ([Population]) and becomes their own over [Tuning.LEARNING_LEAST] to [Tuning.LEARNING_MOST] nights.
 */
class Insights(
    private val readings: Readings,
    private val sex: Sex?,
    private val age: Int?,
    /** By local day, as days since 1970. */
    private val checkIns: Map<Long, CheckIn> = emptyMap(),
) {
    private val nights = mutableMapOf<LocalDate, NightFigures?>()
    private val days = mutableMapOf<LocalDate, DayFigures?>()

    private fun night(
        day: LocalDate,
        now: Instant,
    ) = nights.getOrPut(day) { readings.night(day, now) }

    private fun dayOf(
        day: LocalDate,
        now: Instant,
    ) = days.getOrPut(day) { readings.day(day, now) }

    fun on(
        day: LocalDate,
        now: Instant,
    ): DayInsights {
        val learning = learning(day, now)
        val calibration = calibration(day, now)
        val readinessToday = readiness(day, now, learning)?.let { calibration.apply(it) }
        val history =
            (0 until Tuning.Resilience.DAYS).mapNotNull { back ->
                if (back == 0) readinessToday else readiness(day.minusDays(back.toLong()), now, learning(day.minusDays(back.toLong()), now))
            }
        val resilience =
            history.takeIf { it.size >= Tuning.Resilience.FEWEST_DAYS }?.let { scores ->
                val average = scores.map { it.value }.average()
                ResilienceLevel.entries[Tuning.Resilience.LEVEL_EDGES.count { average >= it }]
            }
        return DayInsights(
            day = day,
            readiness = readinessToday,
            sleep = sleep(day, now, learning),
            activity = activity(day.minusDays(1), now, learning(day.minusDays(1), now)),
            resilience = resilience,
            notes = notes(day, now),
            isLearning = learning.isLearning,
            ownNights = learning.ownNights,
            hasProfile = sex != null && age != null,
            hasCheckedIn = day.toEpochDay() in checkIns,
            checkIns = calibration.count,
            seemsOff = calibration.seemsOff,
        )
    }

    private class Calibration(
        val count: Int,
        val points: Int,
        val seemsOff: Boolean,
    ) {
        fun apply(score: Score): Score =
            if (points == 0) score else score.copy(value = (score.value + points).coerceIn(0, 100), adjustment = points)
    }

    /**
     * How far Readiness has been from the wearer's own answer to "How well could you handle a demanding day?"
     * over check-ins before [day]. Compared with the score before any adjustment, so it doesn't chase itself.
     */
    private fun calibration(
        day: LocalDate,
        now: Instant,
    ): Calibration {
        val first = day.minusDays(Tuning.USUAL_DAYS.toLong()).toEpochDay()
        val gaps =
            checkIns.values
                .filter { it.day in first until day.toEpochDay() }
                .sortedBy { it.day }
                .mapNotNull { checkIn ->
                    val date = LocalDate.ofEpochDay(checkIn.day)
                    readiness(date, now, learning(date, now))?.let { (checkIn.capable - 1) * 25.0 - it.value }
                }
        val n = gaps.size
        val recent = gaps.takeLast(Tuning.CheckIns.RECENT)
        val seemsOff = recent.count { abs(it) >= Tuning.CheckIns.OFF_BY } >= Tuning.CheckIns.OFF_OF
        if (n < Tuning.CheckIns.ADJUST_AFTER) return Calibration(n, 0, seemsOff)
        val strength = minOf(1.0, n.toDouble() / Tuning.CheckIns.FULL_AFTER)
        val points = (median(gaps) * Tuning.CheckIns.SHARE * strength).roundToInt()
        return Calibration(n, points.coerceIn(-Tuning.CheckIns.MOST_POINTS, Tuning.CheckIns.MOST_POINTS), seemsOff)
    }

    private data class Learning(
        val isLearning: Boolean,
        val ownNights: Int,
    )

    /** The person's own nights before [day], and whether their usual overnight heart rate has settled. */
    private fun learning(
        day: LocalDate,
        now: Instant,
    ): Learning {
        val own = earlier(day) { night(it, now)?.overnightHeartRate }
        val n = own.size
        if (n < Tuning.LEARNING_LEAST) return Learning(true, n)
        if (n >= Tuning.LEARNING_MOST) return Learning(false, n)
        val before = earlier(day.minusDays(Tuning.SETTLE_DAYS.toLong())) { night(it, now)?.overnightHeartRate }
        val settled = before.isNotEmpty() && abs(median(own) - median(before)) < Tuning.SETTLED_BPM
        return Learning(!settled, n)
    }

    /** Values from the [Tuning.USUAL_DAYS] days before [day], newest first. */
    private fun earlier(
        day: LocalDate,
        value: (LocalDate) -> Double?,
    ): List<Double> = (1..Tuning.USUAL_DAYS).mapNotNull { value(day.minusDays(it.toLong())) }

    private fun usual(
        own: List<Double>,
        typical: Typical,
        learning: Learning,
        blendDays: Int = Tuning.BLEND_DAYS,
        leastSpread: Double,
    ): Usual {
        val n = own.size
        val weight =
            when {
                n < Tuning.FEWEST_OWN_DAYS -> 0.0
                !learning.isLearning -> 1.0
                else -> n.toDouble() / (n + blendDays)
            }
        val ownMiddle = if (n > 0) median(own) else typical.usual
        val ownSpread = if (n >= Tuning.FEWEST_OWN_DAYS) 1.48 * median(own.map { abs(it - ownMiddle) }) else typical.spread
        return Usual(
            value = weight * ownMiddle + (1 - weight) * typical.usual,
            spread = maxOf(weight * ownSpread + (1 - weight) * typical.spread, leastSpread),
            ownWeight = weight,
        )
    }

    private fun readiness(
        day: LocalDate,
        now: Instant,
        learning: Learning,
    ): Score? {
        val tonight = night(day, now) ?: return null
        val heartRate =
            tonight.overnightHeartRate?.let { value ->
                val usual =
                    usual(
                        earlier(day) { night(it, now)?.overnightHeartRate },
                        Population.overnightHeartRate(sex, age),
                        learning,
                        leastSpread = 1.5,
                    )
                Contributor(Part.OVERNIGHT_HEART_RATE, Tuning.Readiness.OVERNIGHT_HEART_RATE, worseIfHigher(value, usual), value, usual)
            }
        val sleep = sleep(day, now, learning)?.let { Contributor(Part.SLEEP, Tuning.Readiness.SLEEP, it.value, it.value.toDouble(), null) }
        val balance =
            dayOf(day.minusDays(1), now)?.let { yesterday ->
                val usual = stepsUsual(day.minusDays(1), now, learning)
                val outside = (abs(yesterday.steps - usual.value) / usual.spread - Tuning.Readiness.BALANCED_SPREADS).coerceAtLeast(0.0)
                Contributor(Part.ACTIVITY_BALANCE, Tuning.Readiness.ACTIVITY_BALANCE, points(outside), yesterday.steps.toDouble(), usual)
            }
        val regularity = tonight.regularity?.let { Contributor(Part.REGULARITY, Tuning.Readiness.REGULARITY, it, it.toDouble(), null) }
        return combine(listOfNotNull(heartRate, sleep, balance, regularity))
    }

    private fun sleep(
        day: LocalDate,
        now: Instant,
        learning: Learning,
    ): Score? {
        val tonight = night(day, now) ?: return null
        val asleepUsual =
            usual(
                earlier(day) { night(it, now)?.minutesAsleep?.toDouble() },
                Population.minutesAsleep(sex, age),
                learning,
                leastSpread = 20.0,
            )
        val shortBy = (Tuning.Sleep.ENOUGH_MINUTES - tonight.minutesAsleep).coerceAtLeast(0)
        val asleep =
            minOf(
                worseIfLower(tonight.minutesAsleep.toDouble(), asleepUsual),
                (100 - shortBy * Tuning.Sleep.POINTS_PER_SHORT_MINUTE).roundToInt().coerceIn(0, 100),
            )
        // Sleeping later than most people isn't worse, so timing is only against the person's own usual.
        val timing =
            earlier(day) { night(it, now)?.middle?.toDouble() }.takeIf { it.size >= Tuning.FEWEST_OWN_DAYS }?.let {
                val usual =
                    usual(it, Typical(median(it), 0.0), learning.copy(isLearning = false), leastSpread = Tuning.Sleep.LEAST_TIMING_SPREAD)
                Contributor(
                    Part.TIMING,
                    Tuning.Sleep.TIMING,
                    worseEitherWay(tonight.middle.toDouble(), usual),
                    tonight.middle.toDouble(),
                    usual,
                )
            }
        val unbroken = (100 - tonight.minutesAwake * Tuning.Sleep.POINTS_PER_AWAKE_MINUTE).roundToInt().coerceIn(0, 100)
        val deepOwn = earlier(day) { night(it, now)?.deepShare }
        // Nothing published fits the ring's own stages, so deep sleep only counts against the person's own.
        val deep =
            deepOwn.takeIf { it.size >= Tuning.FEWEST_OWN_DAYS }?.let {
                val usual =
                    usual(it, Typical(median(it), 0.0), learning.copy(isLearning = false), leastSpread = Tuning.Sleep.LEAST_DEEP_SPREAD)
                Contributor(Part.DEEP, Tuning.Sleep.DEEP, worseIfLower(tonight.deepShare, usual), tonight.deepShare, usual)
            }
        return combine(
            listOfNotNull(
                Contributor(Part.TIME_ASLEEP, Tuning.Sleep.TIME_ASLEEP, asleep, tonight.minutesAsleep.toDouble(), asleepUsual),
                timing,
                tonight.regularity?.let { Contributor(Part.REGULARITY, Tuning.Sleep.REGULARITY, it, it.toDouble(), null) },
                Contributor(Part.UNBROKEN, Tuning.Sleep.UNBROKEN, unbroken, tonight.minutesAwake.toDouble(), null),
                deep,
            ),
        )
    }

    private fun stepsUsual(
        day: LocalDate,
        now: Instant,
        learning: Learning,
    ): Usual {
        val own = earlier(day) { dayOf(it, now)?.steps?.toDouble() }
        val typical = Population.steps(age)
        return usual(own, typical, learning, Tuning.BLEND_DAYS_STEPS, leastSpread = typical.usual * 0.15)
    }

    private fun activity(
        day: LocalDate,
        now: Instant,
        learning: Learning,
    ): Score? {
        val today = dayOf(day, now) ?: return null
        val stepsUsual = stepsUsual(day, now, learning)
        val ownActive = earlier(day) { dayOf(it, now)?.activeMinutes?.toDouble() }
        val ownStill = earlier(day) { dayOf(it, now)?.stillHours?.toDouble() }
        val parts =
            listOfNotNull(
                Contributor(
                    Part.STEPS,
                    Tuning.Activity.STEPS,
                    worseIfLower(today.steps.toDouble(), stepsUsual),
                    today.steps.toDouble(),
                    stepsUsual,
                ),
                ownActive.takeIf { it.size >= Tuning.FEWEST_OWN_DAYS }?.let {
                    val usual = usual(it, Typical(median(it), 10.0), learning.copy(isLearning = false), leastSpread = 5.0)
                    Contributor(
                        Part.ACTIVE_MINUTES,
                        Tuning.Activity.ACTIVE_MINUTES,
                        worseIfLower(today.activeMinutes.toDouble(), usual),
                        today.activeMinutes.toDouble(),
                        usual,
                    )
                },
                ownStill.takeIf { it.size >= Tuning.FEWEST_OWN_DAYS }?.let {
                    val usual = usual(it, Typical(median(it), 1.0), learning.copy(isLearning = false), leastSpread = 1.0)
                    Contributor(
                        Part.STILL_HOURS,
                        Tuning.Activity.STILL_HOURS,
                        worseIfHigher(today.stillHours.toDouble(), usual),
                        today.stillHours.toDouble(),
                        usual,
                    )
                },
            )
        return combine(parts)
    }

    private fun notes(
        day: LocalDate,
        now: Instant,
    ): List<Note> {
        val tonight = night(day, now) ?: return emptyList()
        val notes = mutableListOf<Note>()
        val heartRates = earlier(day) { night(it, now)?.overnightHeartRate }
        val enough = heartRates.size >= Tuning.Unusual.FEWEST_NIGHTS
        val usualHeartRate = heartRates.takeIf { enough }?.let(::median)
        val lastNight = night(day.minusDays(1), now)?.overnightHeartRate
        val usualBefore =
            earlier(day.minusDays(1)) {
                night(it, now)?.overnightHeartRate
            }.takeIf { it.size >= Tuning.Unusual.FEWEST_NIGHTS }?.let(::median)
        val value = tonight.overnightHeartRate
        if (value != null && usualHeartRate != null && lastNight != null && usualBefore != null &&
            value - usualHeartRate >= Tuning.Unusual.RAISED_BPM && lastNight - usualBefore >= Tuning.Unusual.RAISED_BPM
        ) {
            notes += Note(NoteKind.RAISED_HEART_RATE, day, value, usualHeartRate)
        }
        val highest = tonight.highestHeartRate
        val usualHighest =
            earlier(day) { night(it, now)?.highestHeartRate?.toDouble() }.takeIf { it.size >= Tuning.Unusual.FEWEST_NIGHTS }?.let(::median)
        if (highest != null && usualHighest != null && highest >= Tuning.Unusual.SPIKE_LEAST &&
            highest - usualHighest >= Tuning.Unusual.SPIKE_ABOVE_USUAL_HIGHEST
        ) {
            notes += Note(NoteKind.HEART_RATE_SPIKE, day, highest.toDouble(), usualHighest)
        }
        if (tonight.lowOxygenReadings >= Tuning.Unusual.LOW_OXYGEN_READINGS) {
            notes += Note(NoteKind.LOW_OXYGEN, day, tonight.lowOxygenReadings.toDouble(), null)
        }
        val asleep =
            earlier(
                day,
            ) { night(it, now)?.minutesAsleep?.toDouble() }.takeIf { it.size >= Tuning.Unusual.FEWEST_NIGHTS }?.let(::median)
        if (asleep != null && asleep - tonight.minutesAsleep >= Tuning.Unusual.SHORT_NIGHT_MINUTES) {
            notes += Note(NoteKind.SHORT_NIGHT, day, tonight.minutesAsleep.toDouble(), asleep)
        }
        return notes
    }
}

/** Weighted average of what was measured, so a missing input doesn't drag a score down. */
private fun combine(parts: List<Contributor>): Score? {
    val total = parts.sumOf { it.weight }
    if (total == 0) return null
    return Score((parts.sumOf { it.score * it.weight }.toDouble() / total).roundToInt(), parts)
}

private fun points(spreads: Double): Int = (100 - Tuning.POINTS_PER_SPREAD * spreads).roundToInt().coerceIn(0, 100)

private fun worseIfHigher(
    value: Double,
    usual: Usual,
) = points(((value - usual.value) / usual.spread).coerceAtLeast(0.0))

private fun worseIfLower(
    value: Double,
    usual: Usual,
) = points(((usual.value - value) / usual.spread).coerceAtLeast(0.0))

private fun worseEitherWay(
    value: Double,
    usual: Usual,
) = points(abs(value - usual.value) / usual.spread)

internal fun median(values: List<Double>): Double {
    val sorted = values.sorted()
    return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
}
