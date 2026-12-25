package io.github.seanlmccullough.localwearable.alerts

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.WearableDao
import io.github.seanlmccullough.localwearable.sync.BatteryCheck
import io.github.seanlmccullough.localwearable.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class AlertSettings(
    val on: Set<Alert> = emptySet(),
    val stepGoal: Int = DEFAULT_STEP_GOAL,
) {
    companion object {
        const val DEFAULT_STEP_GOAL = 8_000
    }
}

/** Optional notifications, all off until turned on. Checked after each sync. */
class Alerts(
    private val context: Context,
    private val dao: WearableDao,
) {
    private val preferences = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val _settings =
        MutableStateFlow(
            AlertSettings(
                on = Alert.entries.filterTo(mutableSetOf()) { preferences.getBoolean(it.name, false) },
                stepGoal = preferences.getInt(STEP_GOAL, AlertSettings.DEFAULT_STEP_GOAL),
            ),
        )
    val settings = _settings.asStateFlow()

    /** False if the person turned notifications off for the app, or never allowed them. */
    fun areAllowed(): Boolean = manager.areNotificationsEnabled()

    fun change(settings: AlertSettings) {
        preferences.edit {
            for (alert in Alert.entries) putBoolean(alert.name, alert in settings.on)
            putInt(STEP_GOAL, settings.stepGoal)
        }
        _settings.value = settings
    }

    /** Keeps track even of alerts that are off, so turning one on doesn't bring up old news. */
    suspend fun check(battery: BatteryCheck? = null) {
        val ring = dao.ring() ?: return
        val today = LocalDate.now()
        val midnight = today.atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
        val facts =
            Facts(
                now = Instant.now().epochSecond,
                today = today.toEpochDay(),
                batteryPercent = ring.batteryPercent,
                steps = dao.total(Metric.STEPS, midnight),
                stepGoal = settings.value.stepGoal,
                lastSyncedAt = ring.lastSyncedAt,
                isWorn = battery?.isWorn,
                isCharging = battery?.isCharging == true,
            )
        val (alerts, noticed) = alertsFor(facts, noticed())
        remember(noticed)
        for (alert in alerts) if (alert in settings.value.on) show(alert, facts)
    }

    fun isBatteryAlertDue(battery: Int): Boolean = isBatteryAlertDue(battery, noticed())

    /** For a new ring, which has its own battery and history. */
    fun forget() = remember(Noticed())

    private fun noticed() =
        Noticed(
            isBatteryLow = preferences.getBoolean(BATTERY_LOW, false),
            needsCharge = preferences.getBoolean(NEEDS_CHARGE, false),
            goalMetOn = preferences.getLong(GOAL_MET_ON, 0).takeIf { it > 0 },
            silentSince = preferences.getLong(SILENT_SINCE, 0).takeIf { it > 0 },
        )

    private fun remember(noticed: Noticed) =
        preferences.edit {
            putBoolean(BATTERY_LOW, noticed.isBatteryLow)
            putBoolean(NEEDS_CHARGE, noticed.needsCharge)
            putLong(GOAL_MET_ON, noticed.goalMetOn ?: 0)
            putLong(SILENT_SINCE, noticed.silentSince ?: 0)
        }

    private fun show(
        alert: Alert,
        facts: Facts,
    ) {
        val title = context.getString(alert.title)
        val text =
            when (alert) {
                Alert.BATTERY_LOW -> {
                    val text =
                        when (facts.isWorn) {
                            true -> R.string.alert_battery_low_worn
                            false -> R.string.alert_battery_low_off
                            null -> R.string.alert_battery_low_text
                        }
                    context.getString(text, facts.batteryPercent)
                }

                Alert.CHARGED -> {
                    context.getString(R.string.alert_charged_text)
                }

                Alert.GOAL_MET -> {
                    context.getString(R.string.alert_goal_met_text, facts.steps)
                }

                Alert.NOT_SYNCED -> {
                    context.getString(R.string.alert_not_synced_text)
                }
            }
        context.notify(alert.name, title, alert.ordinal, title, text, Intent(context, MainActivity::class.java))
    }

    private companion object {
        const val STEP_GOAL = "stepGoal"
        const val BATTERY_LOW = "noticedBatteryLow"
        const val NEEDS_CHARGE = "noticedNeedsCharge"
        const val GOAL_MET_ON = "noticedGoalMetOn"
        const val SILENT_SINCE = "noticedSilentSince"
    }
}

internal val Alert.title: Int
    get() =
        when (this) {
            Alert.BATTERY_LOW -> R.string.alert_battery_low
            Alert.CHARGED -> R.string.alert_charged
            Alert.GOAL_MET -> R.string.alert_goal_met
            Alert.NOT_SYNCED -> R.string.alert_not_synced
        }
