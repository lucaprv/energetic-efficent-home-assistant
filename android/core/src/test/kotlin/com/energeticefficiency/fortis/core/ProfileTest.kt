package com.energeticefficiency.fortis.core

import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProfileTest {
    private val profile = Profile.loadResource()

    @Test
    fun bundledProfileLoads() {
        assertEquals(200..299, profile.inverterTypes)
        assertTrue(profile.items.size > 80, "items: ${profile.items.size}")
        val grid = profile.byKey.getValue("grid_power")
        assertEquals("s32", grid.type)
        assertEquals(Modbus.READ_INPUT, grid.code)
        assertEquals("W", grid.unit)
        val ems = profile.byKey.getValue("ems_mode")
        assertEquals(Modbus.READ_HOLDING, ems.code)
        assertEquals("Self use", ems.lookup[0])
        assertEquals(0xAA, profile.byKey.getValue("battery_charge_discharge").on)
        assertEquals("Off", profile.byKey.getValue("battery_state").lookup[6])
        assertEquals(60, profile.byKey.getValue("today_production").interval)
        assertEquals(Platform.TIME, profile.byKey.getValue("ac_charge_1_start").platform)
        assertEquals("rated_power", profile.byKey.getValue("feed_in_limit").max)
    }

    @Test
    fun decoding() {
        val p = profile.byKey
        assertEquals(-350L, p.getValue("grid_power").decode(listOf(0xFFFF, 0xFEA2)))
        assertEquals(231.5, p.getValue("grid_voltage").decode(listOf(2315)))
        assertEquals(-23.5, p.getValue("battery_current").decode(listOf((-2350) and 0xFFFF)))
        assertEquals("Charging", p.getValue("battery_state").decode(listOf(4)))
        assertEquals(LocalTime.of(2, 30), p.getValue("ac_charge_1_start").decode(listOf(2 shl 8 or 30)))
        assertEquals(true, p.getValue("eps_enable").decode(listOf(0, 1 shl 3)))
        assertEquals(listOf("C01 GridLossFault"), Faults.decode(3008, listOf(0, 1)).take(1))
    }

    @Test
    fun encoding() {
        val p = profile.byKey
        assertEquals(listOf(0xFFFF, 0xFC18), p.getValue("battery_power_command").encode(-1000))
        assertEquals(listOf(500), p.getValue("ac_charge_power").encode(50))
        assertEquals(listOf(0, 1 or (1 shl 4)), p.getValue("timed_ac_charge_enable").encode(true, listOf(0, 1)))
        assertEquals(listOf(2), p.getValue("ems_mode").encode("Export first"))
    }

    @Test
    fun planGroupsReads() {
        val blocks = profile.plan(profile.items.filter { !it.writable })
        assertTrue(blocks.all { it.count <= 100 })
        assertTrue(blocks.size < 20, "blocks: ${blocks.size}")
    }
}
