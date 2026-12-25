package io.github.seanlmccullough.localwearable

import android.app.Application
import io.github.seanlmccullough.localwearable.alerts.Alerts
import io.github.seanlmccullough.localwearable.data.WearableDatabase
import io.github.seanlmccullough.localwearable.debug.EventLog
import io.github.seanlmccullough.localwearable.health.HealthConnect
import io.github.seanlmccullough.localwearable.homeassistant.EnergyUpload
import io.github.seanlmccullough.localwearable.homeassistant.HomeAssistantClient
import io.github.seanlmccullough.localwearable.homeassistant.LoginStore
import io.github.seanlmccullough.localwearable.insights.InsightsSetting
import io.github.seanlmccullough.localwearable.location.LocationHistory
import io.github.seanlmccullough.localwearable.overview.DaysOff
import io.github.seanlmccullough.localwearable.recording.Recordings
import io.github.seanlmccullough.localwearable.ui.AppearanceSetting
import io.github.seanlmccullough.localwearable.updates.UpdateCheck

class WearableApp : Application() {
    private val database by lazy { WearableDatabase.open(this) }
    val dao by lazy { database.dao() }
    val recordings by lazy { Recordings(this, database.recordings(), dao, log::add) }
    val log by lazy { EventLog(filesDir) }
    val connector by lazy { ringConnections(this, log::add) }
    val health by lazy { HealthConnect(this) }
    val location by lazy { LocationHistory(this, log::add) }
    val alerts by lazy { Alerts(this, dao) }
    val daysOff by lazy { DaysOff(this) }
    val insightsSetting by lazy { InsightsSetting(this) }
    val appearance by lazy { AppearanceSetting(this) }
    val updates by lazy { UpdateCheck(this) }
    val login by lazy { LoginStore(this) }
    val homeAssistant by lazy { HomeAssistantClient() }
    val energyUpload by lazy { EnergyUpload(this, dao, homeAssistant) }

    override fun onCreate() {
        super.onCreate()
        val crash = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            log.add("Crash on ${thread.name}: ${error.stackTraceToString()}")
            crash?.uncaughtException(thread, error)
        }
    }
}
