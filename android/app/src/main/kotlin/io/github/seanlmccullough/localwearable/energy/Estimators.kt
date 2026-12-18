package io.github.seanlmccullough.localwearable.energy

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.WearableDao
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

/** An estimator for the days before [until], based on heart rate over the week leading up to it. */
suspend fun WearableDao.estimator(
    profile: Profile,
    until: Long,
): EnergyEstimator {
    val resting = lowest(Metric.HEART_RATE, until - Duration.ofDays(7).seconds, until)
    val year = Instant.ofEpochSecond(until).atZone(ZoneOffset.UTC).year
    return EnergyEstimator(profile, year, resting ?: EnergyEstimator.TYPICAL_RESTING_HEART_RATE)
}
