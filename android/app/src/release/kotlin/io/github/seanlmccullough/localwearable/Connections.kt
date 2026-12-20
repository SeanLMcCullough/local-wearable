package io.github.seanlmccullough.localwearable

import android.content.Context
import io.github.seanlmccullough.localwearable.ble.NearbyRing
import io.github.seanlmccullough.localwearable.ble.RingConnector
import io.github.seanlmccullough.localwearable.ble.scanForRings
import io.github.seanlmccullough.localwearable.sync.RingConnections
import kotlinx.coroutines.flow.Flow

internal fun ringConnections(
    context: Context,
    log: (String) -> Unit,
): RingConnections = RingConnector(context, log)

internal fun nearbyRings(context: Context): Flow<List<NearbyRing>> = scanForRings(context)
