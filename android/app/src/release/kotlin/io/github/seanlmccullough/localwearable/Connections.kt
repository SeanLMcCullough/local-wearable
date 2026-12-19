package io.github.seanlmccullough.localwearable

import android.content.Context
import io.github.seanlmccullough.localwearable.ble.RingConnector
import io.github.seanlmccullough.localwearable.sync.RingConnections

internal fun ringConnections(
    context: Context,
    log: (String) -> Unit,
): RingConnections = RingConnector(context, log)
