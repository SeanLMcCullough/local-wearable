package localwearable.protocol

import java.time.Duration
import java.time.Instant

/**
 * Decides what to send while reading history: steps and sleep, then heart rate, for each day.
 *
 * Does no I/O or timing. The caller performs each [Action], passes in every frame, and calls
 * [onQuiet] when the timer runs out. Blocks collected so far survive a dropped connection.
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

    private val collected = LinkedHashSet<Frame>()

    public val steps: List<Frame.StepBlock> get() = collected.filterIsInstance<Frame.StepBlock>()
    public val sleep: List<Frame.SleepBlock> get() = collected.filterIsInstance<Frame.SleepBlock>()
    public val heartRate: List<Frame.HeartRateBlock> get() = collected.filterIsInstance<Frame.HeartRateBlock>()

    public fun start(): Action {
        check(phase == null) { "already started" }
        return next()
    }

    public fun onQuiet(): Action = next()

    public fun onFrame(frame: Frame): Action =
        when (frame) {
            is Frame.StepBlock -> collect(frame, frame.start, Phase.STEPS)
            is Frame.SleepBlock -> collect(frame, frame.start, Phase.STEPS)
            is Frame.HeartRateBlock -> collect(frame, frame.start, Phase.HEART_RATE)
            is Frame.HeartRateHeader, is Frame.HeartRateSegment -> keepReadingIf(Phase.HEART_RATE)
            is Frame.HeartRateEnd -> if (phase == Phase.HEART_RATE) next() else Action.Ignore
            is Frame.Refused -> if (phase?.opcode == frame.opcode) next() else Action.Ignore
            else -> Action.Ignore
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

    private fun next(): Action {
        if (!requests.hasNext()) {
            phase = null
            return Action.Finished
        }
        val (nextPhase, day) = requests.next()
        phase = nextPhase
        return Action.Send(nextPhase.request(day), nextPhase.quietAfter)
    }
}
