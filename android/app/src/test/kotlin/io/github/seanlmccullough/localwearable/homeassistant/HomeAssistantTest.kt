package io.github.seanlmccullough.localwearable.homeassistant

import com.sun.net.httpserver.HttpServer
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeAssistantTest {
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    private val login get() = Login("http://127.0.0.1:${server.address.port}", "secret-token")
    private val requests = mutableListOf<Pair<String?, String>>()

    private fun respond(
        status: Int,
        body: String,
        location: String? = null,
    ) {
        server.createContext("/") {
            requests += it.requestHeaders.getFirst("Authorization") to it.requestBody.readBytes().decodeToString()
            location?.let { to -> it.responseHeaders.add("Location", to) }
            it.sendResponseHeaders(status, body.length.toLong())
            it.responseBody.use { stream -> stream.write(body.toByteArray()) }
        }
        server.start()
    }

    @AfterTest
    fun stop() = server.stop(0)

    @Test
    fun `tidies addresses and insists on https`() {
        assertEquals("https://ha.example.com", parseAddress(" HA.example.com/lovelace/0 ", allowHttp = false))
        assertEquals("https://ha.example.com:8123", parseAddress("https://ha.example.com:8123/", allowHttp = false))
        assertNull(parseAddress("http://ha.example.com", allowHttp = false))
        assertEquals("http://10.0.2.2:8124", parseAddress("http://10.0.2.2:8124", allowHttp = true))
        for (bad in listOf("", "https://", "ftp://ha.example.com", "https://user:pass@ha.example.com", "two words")) {
            assertNull(parseAddress(bad, allowHttp = true), bad)
        }
    }

    @Test
    fun `sends readings with the token`() {
        respond(200, "{}")
        val ring = Ring("02:00:00:00:00:01", "Ring", batteryPercent = 75, id = 7)
        runBlocking { HomeAssistantClient().upload(login, ring, listOf(Reading(7, Metric.BLOOD_OXYGEN, 1_767_286_800, 98))) }
        val (authorization, body) = requests.single()
        assertEquals("Bearer secret-token", authorization)
        val json = JSONObject(body)
        assertEquals("02:00:00:00:00:01", json.getJSONObject("ring").getString("address"))
        assertTrue(json.getJSONObject("ring").isNull("firmware"))
        val reading = json.getJSONArray("readings").getJSONObject(0)
        assertEquals("blood_oxygen", reading.getString("metric"))
        assertEquals(1_767_286_800, reading.getLong("at"))
    }

    @Test
    fun `sends energy beside readings and reports what was accepted`() {
        respond(200, """{"accepted": 0}""")
        val ring = Ring("02:00:00:00:00:01", "Ring", id = 7)
        val accepted = runBlocking { HomeAssistantClient().upload(login, ring, emptyList(), listOf(EnergyUse(1_767_286_800, 42))) }
        assertEquals(0, accepted)
        val sent = JSONObject(requests.single().second).getJSONArray("readings").getJSONObject(0)
        assertEquals("active_energy", sent.getString("metric"))
        assertEquals(42, sent.getInt("value"))
    }

    @Test
    fun `energy is added up by quarter hour without losing any to rounding`() {
        // 6.276 kJ a quarter: rounding each one would give 24 for the hour instead of 25.
        val use = energyUse((0L until 60).associateWith { 0.1 }, minutesWithReadings = emptyList())
        assertEquals(listOf(0L, 900L, 1800L, 2700L), use.map { it.at })
        assertEquals(25, use.sumOf { it.kilojoules })
    }

    @Test
    fun `quarters with readings but no energy are sent as zero`() {
        assertEquals(listOf(EnergyUse(0, 0), EnergyUse(900, 4)), energyUse(mapOf(20L to 1.0), listOf(3L, 20L)))
    }

    @Test
    fun `a refused token is not worth retrying`() {
        respond(401, "")
        assertFailsWith<HomeAssistantRefused> { runBlocking { HomeAssistantClient().owner(login) } }
    }

    @Test
    fun `a busy server is worth retrying`() {
        respond(503, "")
        assertFailsWith<IOException> { runBlocking { HomeAssistantClient().owner(login) } }
    }

    @Test
    fun `never follows a redirect with the token`() {
        respond(302, "", location = "/elsewhere")
        assertFailsWith<HomeAssistantRefused> { runBlocking { HomeAssistantClient().owner(login) } }
        assertEquals(1, requests.size)
    }

    @Test
    fun `printing a login hides the token`() {
        assertFalse("secret-token" in login.toString())
    }
}
