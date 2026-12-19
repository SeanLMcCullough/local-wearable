package io.github.seanlmccullough.localwearable.homeassistant

import android.content.Context
import androidx.core.content.edit
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import io.github.seanlmccullough.localwearable.data.WearableDao
import io.github.seanlmccullough.localwearable.energy.EnergyUnit
import io.github.seanlmccullough.localwearable.energy.Profile
import io.github.seanlmccullough.localwearable.energy.estimator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Active energy over the quarter of an hour starting at [at], in UTC epoch seconds. */
data class EnergyUse(
    val at: Long,
    val kilojoules: Int,
)

/**
 * Sends active energy estimates to Home Assistant, if the person turned that on. The profile they
 * are based on is never sent.
 */
class EnergyUpload(
    context: Context,
    private val dao: WearableDao,
    private val client: HomeAssistantClient,
) {
    private val preferences = context.getSharedPreferences("energy_upload", Context.MODE_PRIVATE)
    private val _isOn = MutableStateFlow(preferences.getBoolean(IS_ON, false))
    val isOn = _isOn.asStateFlow()

    fun turn(on: Boolean) {
        preferences.edit { putBoolean(IS_ON, on) }
        forgetHistory()
        _isOn.value = on
    }

    /** Makes the next upload send every day again, for example to another Home Assistant. */
    fun forgetHistory() = preferences.edit { remove(SENT_FOR) }

    /** Sends the days that [readings] belong to again, unless [sendHistory] is going to. */
    suspend fun sendDaysOf(
        login: Login,
        ring: Ring,
        readings: List<Reading>,
    ) {
        val profile = profileIfOn() ?: return
        if (!isHistorySent(profile)) return
        val zone = ZoneId.systemDefault()
        val days =
            readings
                .filter { it.metric in SOURCES }
                .map { Instant.ofEpochSecond(it.at).atZone(zone).toLocalDate() }
                .distinct()
                .sorted()
        send(login, ring, profile, zone, days)
    }

    /** Sends every day once, and again after the profile changes, because that changes the estimates. */
    suspend fun sendHistory(login: Login) {
        val profile = profileIfOn() ?: return
        if (isHistorySent(profile)) return
        val zone = ZoneId.systemDefault()
        val earliest = dao.summary().filter { it.metric in SOURCES }.minOfOrNull { it.earliest } ?: return
        val first = Instant.ofEpochSecond(earliest).atZone(zone).toLocalDate()
        val days = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= LocalDate.now(zone) }.toList()
        val isAccepted = dao.rings().all { send(login, it, profile, zone, days) }
        // An older integration ignores energy, so try again until it has been updated.
        if (isAccepted && isOn.value) preferences.edit { putInt(SENT_FOR, fingerprint(profile)) }
    }

    private suspend fun profileIfOn() = if (isOn.value) dao.profile() else null

    private fun isHistorySent(profile: Profile) = preferences.contains(SENT_FOR) && preferences.getInt(SENT_FOR, 0) == fingerprint(profile)

    /** The unit only affects how energy is shown on the phone. */
    private fun fingerprint(profile: Profile) = listOf(profile.birthYear, profile.heightCm, profile.weightKg, profile.sex.name).hashCode()

    /** Returns false if the integration is too old to know about energy. */
    private suspend fun send(
        login: Login,
        ring: Ring,
        profile: Profile,
        zone: ZoneId,
        days: List<LocalDate>,
    ): Boolean =
        // Oldest first, because a late change makes Home Assistant redo every later total.
        days.chunked(DAYS_AT_ONCE).all { some ->
            val energy = some.flatMap { energyOn(it, ring, profile, zone) }
            energy.isEmpty() || client.upload(login, ring, emptyList(), energy) >= energy.size
        }

    private suspend fun energyOn(
        day: LocalDate,
        ring: Ring,
        profile: Profile,
        zone: ZoneId,
    ): List<EnergyUse> {
        val from = day.atStartOfDay(zone).toEpochSecond()
        val until = day.plusDays(1).atStartOfDay(zone).toEpochSecond()
        val heartRate = dao.readings(Metric.HEART_RATE, from, until).filter { it.ring == ring.id }
        val steps = dao.readings(Metric.STEPS, from, until).filter { it.ring == ring.id }
        if (heartRate.isEmpty() && steps.isEmpty()) return emptyList()
        val sleep = dao.readings(Metric.SLEEP_STAGE, from, until).filter { it.ring == ring.id }
        val active = dao.estimator(profile, until).activeByMinute(heartRate, steps, sleep)
        return energyUse(active, (heartRate + steps).map { it.at / 60 })
    }

    private companion object {
        const val IS_ON = "isOn"
        const val SENT_FOR = "sentFor"
        const val DAYS_AT_ONCE = 10
        val SOURCES = setOf(Metric.HEART_RATE, Metric.STEPS, Metric.SLEEP_STAGE)
    }
}

/**
 * Adds one day's energy up by quarter hours, which fit every time zone's midnight.
 *
 * Quarters with readings but no energy are included as zero, to replace an earlier estimate. The
 * running total is what gets rounded, so the day's total is right to the kilojoule.
 */
internal fun energyUse(
    kcalByMinute: Map<Long, Double>,
    minutesWithReadings: List<Long>,
): List<EnergyUse> {
    val byQuarter = sortedMapOf<Long, Double>()
    for (minute in minutesWithReadings) byQuarter[minute / 15] = 0.0
    for ((minute, kcal) in kcalByMinute) byQuarter.merge(minute / 15, kcal, Double::plus)
    var total = 0.0
    var sent = 0
    return byQuarter.map { (quarter, kcal) ->
        total += kcal
        val kilojoules = EnergyUnit.KILOJOULES.fromKcal(total) - sent
        sent += kilojoules
        EnergyUse(quarter * 15 * 60, kilojoules)
    }
}
