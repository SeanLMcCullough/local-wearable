package localwearable.protocol

import java.time.Duration
import java.time.Instant

/** A decoded notification from the ring. All times are UTC. */
public sealed interface Frame {
    /** Totals for today. */
    public data class Activity(
        val at: Instant,
        val steps: Long,
        val distanceMetres: Long,
        val kcal: Long,
    ) : Frame

    public data class Battery(
        val percent: Int,
    ) : Frame

    public data class Status(
        val address: String,
        val firmware: String,
    ) : Frame

    /** [bpm] is null while the sensor is warming up. */
    public data class LiveHeartRate(
        val at: Instant,
        val bpm: Int?,
    ) : Frame

    /** Null values were not measured. The blood pressure values are rough estimates. */
    public data class Measurement(
        val bpm: Int?,
        val systolicEstimate: Int?,
        val diastolicEstimate: Int?,
        val spo2: Int?,
        val fatigue: Int?,
        val stress: Int?,
        val hrvMillis: Int?,
    ) : Frame

    public data object MeasurementComplete : Frame

    /** Steps for each minute from [start]. */
    public data class StepBlock(
        val start: Instant,
        val perMinute: List<Int>,
    ) : Frame {
        /** Leaves out minutes that hadn't finished by [now], because their counts can still change. */
        public fun finishedMinutes(now: Instant): Map<Instant, Int> =
            perMinute
                .mapIndexed { i, steps -> start + Duration.ofMinutes(i.toLong()) to steps }
                .filter { (minute, _) -> minute + Duration.ofMinutes(1) <= now }
                .toMap()
    }

    public data class SleepBlock(
        val start: Instant,
        val stages: List<SleepStage>,
    ) : Frame

    public data class HeartRateHeader(
        val segments: Int,
    ) : Frame

    public data class HeartRateSegment(
        val index: Int,
        val start: Instant,
        val blocks: Int,
    ) : Frame

    /** One background reading. [values] are samples within it, not minutes; zero means no reading. */
    public data class HeartRateBlock(
        val start: Instant,
        val index: Int,
        val values: List<Int>,
    ) : Frame {
        /** The median sample, or null if the ring got no reading. It fills empty slots with 0 or FF. */
        public val bpm: Int?
            get() = values.filter { it in PLAUSIBLE_BPM }.sorted().let { it.getOrNull(it.size / 2) }
    }

    public data object HeartRateEnd : Frame

    /** The ring accepted a setting by echoing it. */
    public data class Accepted(
        val opcode: Int,
    ) : Frame

    public data class Refused(
        val opcode: Int,
    ) : Frame

    /** Log it, never act on it. */
    public data class Unknown(
        val hex: String,
    ) : Frame
}

/** [code] is the ring's own value for the stage. */
public sealed interface SleepStage {
    public val code: Int

    public data object Awake : SleepStage {
        override val code: Int = 0x00
    }

    public data object Light : SleepStage {
        override val code: Int = 0x28
    }

    public data object Deep : SleepStage {
        override val code: Int = 0x63
    }

    public data class Unknown(
        override val code: Int,
    ) : SleepStage
}

/** Anything outside this is the ring having no reading, not a heart rate. */
public val PLAUSIBLE_BPM: IntRange = 25..240
