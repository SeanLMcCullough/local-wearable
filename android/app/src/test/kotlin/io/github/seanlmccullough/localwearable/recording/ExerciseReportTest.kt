package io.github.seanlmccullough.localwearable.recording

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.energy.EnergyUnit
import io.github.seanlmccullough.localwearable.energy.Profile
import io.github.seanlmccullough.localwearable.energy.Sex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val START = 1_767_276_000L

class ExerciseReportTest {
    private val recording =
        Recording(1, RecordingKind.EXERCISE, START, START + 4 * 3600, oxygenEvery = 0, endedAt = START + 1200, activity = "RUN")

    private fun heartRate(bpm: (Int) -> Int) =
        (0 until 20).map { minute ->
            RecordingMinute(1, Metric.HEART_RATE, START / 60 + minute, ByteArray(60) { bpm(minute * 60 + it).toByte() })
        }

    @Test
    fun `adds up the time at each level`() {
        val report =
            exerciseReport(
                recording,
                heartRate {
                    if (it < 300) {
                        100
                    } else if (it < 900) {
                        150
                    } else {
                        175
                    }
                },
                maximum = 180,
            )
        assertEquals(300, report.efforts?.get(Effort.LIGHT))
        assertEquals(600, report.efforts?.get(Effort.HARD))
        assertEquals(300, report.efforts?.get(Effort.MAXIMUM))
        assertEquals(1200, report.efforts?.values?.sum())
        assertEquals(143, report.average)
        assertEquals(100, report.complete)
    }

    @Test
    fun `the highest level ignores single odd readings`() {
        assertEquals(140, exerciseReport(recording, heartRate { if (it % 100 == 3) 210 else 140 }, null).highest)
    }

    @Test
    fun `missing parts stay missing`() {
        val report = exerciseReport(recording, heartRate { 120 }.filterIndexed { i, _ -> i !in 5..9 }, null)
        assertEquals(75, report.complete)
        assertEquals(1, report.gaps.size)
        assertNull(report.efforts)
        assertNull(exerciseReport(recording, emptyList(), 180).average)
    }

    @Test
    fun `levels start exactly where they say`() {
        assertEquals(Effort.RESTING, Effort.of(89, 180))
        assertEquals(Effort.LIGHT, Effort.of(90, 180))
        assertEquals(Effort.MAXIMUM, Effort.of(200, 180))
        assertEquals(180, Profile(1986, 180, 80, Sex.MALE, EnergyUnit.KILOJOULES).maximumHeartRate(2026))
    }

    @Test
    fun `an unknown activity from a newer version is still shown`() {
        assertEquals(Activity.OTHER, Activity.of("SOMETHING_NEW"))
        assertEquals(Activity.RUN, Activity.of("RUN"))
    }
}
