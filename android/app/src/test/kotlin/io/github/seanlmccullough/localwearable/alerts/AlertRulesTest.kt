package io.github.seanlmccullough.localwearable.alerts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val HOUR = 3600L

class AlertRulesTest {
    private var noticed = Noticed()

    /** Syncs one after another, each remembering what the last one pointed out. */
    private fun sync(
        battery: Int? = 60,
        steps: Int = 0,
        today: Long = 1,
        now: Long = 100 * HOUR,
        lastSyncedAt: Long? = now,
        isWorn: Boolean? = null,
        isCharging: Boolean = false,
    ): Set<Alert> {
        val (alerts, next) = alertsFor(Facts(now, today, battery, steps, stepGoal = 8_000, lastSyncedAt, isWorn, isCharging), noticed)
        noticed = next
        return alerts
    }

    @Test
    fun `a low battery is pointed out once until it is charged`() {
        val levels = listOf(40, 20, 15, 22, 18, 5, 80, 19)
        assertEquals(listOf(1, 7), levels.indices.filter { Alert.BATTERY_LOW in sync(battery = levels[it]) })
    }

    @Test
    fun `charged means reaching full after being below it`() {
        val levels = listOf(100, 100, 98, 100, 75, 93, 100, 100)
        assertEquals(listOf(6), levels.indices.filter { Alert.CHARGED in sync(battery = levels[it]) })
    }

    @Test
    fun `a ring back on a finger isn't called charged`() {
        sync(battery = 60)
        assertEquals(emptySet(), sync(battery = 100, isWorn = true))
        sync(battery = 60)
        assertEquals(setOf(Alert.CHARGED), sync(battery = 100, isWorn = false))
        sync(battery = 60)
        assertEquals(setOf(Alert.CHARGED), sync(battery = 100, isWorn = null), "unknown keeps the old behaviour")
    }

    @Test
    fun `a charging ring isn't called low, but still is if the charge stops short`() {
        sync(battery = 40)
        assertEquals(emptySet(), sync(battery = 18, isCharging = true))
        assertEquals(setOf(Alert.BATTERY_LOW), sync(battery = 19))
    }

    @Test
    fun `a battery alert is due only when one would be shown`() {
        assertTrue(isBatteryAlertDue(20, Noticed()))
        assertFalse(isBatteryAlertDue(20, Noticed(isBatteryLow = true)))
        assertTrue(isBatteryAlertDue(100, Noticed(needsCharge = true)))
        assertFalse(isBatteryAlertDue(100, Noticed()))
        assertFalse(isBatteryAlertDue(60, Noticed(needsCharge = true)))
    }

    @Test
    fun `an unknown battery level says nothing`() {
        assertEquals(emptySet(), sync(battery = null))
    }

    @Test
    fun `a goal is celebrated once a day`() {
        assertEquals(emptySet(), sync(steps = 7_999))
        assertEquals(setOf(Alert.GOAL_MET), sync(steps = 8_000))
        assertEquals(emptySet(), sync(steps = 9_000))
        assertEquals(setOf(Alert.GOAL_MET), sync(steps = 8_500, today = 2))
    }

    @Test
    fun `silence is pointed out once, then again only after another sync`() {
        fun silentFor(
            hours: Long,
            since: Long = 100,
        ) = sync(now = (since + hours) * HOUR, lastSyncedAt = since * HOUR)
        assertEquals(emptySet(), silentFor(6))
        assertEquals(setOf(Alert.NOT_SYNCED), silentFor(7))
        assertEquals(emptySet(), silentFor(30))
        assertEquals(setOf(Alert.NOT_SYNCED), silentFor(7, since = 200))
    }

    @Test
    fun `a ring that has never synced is not called silent`() {
        assertEquals(emptySet(), sync(lastSyncedAt = null))
    }
}
