package io.github.seanlmccullough.localwearable.energy

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val START = 1_767_286_800L

class EnergyEstimatorTest {
    private fun estimator(sex: Sex = Sex.MALE) =
        EnergyEstimator(Profile(1986, heightCm = 180, weightKg = 80, sex, EnergyUnit.KILOJOULES), year = 2026, restingHeartRate = 60)

    private fun heartRate(vararg bpm: Int) = bpm.mapIndexed { i, value -> Reading(1, Metric.HEART_RATE, START + i * 300, value) }

    private fun steps(
        minute: Int,
        count: Int,
    ) = Reading(1, Metric.STEPS, START + minute * 60, count)

    private fun active(
        heartRate: List<Reading> = emptyList(),
        steps: List<Reading> = emptyList(),
    ) = estimator().activeByMinute(heartRate, steps).values.sum()

    @Test
    fun `resting energy matches the published equation`() {
        assertEquals(1730.0, estimator(Sex.MALE).restingPerMinute * 1440, 0.01)
        assertEquals(1564.0, estimator(Sex.FEMALE).restingPerMinute * 1440, 0.01)
        assertEquals(1647.0, estimator(Sex.UNSPECIFIED).restingPerMinute * 1440, 0.01)
    }

    @Test
    fun `ten thousand steps cost a few hundred calories`() {
        assertEquals(298.0, active(steps = List(100) { steps(it, 100) }), 1.0)
    }

    @Test
    fun `exercise without steps still counts`() {
        // Five readings cover 4 x 5 minutes, and 6 for the last, at 12.5 kcal a minute above resting.
        assertEquals(26 * 12.48, active(heartRate(140, 140, 140, 140, 140)), 1.0)
    }

    @Test
    fun `ordinary heart rates and lone spikes add nothing`() {
        assertEquals(0.0, active(heartRate(70, 95, 100, 80)))
        assertEquals(0.0, active(heartRate(70, 150, 72)))
    }

    @Test
    fun `a fast heart rate while asleep is not exercise`() {
        val asleep = List(60) { Reading(1, Metric.SLEEP_STAGE, START + it * 60, 40) }
        assertEquals(0.0, estimator().activeByMinute(heartRate(140, 140, 140), emptyList(), asleep).values.sum())
    }

    @Test
    fun `steps during exercise are not counted twice`() {
        val workout = heartRate(140, 140, 140)
        assertEquals(active(workout), active(workout, steps = List(16) { steps(it, 100) }), 0.01)
    }

    @Test
    fun `readings far apart are not joined into one workout`() {
        val apart = listOf(Reading(1, Metric.HEART_RATE, START, 140), Reading(1, Metric.HEART_RATE, START + 3600, 140))
        assertEquals(0.0, active(apart))
    }

    @Test
    fun `never negative`() {
        val small = Profile(1940, heightCm = 150, weightKg = 120, Sex.FEMALE, EnergyUnit.CALORIES)
        val byMinute = EnergyEstimator(small, 2026, 50).activeByMinute(heartRate(95, 95, 95), emptyList())
        assertTrue(byMinute.values.all { it >= 0 })
    }

    @Test
    fun `converts units`() {
        assertEquals(418, EnergyUnit.KILOJOULES.fromKcal(100.0))
        assertEquals(100, EnergyUnit.CALORIES.fromKcal(100.0))
    }
}
