package io.github.seanlmccullough.localwearable.ui.compare

import android.app.Application
import android.companion.CompanionDeviceManager
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import io.github.seanlmccullough.localwearable.data.TimeSpan
import io.github.seanlmccullough.localwearable.debug.shareFile
import io.github.seanlmccullough.localwearable.overview.Beat
import io.github.seanlmccullough.localwearable.overview.RingAgreement
import io.github.seanlmccullough.localwearable.overview.ringAgreement
import io.github.seanlmccullough.localwearable.sync.SyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

enum class ComparedSpan {
    /** 8 pm to 10 am. */
    NIGHT,
    LAST_DAY,
}

/** What one ring says about a stretch of time. */
data class RingSide(
    val heartRate: List<Reading>,
    val steps: Int,
    val minutesAsleep: Int,
) {
    val typical: Int? = heartRate.map { it.value }.sorted().let { it.getOrNull(it.size / 2) }
}

data class Comparison(
    val span: TimeSpan,
    val main: RingSide,
    val other: RingSide,
    val agreement: RingAgreement?,
)

class CompareViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val app = application as WearableApp
    private val dao = app.dao
    private val _span = MutableStateFlow(ComparedSpan.NIGHT)
    val span = _span.asStateFlow()

    val extra = dao.observeExtraRing().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val mainAddress = dao.observeRing().map { it?.address }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null until loaded, and without a second ring. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val comparison =
        combine(
            dao.observeRing().distinctUntilChangedBy { it?.id to it?.lastSyncedAt },
            dao.observeExtraRing().distinctUntilChangedBy { it?.id to it?.lastSyncedAt },
            _span,
            ::Triple,
        ).flatMapLatest { (main, extra, span) ->
            if (main == null || extra == null) return@flatMapLatest flowOf(null)
            val (from, until) = times(span, extra.since ?: 0)

            fun readings(metric: Metric) =
                combine(dao.observeReadings(metric, from, until), dao.observeCompared(metric, from, until)) { all, compared ->
                    all.filter { it.ring == main.id } to compared.map { Reading(it.ring, it.metric, it.at, it.value) }
                }
            combine(readings(Metric.HEART_RATE), readings(Metric.STEPS), readings(Metric.SLEEP_STAGE)) { heart, steps, sleep ->
                fun side(pick: (Pair<List<Reading>, List<Reading>>) -> List<Reading>) =
                    RingSide(pick(heart), pick(steps).sumOf { it.value }, pick(sleep).count { it.value != 0 })
                Comparison(
                    TimeSpan(from, until),
                    main = side { it.first },
                    other = side { it.second },
                    agreement = ringAgreement(heart.first.beats(), heart.second.beats()),
                )
            }
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun List<Reading>.beats() = map { Beat(it.at, it.value) }

    /** Never from before [since], so that both rings cover the same time. */
    private fun times(
        span: ComparedSpan,
        since: Long,
    ): TimeSpan {
        val now = ZonedDateTime.now()
        val (from, until) =
            when (span) {
                ComparedSpan.LAST_DAY -> {
                    now.minusDays(1) to now
                }

                ComparedSpan.NIGHT -> {
                    val today = now.truncatedTo(ChronoUnit.DAYS)
                    val start = if (now.hour >= NIGHT_STARTS) today.withHour(NIGHT_STARTS) else today.minusDays(1).withHour(NIGHT_STARTS)
                    start to minOf(now, start.plusDays(1).withHour(NIGHT_ENDS))
                }
            }
        val first = maxOf(from.toEpochSecond(), since)
        return TimeSpan(first, maxOf(until.toEpochSecond(), first + 60))
    }

    fun show(span: ComparedSpan) {
        _span.value = span
    }

    /** Returns false if it is the ring already in use. */
    suspend fun add(
        address: String,
        name: String,
    ): Boolean {
        if (dao.ring()?.address == address) return false
        dao.addExtra(address, name, Instant.now().epochSecond)
        sync()
        return true
    }

    /** Covers the second ring too, which is read after the first. */
    val isSyncing =
        listOf(SyncWorker.NOW, SyncWorker.PERIODIC)
            .map(WorkManager.getInstance(app)::getWorkInfosForUniqueWorkFlow)
            .let { (manual, background) ->
                combine(manual, background) { asked, regular ->
                    asked.any { !it.state.isFinished } || regular.any { it.state == WorkInfo.State.RUNNING }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun sync() = SyncWorker.syncNow(app)

    private companion object {
        const val NIGHT_STARTS = 20
        const val NIGHT_ENDS = 10
    }

    @Suppress("DEPRECATION") // The replacement needs Android 13.
    fun stop() {
        viewModelScope.launch {
            val ring = dao.extraRing() ?: return@launch
            dao.removeExtra(ring)
            val companions = app.getSystemService(CompanionDeviceManager::class.java)
            companions.associations.filter { it.equals(ring.address, ignoreCase = true) }.forEach(companions::disassociate)
        }
    }

    /** Both rings since the second one was added. */
    suspend fun shareCsv(): Intent {
        val main = dao.ring()
        val since = dao.extraRing()?.since ?: 0
        return app.shareFile("ring-comparison-${LocalDate.now()}.csv", "text/csv") { output ->
            output.bufferedWriter().use { csv ->
                csv.write("time_utc,ring,kind,value\n")
                for (metric in listOf(Metric.HEART_RATE, Metric.STEPS, Metric.SLEEP_STAGE)) {
                    val kind = metric.name.lowercase()
                    for (reading in dao.readings(metric, since, Long.MAX_VALUE).filter { it.ring == main?.id }) {
                        csv.write("${Instant.ofEpochSecond(reading.at)},main,$kind,${reading.value}\n")
                    }
                    for (reading in dao.observeCompared(metric, since, Long.MAX_VALUE).first()) {
                        csv.write("${Instant.ofEpochSecond(reading.at)},second,$kind,${reading.value}\n")
                    }
                }
            }
        }
    }
}
