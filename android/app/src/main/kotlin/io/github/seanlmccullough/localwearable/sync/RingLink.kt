package io.github.seanlmccullough.localwearable.sync

import kotlinx.coroutines.channels.ReceiveChannel
import localwearable.protocol.Command

/** An open connection to a ring. */
interface RingLink : AutoCloseable {
    /** Raw notifications. Closed with an [java.io.IOException] when the link drops. */
    val frames: ReceiveChannel<ByteArray>

    /** @throws java.io.IOException if the link has dropped */
    suspend fun send(command: Command)
}
