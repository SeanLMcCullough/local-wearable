package io.github.seanlmccullough.localwearable.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Range
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import io.github.seanlmccullough.localwearable.debug.DebugReport
import io.github.seanlmccullough.localwearable.sync.MeasureWorker
import io.github.seanlmccullough.localwearable.sync.RingWorker
import io.github.seanlmccullough.localwearable.sync.SyncWorker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import kotlin.time.Duration.Companion.minutes

/** Progress of something the user asked the ring to do. */
data class Task(
    val running: Boolean = false,
    val error: String? = null,
)

data class Today(
    val ring: Ring?,
    val heartRate: Reading?,
    val heartRateRange: Range?,
    val steps: Int,
    val bloodOxygen: Reading?,
    val sync: Task,
    val measure: Task,
)

class TodayViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val dao = (application as WearableApp).dao

    /** Moves on at midnight and when the time zone changes. */
    private val startOfDay =
        flow {
            while (true) {
                emit(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toEpochSecond())
                delay(1.minutes)
            }
        }.distinctUntilChanged()

    private fun task(name: String) =
        WorkManager
            .getInstance(getApplication())
            .getWorkInfosForUniqueWorkFlow(name)
            .map { works ->
                val work = works.firstOrNull() ?: return@map Task()
                val error = work.outputData.getString(RingWorker.ERROR)
                Task(running = !work.state.isFinished, error = error.takeIf { work.state == WorkInfo.State.FAILED })
            }

    private val tasks = combine(task(SyncWorker.NOW), task(MeasureWorker.NOW), ::Pair)

    private val latest =
        combine(dao.observeLatest(Metric.HEART_RATE), dao.observeLatest(Metric.BLOOD_OXYGEN), ::Pair)

    /** Null until the first read from storage. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val today =
        startOfDay
            .flatMapLatest { since ->
                combine(
                    dao.observeRing(),
                    latest,
                    dao.observeRange(Metric.HEART_RATE, since),
                    dao.observeTotal(Metric.STEPS, since),
                    tasks,
                ) { ring, (heartRate, bloodOxygen), range, steps, (sync, measure) ->
                    Today(ring, heartRate, range, steps, bloodOxygen, sync, measure)
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // Restoring a backup on a new phone brings back the ring, but not the schedule.
        viewModelScope.launch { if (dao.ring() != null) SyncWorker.schedule(application) }
    }

    fun pair(
        address: String,
        name: String,
    ) {
        viewModelScope.launch {
            dao.pair(address, name)
            SyncWorker.schedule(getApplication())
            sync()
        }
    }

    fun sync() = SyncWorker.syncNow(getApplication())

    fun measure() = MeasureWorker.measureNow(getApplication())

    suspend fun shareLogIntent(): Intent = DebugReport.shareIntent(getApplication())
}
