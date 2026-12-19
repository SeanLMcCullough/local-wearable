package io.github.seanlmccullough.localwearable.ui.settings

import android.app.Application
import android.content.pm.ApplicationInfo
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.alerts.AlertSettings
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.energy.Profile
import io.github.seanlmccullough.localwearable.export.DatabaseSource
import io.github.seanlmccullough.localwearable.export.DateRange
import io.github.seanlmccullough.localwearable.export.Export
import io.github.seanlmccullough.localwearable.health.HealthWorker
import io.github.seanlmccullough.localwearable.homeassistant.HomeAssistantRefused
import io.github.seanlmccullough.localwearable.homeassistant.Login
import io.github.seanlmccullough.localwearable.homeassistant.UploadWorker
import io.github.seanlmccullough.localwearable.homeassistant.parseAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.ZoneId

/** What the person sees about their Home Assistant. Holds the address but never the token. */
data class HomeAssistantState(
    val isLoaded: Boolean = false,
    /** Null when not connected. */
    val address: String? = null,
    val isConnecting: Boolean = false,
    val error: String? = null,
    val waiting: Int = 0,
    val uploadedAt: Long? = null,
)

data class LoadedProfile(
    /** Null until the person saves one. */
    val profile: Profile?,
)

class SettingsViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val app = application as WearableApp
    private val connection = MutableStateFlow(HomeAssistantState())

    private val upload =
        WorkManager
            .getInstance(application)
            .getWorkInfosForUniqueWorkFlow(UploadWorker.NAME)
            .map { it.firstOrNull() }

    val homeAssistant =
        combine(connection, app.dao.observeWaitingForUpload(), upload) { connection, waiting, work ->
            connection.copy(
                waiting = waiting,
                uploadedAt = work?.outputData?.getLong(UploadWorker.FINISHED_AT, 0)?.takeIf { it > 0 },
                error = connection.error ?: work?.uploadError(),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeAssistantState())

    /** Null until read from storage. */
    val profile =
        app.dao
            .observeProfile()
            .map { LoadedProfile(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val sharedMetrics = MutableStateFlow<Set<Metric>?>(null)

    /** Null until checked. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val health =
        sharedMetrics
            .filterNotNull()
            .flatMapLatest { shared -> app.dao.observeWaitingForHealth(shared).map { HealthState(app.health.availability, shared, it) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Permissions can change outside the app, so this is checked again on every visit. */
    fun refreshHealth() {
        viewModelScope.launch {
            val shared = app.health.sharedMetrics()
            sharedMetrics.value = shared
            if (shared.isNotEmpty()) HealthWorker.enqueue(app)
        }
    }

    val alertSettings = app.alerts.settings

    fun areAlertsAllowed() = app.alerts.areAllowed()

    fun change(settings: AlertSettings) = app.alerts.change(settings)

    val locationSettings = app.location.settings
    val locationCount = app.location.count.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _export = MutableStateFlow<ExportState>(ExportState.Idle)
    val export = _export.asStateFlow()

    fun export(
        file: Uri,
        dates: DateRange?,
        includeEnergy: Boolean,
        includeLocation: Boolean,
    ) {
        val source = DatabaseSource(app.dao, app.location.dao)
        val export = Export(source, ZoneId.systemDefault(), dates, includeEnergy, includeLocation)
        _export.value = ExportState.Running
        viewModelScope.launch {
            _export.value =
                withContext(Dispatchers.IO) {
                    try {
                        val output = app.contentResolver.openOutputStream(file, "wt") ?: throw IOException("Couldn't open the file")
                        ExportState.Done(export.writeTo(output))
                    } catch (e: IOException) {
                        app.log.add("Export failed: ${e.message}")
                        ExportState.Failed
                    } catch (e: SecurityException) {
                        app.log.add("Export failed: ${e.message}")
                        ExportState.Failed
                    }
                }
        }
    }

    fun save(profile: Profile) {
        viewModelScope.launch {
            app.dao.save(profile)
            UploadWorker.enqueue(app)
        }
    }

    val isSharingEnergy = app.energyUpload.isOn

    fun shareEnergy(isOn: Boolean) {
        app.energyUpload.turn(isOn)
        if (isOn) UploadWorker.enqueue(app)
    }

    init {
        viewModelScope.launch {
            val login = app.login.load()
            connection.update { it.copy(isLoaded = true, address = login?.address) }
        }
    }

    fun connect(
        typedAddress: String,
        typedToken: String,
    ) {
        val isDebug = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val address = parseAddress(typedAddress, allowHttp = isDebug)
        if (address == null) {
            connection.update { it.copy(error = "Enter an address that starts with https://") }
            return
        }
        val login = Login(address, typedToken.trim())
        connection.update { it.copy(isConnecting = true, error = null) }
        viewModelScope.launch {
            app.log.mask(login.token)
            val error =
                try {
                    app.homeAssistant.owner(login)
                    app.login.save(login)
                    app.dao.queueEverything()
                    app.energyUpload.forgetHistory()
                    UploadWorker.enqueue(app)
                    null
                } catch (e: HomeAssistantRefused) {
                    e.message
                } catch (e: IOException) {
                    "Couldn't reach Home Assistant: ${e.message ?: e.javaClass.simpleName}"
                }
            app.log.add("Home Assistant connection: ${error ?: "ok"}")
            connection.update {
                it.copy(isConnecting = false, error = error, address = if (error == null) address else null)
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            WorkManager.getInstance(app).cancelUniqueWork(UploadWorker.NAME)
            app.login.clear()
            app.energyUpload.turn(false)
            connection.update { HomeAssistantState(isLoaded = true) }
        }
    }

    private fun WorkInfo.uploadError(): String? =
        when {
            state == WorkInfo.State.FAILED -> outputData.getString(UploadWorker.ERROR)
            state == WorkInfo.State.ENQUEUED && runAttemptCount > 0 -> "Couldn't reach Home Assistant. Will try again."
            else -> null
        }
}
