package io.github.seanlmccullough.localwearable.ui.insights

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.data.CheckIn
import io.github.seanlmccullough.localwearable.data.CheckInTag
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.energy.Sex
import io.github.seanlmccullough.localwearable.insights.DayInsights
import io.github.seanlmccullough.localwearable.insights.Insights
import io.github.seanlmccullough.localwearable.insights.Readings
import io.github.seanlmccullough.localwearable.insights.ResilienceLevel
import io.github.seanlmccullough.localwearable.insights.Tuning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Average scores over a period of History, and the latest resilience in it. */
data class PeriodInsights(
    val readiness: Int?,
    val sleep: Int?,
    val activity: Int?,
    val resilience: ResilienceLevel?,
    val isLearning: Boolean,
)

class InsightsViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val app = application as WearableApp
    val isOn = app.insightsSetting.isOn

    /** Readings far enough back for every usual range and two weeks of resilience. */
    private val lookBack = (Tuning.USUAL_DAYS + Tuning.Resilience.DAYS + 2).toLong()

    private fun engine(
        first: LocalDate,
        last: LocalDate,
    ): Flow<Insights> {
        val zone = ZoneId.systemDefault()
        val from = first.minusDays(lookBack).atStartOfDay(zone).toEpochSecond()
        val until = last.plusDays(1).atStartOfDay(zone).toEpochSecond()
        val dao = app.dao
        val readings =
            combine(
                dao.observeReadings(Metric.HEART_RATE, from, until),
                dao.observeReadings(Metric.STEPS, from, until),
                dao.observeReadings(Metric.SLEEP_STAGE, from, until),
                dao.observeReadings(Metric.BLOOD_OXYGEN, from, until),
                dao.observeProfile(),
            ) { heartRate, steps, sleep, oxygen, profile -> Readings(heartRate, steps, sleep, oxygen, zone) to profile }
        return combine(readings, dao.observeCheckIns(first.minusDays(lookBack).toEpochDay())) { (readings, profile), checkIns ->
            val sex = profile?.sex?.takeIf { it != Sex.UNSPECIFIED }
            val age = profile?.let { LocalDate.now(zone).year - it.birthYear }
            Insights(readings, sex, age, checkIns.associateBy { it.day })
        }
    }

    /** Null while off or loading. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val today =
        isOn
            .flatMapLatest { on ->
                if (!on) {
                    flowOf(null)
                } else {
                    val day = LocalDate.now()
                    engine(day, day).map<Insights, DayInsights?> { it.on(day, Instant.now()) }
                }
            }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** For History, days [first] to [last]. A year uses every seventh day, which is plenty for an average. */
    fun period(
        first: LocalDate,
        last: LocalDate,
    ): Flow<PeriodInsights?> {
        val today = LocalDate.now()
        val end = minOf(last, today)
        val step = if (first.until(end).toTotalMonths() >= 2) 7L else 1L
        val days = generateSequence(end) { it.minusDays(step) }.takeWhile { it >= first }.toList()
        return engine(first, end)
            .map<Insights, PeriodInsights?> { engine ->
                val now = Instant.now()
                val each = days.map { engine.on(it, now) }

                fun average(score: (DayInsights) -> Int?) =
                    each
                        .mapNotNull(score)
                        .takeIf { it.isNotEmpty() }
                        ?.average()
                        ?.roundToInt()
                PeriodInsights(
                    readiness = average { it.readiness?.value },
                    sleep = average { it.sleep?.value },
                    activity = average { it.activity?.value },
                    resilience = each.firstOrNull()?.resilience,
                    isLearning = each.firstOrNull()?.isLearning == true,
                )
            }.flowOn(Dispatchers.Default)
    }

    fun setOn(on: Boolean) = app.insightsSetting.set(on)

    /** Today's check-in, to edit, or null if there is none yet. */
    suspend fun todayCheckIn(): CheckIn? = app.dao.checkIn(LocalDate.now().toEpochDay())

    /**
     * Keeps the answers as given, with the scores shown this morning, and says how it compared. Saving again
     * the same day edits that check-in, and keeps the scores from when it was first saved.
     */
    suspend fun saveCheckIn(
        answers: List<Int>,
        tags: Set<CheckInTag>,
    ): CheckInResult {
        val shown = today.value
        val day = LocalDate.now().toEpochDay()
        val earlier = app.dao.checkIn(day)
        val (refreshing, energy, calm, comfort, capable) = answers
        app.dao.add(
            CheckIn(
                day = day,
                at = Instant.now().epochSecond,
                refreshing = refreshing,
                energy = energy,
                calm = calm,
                comfort = comfort,
                capable = capable,
                tags = tags.joinToString(",") { it.name },
                readiness = if (earlier != null) earlier.readiness else shown?.readiness?.value,
                sleep = if (earlier != null) earlier.sleep else shown?.sleep?.value,
                activity = if (earlier != null) earlier.activity else shown?.activity?.value,
            ),
        )
        val felt = (capable - 1) * 25
        val compared =
            shown?.readiness?.value?.let {
                when {
                    felt <= it - Tuning.CheckIns.OFF_BY -> -1
                    felt >= it + Tuning.CheckIns.OFF_BY -> 1
                    else -> 0
                }
            }
        return CheckInResult(app.dao.checkInCount(), compared, isEdit = earlier != null)
    }
}
