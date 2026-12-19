package io.github.seanlmccullough.localwearable.alerts

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.WearableDao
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
    suspend fun check() {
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
            )
        val (alerts, noticed) = alertsFor(facts, noticed())
        remember(noticed)
        for (alert in alerts) if (alert in settings.value.on) show(alert, facts)
    }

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

    @SuppressLint("MissingPermission") // Checked just below.
    private fun show(
        alert: Alert,
        facts: Facts,
    ) {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (needsPermission && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        manager.createNotificationChannel(
            NotificationChannel(alert.name, context.getString(alert.title), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val text =
            when (alert) {
                Alert.BATTERY_LOW -> context.getString(R.string.alert_battery_low_text, facts.batteryPercent)
                Alert.CHARGED -> context.getString(R.string.alert_charged_text)
                Alert.GOAL_MET -> context.getString(R.string.alert_goal_met_text, facts.steps)
                Alert.NOT_SYNCED -> context.getString(R.string.alert_not_synced_text)
            }
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val notification =
            Notification
                .Builder(context, alert.name)
                .setSmallIcon(R.drawable.ic_ring)
                .setContentTitle(context.getString(alert.title))
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                // Hides the text on a locked phone if the person chose to hide private content.
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .build()
        manager.notify(alert.ordinal, notification)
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
