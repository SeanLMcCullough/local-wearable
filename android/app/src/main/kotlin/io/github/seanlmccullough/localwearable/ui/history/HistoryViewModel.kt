package io.github.seanlmccullough.localwearable.ui.history

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.energy.Profile
import io.github.seanlmccullough.localwearable.energy.estimator
import io.github.seanlmccullough.localwearable.overview.nightWindow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** What the History tab shows: [span]s ending on a day, or ending today if [anchor] is null. */
data class HistoryView(
    val span: Span = Span.DAY,
    val anchor: LocalDate? = null,
)

class HistoryViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val dao = (application as WearableApp).dao
    private val savedDaysOff = (application as WearableApp).daysOff
    val daysOff = savedDaysOff.days
    private val _view = MutableStateFlow(HistoryView())
    val view = _view.asStateFlow()

    /** One period's charts, for a page of History. Each page loads its own, so neighbours are ready before a swipe. */
    fun historyFor(
        span: Span,
        last: LocalDate,
    ): Flow<History> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val from = last.minusDays(span.days - 1).atStartOfDay(zone).toEpochSecond()
        val until = last.plusDays(1).atStartOfDay(zone).toEpochSecond()
        return combine(
            dao.observeReadings(Metric.HEART_RATE, from, until),
            dao.observeReadings(Metric.STEPS, from, until),
            dao.observeReadings(Metric.SLEEP_STAGE, nightWindow(last.minusDays(span.days - 1), zone).first, until),
            dao.observeProfile(),
            daysOff,
        ) { heartRate, steps, sleep, profile, daysOff ->
            val active =
                profile?.let { it.unit to activeByMinute(it, from, until, heartRate, steps, sleep) }
            historyOf(span, last, last == today, zone, heartRate, steps, active, sleep, dao.firstAt() ?: Long.MAX_VALUE, daysOff)
        }.flowOn(Dispatchers.Default)
    }

    /** The period in view. Null until the first read from storage. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val history =
        _view
            .flatMapLatest { historyFor(it.span, lastDay(it, LocalDate.now())) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** A week at a time, because what counts as effort follows the resting heart rate of each week. */
    private suspend fun activeByMinute(
        profile: Profile,
        from: Long,
        until: Long,
        heartRate: List<Reading>,
        steps: List<Reading>,
        sleep: List<Reading>,
    ): Map<Long, Double> {
        val active = mutableMapOf<Long, Double>()
        var start = from
        while (start < until) {
            val end = minOf(start + Duration.ofDays(7).seconds, until)
            active +=
                dao
                    .estimator(profile, end)
                    .activeByMinute(heartRate.between(start, end), steps.between(start, end), sleep.between(start, end))
            start = end
        }
        return active
    }

    fun setDaysOff(days: Set<DayOfWeek>) = savedDaysOff.set(days)

    /** Keeps the chosen day in view, so that a week shows the week around the day being looked at. */
    fun show(span: Span) = change { it.copy(span = span) }

    fun showLatest(span: Span) = change { HistoryView(span) }

    fun showDay(day: LocalDate) = change { it.copy(anchor = day) }

    fun previous() = change { it.copy(anchor = lastDay(it, today()).minusDays(it.span.days)) }

    fun next() = change { it.copy(anchor = lastDay(it, today()).plusDays(it.span.days)) }

    /** For a swipe, which counts periods back from the latest. */
    fun showPeriodsBack(
        span: Span,
        back: Int,
    ) = change { HistoryView(span, today().minusDays(back * span.days).takeIf { back > 0 }) }

    /** Keeps the day, so that going from a day to its month and back returns to it. */
    private fun change(to: (HistoryView) -> HistoryView) =
        _view.update {
            to(it).let { view ->
                if (view.anchor?.let { it >= today() } ==
                    true
                ) {
                    view.copy(anchor = null)
                } else {
                    view
                }
            }
        }

    private fun today() = LocalDate.now(ZoneId.systemDefault())
}

/** Periods line up with today, so the latest always ends today. */
internal fun lastDay(
    view: HistoryView,
    today: LocalDate,
): LocalDate {
    val anchor = view.anchor ?: return today
    val periods = Math.floorDiv(ChronoUnit.DAYS.between(anchor, today), view.span.days)
    return today.minusDays(periods.coerceAtLeast(0) * view.span.days)
}
