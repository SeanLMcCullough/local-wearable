package io.github.seanlmccullough.localwearable.insights

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/** Whether the experimental scores are shown, and whether to be told of unusual nights. Both start off. */
class InsightsSetting(
    context: Context,
) {
    private val preferences = context.getSharedPreferences("insights", Context.MODE_PRIVATE)
    private val _isOn = MutableStateFlow(preferences.getBoolean(ON, false))
    val isOn = _isOn.asStateFlow()
    private val _notifies = MutableStateFlow(preferences.getBoolean(NOTIFIES, false))
    val notifies = _notifies.asStateFlow()

    private val _reminds = MutableStateFlow(preferences.getBoolean(REMINDS, false))
    val reminds = _reminds.asStateFlow()

    fun setReminds(on: Boolean) {
        preferences.edit { putBoolean(REMINDS, on) }
        _reminds.value = on
    }

    internal fun remindedOn(): LocalDate? = preferences.getLong(REMINDED_ON, -1).takeIf { it >= 0 }?.let(LocalDate::ofEpochDay)

    internal fun setRemindedOn(day: LocalDate) = preferences.edit { putLong(REMINDED_ON, day.toEpochDay()) }

    fun set(on: Boolean) {
        preferences.edit { putBoolean(ON, on) }
        _isOn.value = on
    }

    fun setNotifies(on: Boolean) {
        // Turning it on doesn't bring up a night that has already been seen in the app.
        preferences.edit {
            putBoolean(NOTIFIES, on)
            if (on) putLong(NOTIFIED_ON, LocalDate.now().toEpochDay())
        }
        _notifies.value = on
    }

    internal fun notifiedOn(): LocalDate? = preferences.getLong(NOTIFIED_ON, -1).takeIf { it >= 0 }?.let(LocalDate::ofEpochDay)

    internal fun setNotifiedOn(day: LocalDate) = preferences.edit { putLong(NOTIFIED_ON, day.toEpochDay()) }

    private companion object {
        const val ON = "on"
        const val NOTIFIES = "notifies"
        const val NOTIFIED_ON = "notifiedOn"
        const val REMINDS = "reminds"
        const val REMINDED_ON = "remindedOn"
    }
}
