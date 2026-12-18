package io.github.seanlmccullough.localwearable.homeassistant

import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Trying again won't help until the person changes something. */
class HomeAssistantRefused(
    message: String,
) : Exception(message)

/** Other failures are [IOException]s, which are worth retrying. */
class HomeAssistantClient {
    /** Checks the address and token, and returns whose account it is. */
    suspend fun owner(login: Login): String =
        try {
            JSONObject(request(login, "status", body = null)).getString("owner")
        } catch (_: JSONException) {
            throw HomeAssistantRefused("That address isn't Home Assistant.")
        }

    /** Returns how many were accepted. An older integration skips kinds it doesn't know. */
    suspend fun upload(
        login: Login,
        ring: Ring,
        readings: List<Reading>,
        energy: List<EnergyUse> = emptyList(),
    ): Int = JSONObject(request(login, "ingest", uploadBody(ring, readings, energy).toString())).optInt("accepted")

    private suspend fun request(
        login: Login,
        path: String,
        body: String?,
    ): String =
        withContext(Dispatchers.IO) {
            val connection = URL("${login.address}/api/local_wearable/$path").openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT_MILLIS
                connection.readTimeout = TIMEOUT_MILLIS
                connection.instanceFollowRedirects = false // A redirect could send the token elsewhere.
                connection.setRequestProperty("Authorization", "Bearer ${login.token}")
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toByteArray()) }
                }
                when (val status = connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        connection.inputStream.use { it.readBytes().decodeToString() }
                    }

                    HttpURLConnection.HTTP_UNAUTHORIZED -> {
                        throw HomeAssistantRefused("Home Assistant didn't accept the token.")
                    }

                    HttpURLConnection.HTTP_FORBIDDEN -> {
                        throw HomeAssistantRefused("Home Assistant blocked this phone.")
                    }

                    HttpURLConnection.HTTP_NOT_FOUND -> {
                        throw HomeAssistantRefused("Add the Local Wearable integration to Home Assistant first.")
                    }

                    in 300..399 -> {
                        throw HomeAssistantRefused("That address redirects elsewhere. Use the final address.")
                    }

                    in 400..499 -> {
                        throw HomeAssistantRefused("Home Assistant rejected the request ($status).")
                    }

                    else -> {
                        throw IOException("Home Assistant isn't ready ($status).")
                    }
                }
            } finally {
                connection.disconnect()
            }
        }

    private companion object {
        const val TIMEOUT_MILLIS = 30_000
    }
}

internal fun uploadBody(
    ring: Ring,
    readings: List<Reading>,
    energy: List<EnergyUse> = emptyList(),
): JSONObject {
    val ringJson =
        JSONObject()
            .put("address", ring.address)
            .put("firmware", ring.firmware ?: JSONObject.NULL)
            .put("battery", ring.batteryPercent ?: JSONObject.NULL)
            .put("last_sync", ring.lastSyncedAt ?: JSONObject.NULL)
    val readingsJson =
        JSONArray(
            readings.map {
                JSONObject().put("metric", it.metric.name.lowercase()).put("at", it.at).put("value", it.value)
            } +
                energy.map {
                    JSONObject().put("metric", "active_energy").put("at", it.at).put("value", it.kilojoules)
                },
        )
    return JSONObject().put("ring", ringJson).put("readings", readingsJson)
}
