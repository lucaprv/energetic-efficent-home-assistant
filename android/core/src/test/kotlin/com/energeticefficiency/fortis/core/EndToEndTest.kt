package com.energeticefficiency.fortis.core

import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Talks to the integration's Python fake inverter over real sockets (skipped when python3 is missing). */
class EndToEndTest {
    private val root = File(System.getProperty("fortis.repoRoot") ?: "../..")

    private fun <T> withServer(kind: String, vararg extra: String, block: (Int) -> T): T? {
        val script = File(root, "android/tools/fake_inverter_server.py")
        val process = try {
            ProcessBuilder(listOf("python3", "-I", script.path, kind) + extra).redirectErrorStream(true).start()
        } catch (e: java.io.IOException) {
            println("python3 not available, skipping: $e")
            return null
        }
        try {
            val line = process.inputStream.bufferedReader().readLine() ?: error("fake inverter did not start")
            if (!line.startsWith("PORT ")) {
                println("fake inverter unavailable, skipping: $line")
                return null
            }
            return block(line.removePrefix("PORT ").trim().toInt())
        } finally {
            process.destroy()
            process.waitFor(5, TimeUnit.SECONDS)
        }
    }

    private fun check(kind: TransportKind, server: String, vararg extra: String) {
        withServer(server, *extra) { port ->
            runBlocking {
                val config = ConnectionConfig(kind, "127.0.0.1", port, loggerSerial = 2712345678L, timeoutMs = 3000)
                val client = FortisClient(Transport.create(config), controls = true)
                val id = client.identify()
                assertEquals("AF6K-SLP", id.modelName)
                assertEquals(201, id.inverterType)
                assertEquals(6000L, id.ratedPower)
                assertEquals("A62SLP1234567890", id.serial)
                assertEquals("102.03", id.firmware["master"])
                assertEquals(true, client.typeMatches())
                val data = client.poll()
                assertEquals(2450L, data["pv_power"])
                assertEquals(-350L, data["grid_power"])
                assertEquals(1530L, data["load_power"])
                assertEquals(67L, data["battery_soc"])
                assertEquals(-1229L, data["battery_power"])
                assertEquals("Charging", data["battery_state"])
                assertEquals("On grid", data["running_state"])
                assertEquals(12.3, data["today_production"])
                assertEquals(-1.5, data["inverter_temperature"])
                assertTrue((data["faults"] as List<*>).any { it.toString().startsWith("C01") })
                assertEquals("Self use", data["ems_mode"])
                assertEquals(80.0, client.write("ac_charge_max_soc", 80))
                assertEquals(true, client.write("timed_ac_charge_enable", true))
                client.close()
            }
        }
    }

    @Test fun solarman() = check(TransportKind.SOLARMAN, "solarman")
    @Test fun solarmanWithHeartbeats() = check(TransportKind.SOLARMAN, "solarman", "--heartbeat")
    @Test fun modbusTcp() = check(TransportKind.MODBUS_TCP, "modbus_tcp")
    @Test fun rtuOverTcp() = check(TransportKind.RTU_OVER_TCP, "rtu_over_tcp")
}
