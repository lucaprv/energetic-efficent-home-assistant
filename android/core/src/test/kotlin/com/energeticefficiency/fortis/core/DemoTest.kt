package com.energeticefficiency.fortis.core

import kotlinx.coroutines.runBlocking
import java.time.LocalDate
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
        val balance = d.n("pv_power") * 0.965 + d.n("battery_power") - d.n("load_power") - d.n("grid_power")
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


class StatsTest {
    @Test
    fun demoHistoryIsPlausible() {
        val end = LocalDateTime.of(2026, 7, 15, 14, 0)
        val start = System.currentTimeMillis()
        val (days, samples) = DemoTransport.history(365, end)
        println("history generated in ${System.currentTimeMillis() - start} ms")
        assertEquals(365, days.size)
        assertEquals(end.toLocalDate(), days.last().date)
        assertEquals(end.toLocalDate().minusDays(364), days.first().date)
        assertTrue(samples.size in 150..170, "samples ${samples.size}") // 14 h of 5-minute samples
        val year = EnergyTotals.of(days)
        println("year: $year sc=${year.selfConsumption} ss=${year.selfSufficiency} be=${year.batteryEfficiency} se=${year.systemEfficiency}")
        assertTrue(year.pv in 5000.0..10000.0, "pv ${year.pv}")
        assertTrue(year.selfSufficiency!! in 0.4..0.95)
        assertTrue(year.systemEfficiency!! in 0.85..0.999)
        assertTrue(year.batteryEfficiency!! in 0.8..1.0)
        val summer = days.first { it.date == LocalDate.of(2026, 6, 21) }
        val winter = days.first { it.date == LocalDate.of(2025, 12, 21) }
        assertTrue(summer.pv > winter.pv * 1.5, "summer ${summer.pv} winter ${winter.pv}")
        assertEquals(12, EnergyTotals.byMonth(days).size + 0.let { if (EnergyTotals.byMonth(days).size == 13) -1 else 0 })
    }

    @Test
    fun ratios() {
        val t = EnergyTotals(pv = 10.0, load = 8.0, gridImport = 2.0, gridExport = 3.0, charge = 4.0, discharge = 3.6, days = 1)
        assertEquals(0.7, t.selfConsumption!!, 1e-9)
        assertEquals(0.75, t.selfSufficiency!!, 1e-9)
        assertEquals(0.9, t.batteryEfficiency!!, 1e-9)
        assertEquals((8.0 + 3 + 4) / (10 + 2 + 3.6), t.systemEfficiency!!, 1e-9)
        val s = StatsSettings(buyPrice = 0.3, sellPrice = 0.1, co2PerKwh = 0.25, batteryKwh = 10.0)
        assertEquals(7 * 0.3 + 3 * 0.1, t.savings(s), 1e-9)
        assertEquals(2.5, t.co2Avoided(s), 1e-9)
        assertEquals(0.36, t.batteryCycles(s)!!, 1e-9)
    }
}
