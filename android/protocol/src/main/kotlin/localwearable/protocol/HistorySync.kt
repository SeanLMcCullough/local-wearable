package localwearable.protocol

import java.time.Duration
import java.time.Instant

/**
 * Decides what to send while reading history: steps and sleep, then heart rate, for each day.
 *
 * Does no I/O or timing. The caller performs each [Action], passes in every frame, and calls
 * [onQuiet] when the timer runs out. Blocks collected so far survive a dropped connection,
 * but a link can die silently, so check [incompleteHeartRateDays] before treating a day as read.
 *
 * @param now used to drop blocks that start in the future, which the ring pads today with
 */
public class HistorySync(
    days: IntRange,
    private val now: Instant,
) {
    public sealed interface Action {
        /** Write [command], then start the timer. */
        public data class Send(
            val command: Command,
            val quietAfter: Duration,
        ) : Action

        /** Restart the timer. */
        public data object KeepReading : Action

        /**
         * Everything announced has arrived, so start a timer of only [quietAfter]. A segment's count may
         * wrap like the number of segments does, and a long one would then have more to come.
         */
        public data class AlmostDone(
            val quietAfter: Duration = Duration.ofSeconds(1),
        ) : Action

        /** Leave the timer running: live readings arrive every second and would hold it open. */
        public data object Ignore : Action

        public data object Finished : Action
    }

    private enum class Phase(
        val opcode: Int,
        val quietAfter: Duration,
        val request: (Int) -> Command,
    ) {
        STEPS(0x10, Duration.ofSeconds(2), Command::requestStepHistory),
        HEART_RATE(0x16, Duration.ofSeconds(4), Command::requestHeartRateHistory),
    }

    private val requests = days.flatMap { day -> Phase.entries.map { it to day } }.iterator()
    private var phase: Phase? = null
    private var day = 0

    /** Null until the header arrives. */
    private var segmentsDue: Int? = null
    private var blocksDue = 0
    private var segmentsAnnounced = 0
    private val incompleteDays = sortedSetOf<Int>()
    private val limitedDays = sortedSetOf<Int>()

    private val collected = LinkedHashSet<Frame>()

    public val steps: List<Frame.StepBlock> get() = collected.filterIsInstance<Frame.StepBlock>()
    public val sleep: List<Frame.SleepBlock> get() = collected.filterIsInstance<Frame.SleepBlock>()
    public val heartRate: List<Frame.HeartRateBlock> get() = collected.filterIsInstance<Frame.HeartRateBlock>()

    /** Days whose heart rate stopped before everything the ring announced had arrived. */
    public val incompleteHeartRateDays: Set<Int> get() = incompleteDays.toSet()

    /**
     * Days with more stretches of heart rate than the ring can send. It counts them in one byte, so for
     * 281 it sends the first 25. Asking again gives the same ones.
     */
    public val limitedHeartRateDays: Set<Int> get() = limitedDays.toSet()

    public fun start(): Action {
        check(phase == null) { "already started" }
        return next()
    }

    public fun onQuiet(): Action = next()

    public fun onFrame(frame: Frame): Action =
        when (frame) {
            is Frame.StepBlock -> {
                collect(frame, frame.start, Phase.STEPS)
            }

            is Frame.SleepBlock -> {
                collect(frame, frame.start, Phase.STEPS)
            }

            is Frame.HeartRateBlock -> {
                val action = collect(frame, frame.start, Phase.HEART_RATE)
                heartRateProgress(action) { blocksDue-- }
            }

            is Frame.HeartRateHeader -> {
                heartRateProgress {
                    segmentsDue = frame.segments
                    segmentsAnnounced = frame.segments
                }
            }

            is Frame.HeartRateSegment -> {
                heartRateProgress {
                    segmentsDue = segmentsDue?.minus(1)
                    blocksDue += frame.blocks
                }
            }

            is Frame.HeartRateEnd -> {
                // A day without readings is just an end frame, with no header before it.
                heartRateProgress { if (segmentsDue == null) segmentsDue = 0 }
                    .let { if (it is Action.KeepReading || it is Action.AlmostDone) next() else it }
            }

            is Frame.Refused -> {
                if (phase?.opcode == frame.opcode) next(refused = true) else Action.Ignore
            }

            else -> {
                Action.Ignore
            }
        }

    private fun collect(
        block: Frame,
        start: Instant,
        expected: Phase,
    ): Action {
        if (start <= now) collected += block
        return keepReadingIf(expected)
    }

    private fun keepReadingIf(expected: Phase) = if (phase == expected) Action.KeepReading else Action.Ignore

    private fun heartRateProgress(
        action: Action = keepReadingIf(Phase.HEART_RATE),
        update: () -> Unit,
    ): Action {
        if (phase != Phase.HEART_RATE) return action
        update()
        return if (heartRateComplete()) Action.AlmostDone() else action
    }

    /** Below zero when a segment had more blocks than its count could say. */
    private fun allBlocksArrived() = blocksDue <= 0 && blocksDue % RING_LIMIT == 0

    private fun heartRateComplete() = segmentsDue == 0 && allBlocksArrived()

    /** Only checked after silence, in case another ring sends everything it announced. */
    private fun stoppedAtRingLimit() =
        segmentsAnnounced >= RING_LIMIT && segmentsDue == segmentsAnnounced / RING_LIMIT * RING_LIMIT && allBlocksArrived()

    private fun next(refused: Boolean = false): Action {
        if (phase == Phase.HEART_RATE && !refused && !heartRateComplete()) {
            if (stoppedAtRingLimit()) limitedDays += day else incompleteDays += day
        }
        segmentsDue = null
        blocksDue = 0
        segmentsAnnounced = 0
        if (!requests.hasNext()) {
            phase = null
            return Action.Finished
        }
        val (nextPhase, nextDay) = requests.next()
        phase = nextPhase
        day = nextDay
        return Action.Send(nextPhase.request(nextDay), nextPhase.quietAfter)
    }

    private companion object {
        const val RING_LIMIT = 256
    }
}
