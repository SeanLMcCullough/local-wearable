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

data class Today(
    val ring: Ring?,
    val heartRate: Reading?,
    val heartRateRange: Range?,
    val steps: Int,
    val syncing: Boolean,
    val syncError: String?,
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

    private val syncNow =
        WorkManager
            .getInstance(application)
            .getWorkInfosForUniqueWorkFlow(SyncWorker.NOW)
            .map { it.firstOrNull() }

    /** Null until the first read from storage. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val today =
        startOfDay
            .flatMapLatest { since ->
                combine(
                    dao.observeRing(),
                    dao.observeLatest(Metric.HEART_RATE),
                    dao.observeRange(Metric.HEART_RATE, since),
                    dao.observeTotal(Metric.STEPS, since),
                    syncNow,
                ) { ring, heartRate, range, steps, work ->
                    Today(
                        ring = ring,
                        heartRate = heartRate,
                        heartRateRange = range,
                        steps = steps,
                        syncing = work?.state?.isFinished == false,
                        syncError = work?.takeIf { it.state == WorkInfo.State.FAILED }?.outputData?.getString(SyncWorker.ERROR),
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun pair(
        address: String,
        name: String,
    ) {
        viewModelScope.launch {
            dao.pair(Ring(address, name))
            SyncWorker.schedule(getApplication())
            sync()
        }
    }

    fun sync() = SyncWorker.syncNow(getApplication())

    suspend fun shareLogIntent(): Intent = DebugReport.shareIntent(getApplication())
}
