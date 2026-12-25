package io.github.seanlmccullough.localwearable.insights

import io.github.seanlmccullough.localwearable.energy.Sex

/** A published typical value and how much it varies within one person from day to day. */
data class Typical(
    val usual: Double,
    val spread: Double,
)

/**
 * Starting values for people of an age and sex, before their own data takes over. A null sex or age
 * means no profile, and gives the average across all adults in the table.
 */
object Population {
    /** Decades from 20-29 up to 60 and over, as in the tables below. */
    private fun decade(age: Int?): Int? = age?.let { ((it - 20) / 10).coerceIn(0, 4) }

    /**
     * Average heart rate while asleep, women then men, by decade (grosicki2026, Table 1, mean). The spread
     * is how much one person varies from night to night, about 3 bpm (quer2020), not the table's SD.
     */
    private val OVERNIGHT_FEMALE = listOf(60.7, 61.8, 62.5, 62.4, 62.7)
    private val OVERNIGHT_MALE = listOf(56.1, 57.7, 59.1, 59.8, 59.0)
    private const val OVERNIGHT_SPREAD_FEMALE = 3.10
    private const val OVERNIGHT_SPREAD_MALE = 2.90
    private const val OVERNIGHT_SPREAD = 3.03

    fun overnightHeartRate(
        sex: Sex?,
        age: Int?,
    ): Typical {
        val d = decade(age)
        return when (sex) {
            Sex.FEMALE -> Typical(d?.let(OVERNIGHT_FEMALE::get) ?: OVERNIGHT_FEMALE.average(), OVERNIGHT_SPREAD_FEMALE)
            Sex.MALE -> Typical(d?.let(OVERNIGHT_MALE::get) ?: OVERNIGHT_MALE.average(), OVERNIGHT_SPREAD_MALE)
            else -> Typical((OVERNIGHT_FEMALE + OVERNIGHT_MALE).average(), OVERNIGHT_SPREAD)
        }
    }

    /** Hours asleep, median, women then men, by decade (grosicki2026, Table 1). */
    private val ASLEEP_FEMALE = listOf(7.27, 7.23, 7.19, 7.06, 7.01)
    private val ASLEEP_MALE = listOf(7.02, 6.93, 6.84, 6.76, 6.67)

    /**
     * Night-to-night spread of time asleep in minutes, median person, by age 18-25, 26-35, 36-45, 46-55,
     * 56-65, 66-75 and 76 up (price2023, preprint Table 2, 50th percentile).
     */
    private val ASLEEP_SPREAD = listOf(67, 57, 55, 56, 54, 52, 51)

    private fun band(age: Int?): Int? =
        age?.let {
            when {
                it <= 25 -> 0
                it <= 35 -> 1
                it <= 45 -> 2
                it <= 55 -> 3
                it <= 65 -> 4
                it <= 75 -> 5
                else -> 6
            }
        }

    fun minutesAsleep(
        sex: Sex?,
        age: Int?,
    ): Typical {
        val d = decade(age)
        val hours =
            when (sex) {
                Sex.FEMALE -> d?.let(ASLEEP_FEMALE::get) ?: ASLEEP_FEMALE.average()
                Sex.MALE -> d?.let(ASLEEP_MALE::get) ?: ASLEEP_MALE.average()
                else -> (ASLEEP_FEMALE + ASLEEP_MALE).average()
            }
        return Typical(hours * 60, (band(age)?.let(ASLEEP_SPREAD::get) ?: ASLEEP_SPREAD.average()).toDouble())
    }

    /**
     * Steps a day, median, under 60 and from 60 (paluch2022). Mostly waist-worn devices, so only a start:
     * the person's own count takes over after [Tuning.BLEND_DAYS_STEPS] days. The spread is an assumption.
     */
    fun steps(age: Int?): Typical {
        val usual =
            when {
                age == null -> 6495.0
                age < 60 -> 7803.0
                else -> 5649.0
            }
        return Typical(usual, usual * 0.35)
    }
}
