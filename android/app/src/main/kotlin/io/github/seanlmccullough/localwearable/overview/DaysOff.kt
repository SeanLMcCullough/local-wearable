package io.github.seanlmccullough.localwearable.overview

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.DayOfWeek

val WEEKEND: Set<DayOfWeek> = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

/** The days the wearer can get up when they like. */
class DaysOff(
    context: Context,
) {
    private val preferences = context.getSharedPreferences("days_off", Context.MODE_PRIVATE)
    private val _days = MutableStateFlow(preferences.getStringSet(DAYS, null)?.map(DayOfWeek::valueOf)?.toSet() ?: WEEKEND)
    val days = _days.asStateFlow()

    fun set(days: Set<DayOfWeek>) {
        preferences.edit { putStringSet(DAYS, days.map { it.name }.toSet()) }
        _days.value = days
    }

    private companion object {
        const val DAYS = "days"
    }
}
