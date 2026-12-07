package com.energeticefficiency.fortis.core

import kotlinx.coroutines.runBlocking
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DemoTest {
    private fun read(at: LocalDateTime): Map<String, Any?> = runBlocking {
        val client = FortisClient(DemoTransport(now = { at }, seed = 1))
        val id = client.identify()
        assertEquals("FRT-6M-SLP", id.modelName)
        assertEquals(true, client.typeMatches())
        client.poll()
    }

    private fun Map<String, Any?>.n(k: String) = (this[k] as Number).toDouble()

    @Test
    fun middayHasSunAndCharging() {
        val d = read(LocalDateTime.of(2026, 6, 10, 12, 30))
        assertTrue(d.n("pv_power") > 1000, "pv ${d["pv_power"]}")
        assertTrue(d.n("today_production") > 3, "today ${d["today_production"]}")
        assertEquals("On grid", d["running_state"])
        // energy balance: pv + battery - load = grid (within rounding)
        val balance = d.n("pv_power") + d.n("battery_power") - d.n("load_power") - d.n("grid_power")
        assertTrue(abs(balance) < 5, "balance $balance")
        assertTrue(d.n("battery_soc") in 0.0..100.0)
    }

    @Test
    fun nightHasNoSun() {
        val d = read(LocalDateTime.of(2026, 6, 10, 23, 0))
        assertEquals(0L, d["pv_power"])
        assertTrue(d.n("load_power") > 200)
        assertTrue(d.n("today_load") > 5, "today load ${d["today_load"]}")
    }

    @Test
    fun valuesMoveOverTime() = runBlocking {
        var t = LocalDateTime.of(2026, 6, 10, 10, 0)
        val client = FortisClient(DemoTransport(now = { t }, seed = 2))
        val first = client.poll(force = true)
        t = t.plusMinutes(30)
        val second = client.poll(force = true)
        assertTrue((second["today_production"] as Double) > (first["today_production"] as Double))
    }
}

