package com.energeticefficiency.fortis.core

import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AlarmsTest {
    private val all = AlarmSettings(enabled = AlarmType.entries.toSet())

    @Test
    fun detectsConditions() {
        val data = mapOf(
            "faults" to listOf("C01 GridLossFault", "B03 BatOverTemp"),
            "running_state" to "Off grid",
            "battery_soc" to 12L,
            "battery_state" to "Discharging",
            "inverter_temperature" to 70.5,
            "grid_power" to -3500L,
            "pv_power" to 0L,
        )
        val alarms = AlarmRules.evaluate(data, all, LocalTime.NOON)
        val keys = alarms.map { it.key }.toSet()
        assertEquals(setOf("FAULT:C01", "FAULT:B03", "GRID_LOSS", "BATTERY_LOW", "TEMPERATURE", "GRID_IMPORT", "NO_PRODUCTION"), keys)
        assertTrue(AlarmRules.newAlarms(alarms, setOf("FAULT:C01", "GRID_LOSS")).none { it.key == "FAULT:C01" })
    }

    @Test
    fun respectsSettings() {
        val data = mapOf("battery_soc" to 12L, "pv_power" to 0L, "faults" to emptyList<String>())
        assertEquals(listOf("BATTERY_LOW"), AlarmRules.evaluate(data, AlarmSettings(), LocalTime.NOON).map { it.key })
        assertTrue(AlarmRules.evaluate(data, AlarmSettings(batteryLowSoc = 10), LocalTime.NOON).isEmpty())
        assertTrue(AlarmRules.evaluate(data, all, LocalTime.of(20, 0)).none { it.type == AlarmType.NO_PRODUCTION })
    }

    @Test
    fun offlineAfterTwoFailures() {
        assertTrue(AlarmRules.evaluate(null, all, failures = 1).isEmpty())
        assertEquals("OFFLINE", AlarmRules.evaluate(null, all, failures = 2).single().key)
    }
}
