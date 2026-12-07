package com.energeticefficiency.fortis.core

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class HomeAssistantTest {
    private val template = """
        {"device": {"name": "Fortis", "model": "AF6K-SLP", "serial": "A62SLP1234567890", "model_id": "201", "sw": "102.03", "hw": "1.00"},
         "entities": [
          ["sensor.fortis_pv_power", "2450", "Fortis PV power", "W", null],
          ["sensor.fortis_pv1_power", "1574", "Fortis PV1 power", "W", null],
          ["sensor.fortis_grid_power", "-0.35", "Fortis Grid power", "kW", null],
          ["sensor.fortis_load_power", "1530", "Fortis Load power", "W", null],
          ["sensor.fortis_battery_soc", "67", "Fortis Battery SOC", "%", null],
          ["sensor.fortis_battery_power", "-1229", "Fortis Battery power", "W", null],
          ["sensor.fortis_battery_state", "Charging", "Fortis Battery state", "", null],
          ["sensor.fortis_today_pv_production", "12.3", "Fortis Today PV production", "kWh", null],
          ["sensor.fortis_inverter_temperature", "-1.5", "Fortis Inverter temperature", "°C", null],
          ["sensor.fortis_faults_and_alarms", "C01 GridLossFault", "Fortis Faults and alarms", "", ["C01 GridLossFault"]],
          ["sensor.fortis_battery_capacity", "unavailable", "Fortis Battery capacity", "Ah", null]
         ]}
    """.trimIndent()

    private fun states(): String {
        val rows = listOf(
            Triple("sensor.inverter_pv_power", "2450", "W"), Triple("sensor.inverter_grid_power", "-350", "W"),
            Triple("sensor.inverter_load_power", "1530", "W"), Triple("sensor.inverter_battery_soc", "67", "%"),
            Triple("sensor.inverter_battery_power", "-1229", "W"), Triple("sensor.inverter_running_state", "On grid", ""),
            Triple("sensor.other_device_power", "5", "W"), Triple("light.kitchen", "on", ""),
        )
        return rows.joinToString(",", "[", "]") { (id, st, u) ->
            """{"entity_id": "$id", "state": "$st", "attributes": {"unit_of_measurement": "$u", "friendly_name": "x"}}"""
        }
    }

    private fun fetcher(admin: Boolean = true, token: String = "good") = HttpFetcher { method, url, t, _ ->
        when {
            t != token -> 401 to """{"message": "Unauthorized"}"""
            url.endsWith("/api/") -> 200 to """{"message": "API running."}"""
            url.endsWith("/api/template") && method == "POST" -> if (admin) 200 to template else 401 to "Unauthorized"
            url.endsWith("/api/states") -> 200 to states()
            else -> 404 to ""
        }
    }

    @Test
    fun readsEntitiesWithTemplate() = runBlocking {
        val c = HomeAssistantClient("casa.example.org:8123/", "good", http = fetcher())
        val id = c.identify()
        assertEquals("AF6K-SLP", id.modelName)
        assertEquals(201, id.inverterType)
        assertEquals("102.03", id.firmware["master"])
        assertEquals(true, c.typeMatches())
        val d = c.poll()
        assertEquals(2450L, d["pv_power"])
        assertEquals(1574L, d["pv1_power"])
        assertEquals(-350L, d["grid_power"]) // kW converted to W
        assertEquals(67L, d["battery_soc"])
        assertEquals("Charging", d["battery_state"])
        assertEquals(12.3, d["today_production"])
        assertEquals(-1.5, d["inverter_temperature"])
        assertEquals(listOf("C01 GridLossFault"), d["faults"])
        assertTrue("battery_capacity" !in d)
    }

    @Test
    fun fallsBackToStatesWithoutAdmin() = runBlocking {
        val d = HomeAssistantClient("https://casa.example.org", "good", http = fetcher(admin = false)).poll()
        assertEquals(2450L, d["pv_power"])
        assertEquals(-350L, d["grid_power"])
        assertEquals("On grid", d["running_state"])
        assertEquals(6, d.size) // other_device_power and the light are ignored
    }

    @Test
    fun badTokenIsExplained() {
        val e = assertFailsWith<HomeAssistantException> {
            runBlocking { HomeAssistantClient("https://casa.example.org", "bad", http = fetcher()).poll() }
        }
        assertTrue(e.message!!.contains("Token"))
    }

    @Test
    fun realHttpRoundTrip() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val ok = ex.requestHeaders.getFirst("Authorization") == "Bearer good"
            val body = when {
                !ok -> "{}"
                ex.requestURI.path == "/api/" -> """{"message": "API running."}"""
                ex.requestURI.path == "/api/template" -> template
                else -> "[]"
            }.toByteArray()
            ex.sendResponseHeaders(if (ok) 200 else 401, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val c = HomeAssistantClient("http://127.0.0.1:${server.address.port}", "good")
            assertEquals(2450L, c.poll()["pv_power"])
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun slugs() {
        assertEquals("backup_eps_output", HomeAssistantClient.slug("Backup (EPS) output"))
        assertEquals("today_pv_production", HomeAssistantClient.slug("Today PV production"))
    }
}
