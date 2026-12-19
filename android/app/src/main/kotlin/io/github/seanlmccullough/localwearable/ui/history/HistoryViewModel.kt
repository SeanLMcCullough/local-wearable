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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

class HistoryViewModel(
    application: Application,
    private val span: Span,
) : AndroidViewModel(application) {
    private val dao = (application as WearableApp).dao
    private val savedDaysOff = (application as WearableApp).daysOff
    val daysOff = savedDaysOff.days
    private val pagesBack = MutableStateFlow(0L)

    /** Null until the first read from storage. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val history =
        pagesBack
            .flatMapLatest { pages ->
                val zone = ZoneId.systemDefault()
                val last = LocalDate.now(zone).minusDays(pages * span.days)
                val from = last.minusDays(span.days - 1).atStartOfDay(zone).toEpochSecond()
                val until = last.plusDays(1).atStartOfDay(zone).toEpochSecond()
                combine(
                    dao.observeReadings(Metric.HEART_RATE, from, until),
                    dao.observeReadings(Metric.STEPS, from, until),
                    dao.observeReadings(Metric.SLEEP_STAGE, nightWindow(last.minusDays(span.days - 1), zone).first, until),
                    dao.observeProfile(),
                    daysOff,
                ) { heartRate, steps, sleep, profile, daysOff ->
                    val active =
                        profile?.let { it.unit to activeByMinute(it, from, until, heartRate, steps, sleep) }
                    historyOf(span, last, pages == 0L, zone, heartRate, steps, active, sleep, dao.firstAt() ?: Long.MAX_VALUE, daysOff)
                }
            }.flowOn(Dispatchers.Default)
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

    fun earlier() = pagesBack.update { it + 1 }

    fun later() = pagesBack.update { (it - 1).coerceAtLeast(0) }
}
