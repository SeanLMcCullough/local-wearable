package io.github.seanlmccullough.localwearable.ble

enum class Closeness {
    TOUCHING,
    NEAR,
    FAR,
}

data class NearbyRing(
    val address: String,
    val name: String,
    val closeness: Closeness,
)

/**
 * Orders rings by signal strength, closest first. Rings can share a name, so holding one
 * against the phone is how people tell theirs apart.
 */
class NearbyRings {
    private class Sighting(
        val name: String,
        val signal: Double,
        val atMillis: Long,
    )

    private val sightings = mutableMapOf<String, Sighting>()

    fun add(
        address: String,
        name: String,
        rssi: Int,
        atMillis: Long,
    ) {
        // Smoothed, because single readings jump around enough to reorder the list constantly.
        val previous = sightings[address]?.takeIf { atMillis - it.atMillis < FORGET_AFTER_MILLIS }?.signal ?: rssi.toDouble()
        sightings[address] = Sighting(name, previous + SMOOTHING * (rssi - previous), atMillis)
    }

    fun closestFirst(nowMillis: Long): List<NearbyRing> =
        sightings
            .filterValues { nowMillis - it.atMillis < FORGET_AFTER_MILLIS }
            .entries
            .sortedByDescending { it.value.signal }
            .map { (address, sighting) -> NearbyRing(address, sighting.name, closeness(sighting.signal)) }

    private fun closeness(signal: Double) =
        when {
            signal >= -50 -> Closeness.TOUCHING
            signal >= -70 -> Closeness.NEAR
            else -> Closeness.FAR
        }

    private companion object {
        const val SMOOTHING = 0.4

        /** Generous, because rings advertise only now and then. */
        const val FORGET_AFTER_MILLIS = 20_000L
    }
}
