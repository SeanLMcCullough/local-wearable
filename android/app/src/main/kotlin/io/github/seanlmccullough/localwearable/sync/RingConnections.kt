package io.github.seanlmccullough.localwearable.sync

/** Opens connections to rings. */
fun interface RingConnections {
    /** @throws java.io.IOException if the ring can't be reached */
    suspend fun connect(address: String): RingLink
}
