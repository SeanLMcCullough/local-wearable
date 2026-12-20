package io.github.seanlmccullough.localwearable.ble

enum class Closeness {
    TOUCHING,
    NEAR,
    FAR,

    /** Not heard for a while. */
    GONE,
}

data class NearbyRing(
    val address: String,
    val name: String,
    val closeness: Closeness,
    /** Whether it is known to be a ring this app works with. */
    val isRing: Boolean,
)

/**
 * Says how close each device is. Rings can share a name, so holding one against the phone is how people
 * tell theirs apart. Keeps devices where they first appeared, because a list that moves gets mistapped.
 */
class NearbyRings {
    private class Sighting(
        val name: String,
        val isRing: Boolean,
        val signal: Double,
        val atMillis: Long,
    )

    private val sightings = linkedMapOf<String, Sighting>()

    fun add(
        address: String,
        name: String,
        isRing: Boolean,
        rssi: Int,
        atMillis: Long,
    ) {
        // Smoothed, because single readings jump around.
        val previous = sightings[address]?.takeIf { atMillis - it.atMillis < GONE_AFTER_MILLIS }?.signal ?: rssi.toDouble()
        sightings[address] = Sighting(name, isRing, previous + SMOOTHING * (rssi - previous), atMillis)
    }

    fun inOrder(nowMillis: Long): List<NearbyRing> =
        sightings.map { (address, sighting) ->
            val isGone = nowMillis - sighting.atMillis >= GONE_AFTER_MILLIS
            NearbyRing(address, sighting.name, if (isGone) Closeness.GONE else closeness(sighting.signal), sighting.isRing)
        }

    private fun closeness(signal: Double) =
        when {
            signal >= -50 -> Closeness.TOUCHING
            signal >= -70 -> Closeness.NEAR
            else -> Closeness.FAR
        }

    private companion object {
        const val SMOOTHING = 0.4

        /** Generous, because rings advertise only now and then. */
        const val GONE_AFTER_MILLIS = 20_000L
    }
}
