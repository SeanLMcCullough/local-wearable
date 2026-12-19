package io.github.seanlmccullough.localwearable.energy

import io.github.seanlmccullough.localwearable.data.Reading

/**
 * Estimates energy use in kcal. Rough by nature: the ring reads heart rate every few
 * minutes, and the formulas describe averages, not individuals.
 *
 * @param restingHeartRate the wearer's own low reading, used to judge what counts as effort
 */
class EnergyEstimator(
    private val profile: Profile,
    year: Int,
    restingHeartRate: Int,
) {
    private val age = year - profile.birthYear

    /** Mifflin-St Jeor equation. */
    val restingPerMinute: Double =
        (10.0 * profile.weightKg + 6.25 * profile.heightCm - 5.0 * age + bySex(female = -161.0, male = 5.0)) / MINUTES_PER_DAY

    /**
     * Where moderate exercise starts: 40% of the way from resting to maximum heart rate.
     * Below that, heart rate says more about stress, heat or coffee than about movement.
     */
    private val effortHeartRate: Double =
        (208 - 0.7 * age).let { maximum -> restingHeartRate + 0.4 * (maximum - restingHeartRate) }

    /** Walking costs about 0.5 kcal per kg per km above resting, with a step 41.4% of height. */
    private val perStep: Double = 0.5 * profile.weightKg * (0.414 * profile.heightCm / 100_000)

    /**
     * Energy above resting, keyed by minute (epoch seconds / 60). Both lists must be in time order.
     *
     * Each minute takes the higher of its step and heart rate estimates, not their sum, because
     * walking raises both.
     */
    fun activeByMinute(
        heartRate: List<Reading>,
        steps: List<Reading>,
        sleep: List<Reading> = emptyList(),
    ): Map<Long, Double> {
        // The ring can misread a calm heart as a fast one, which would look like exercise.
        val asleep = sleep.filter { it.value != 0 }.mapTo(HashSet()) { it.at / 60 }
        val byMinute = mutableMapOf<Long, Double>()

        fun offer(
            minute: Long,
            kcal: Double,
        ) {
            byMinute[minute] = maxOf(kcal, byMinute[minute] ?: 0.0)
        }
        for (reading in steps) offer(reading.at / 60, reading.value * perStep)
        heartRate.forEachIndexed { i, reading ->
            val previous = heartRate.getOrNull(i - 1)?.takeIf { reading.at - it.at <= LONGEST_GAP }
            val next = heartRate.getOrNull(i + 1)?.takeIf { it.at - reading.at <= LONGEST_GAP }
            // One high reading by itself is more likely a misread than a workout.
            val isEffort = isEffort(reading) && listOfNotNull(previous, next).any(::isEffort) && reading.at / 60 !in asleep
            if (isEffort) {
                val kcal = (perMinute(reading.value) - restingPerMinute).coerceAtLeast(0.0)
                // People can choose up to 10 minutes between readings.
                val end = next?.at?.coerceAtMost(reading.at + LONGEST_COVER) ?: (reading.at + READING_COVERS)
                for (minute in reading.at / 60 until end / 60) offer(minute, kcal)
            }
        }
        return byMinute
    }

    private fun isEffort(reading: Reading) = reading.value >= effortHeartRate

    /** Total energy during exercise, from Keytel et al. (2005). */
    private fun perMinute(bpm: Int): Double =
        bySex(
            female = -20.4022 + 0.4472 * bpm - 0.1263 * profile.weightKg + 0.0740 * age,
            male = -55.0969 + 0.6309 * bpm + 0.1988 * profile.weightKg + 0.2017 * age,
        ) / 4.184

    private fun bySex(
        female: Double,
        male: Double,
    ) = when (profile.sex) {
        Sex.FEMALE -> female
        Sex.MALE -> male
        Sex.UNSPECIFIED -> (female + male) / 2
    }

    companion object {
        /** For someone without enough readings yet. */
        const val TYPICAL_RESTING_HEART_RATE = 65
        private const val MINUTES_PER_DAY = 1440
        private const val LONGEST_GAP = 15 * 60L
        private const val LONGEST_COVER = 10 * 60L

        /** The ring can take up to six minutes between readings. */
        private const val READING_COVERS = 6 * 60L
    }
}
