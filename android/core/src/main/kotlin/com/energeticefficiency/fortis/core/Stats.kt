package com.energeticefficiency.fortis.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.math.max

/** Energy of one day, in kWh (power peaks in W, state of charge in %). */
data class DaySummary(
    val date: LocalDate,
    val pv: Double,
    val load: Double,
    val gridImport: Double,
    val gridExport: Double,
    val charge: Double,
    val discharge: Double,
    val maxPv: Double = 0.0,
    val minSoc: Double? = null,
    val maxSoc: Double? = null,
)

/** One instant of the power flow (W, SOC in %). grid > 0 = export, battery > 0 = discharge. */
data class PowerSample(
    val time: LocalDateTime,
    val pv: Double,
    val load: Double,
    val battery: Double,
    val grid: Double,
    val soc: Double?,
)

/** Factors used to turn energy into money and environmental figures. */
data class StatsSettings(
    /** Price paid for energy taken from the grid, €/kWh. */
    val buyPrice: Double = 0.25,
    /** Price received for energy fed into the grid, €/kWh. */
    val sellPrice: Double = 0.10,
    /** CO2 emitted by the grid per kWh, kg/kWh (indicative Italian value, editable). */
    val co2PerKwh: Double = 0.25,
    /** Usable battery capacity in kWh (0 = unknown). */
    val batteryKwh: Double = 0.0,
)

/** Energy totals of a period, with the derived figures shown by the statistics screen. */
data class EnergyTotals(
    val pv: Double = 0.0,
    val load: Double = 0.0,
    val gridImport: Double = 0.0,
    val gridExport: Double = 0.0,
    val charge: Double = 0.0,
    val discharge: Double = 0.0,
    val days: Int = 0,
) {
    operator fun plus(o: EnergyTotals) = EnergyTotals(
        pv + o.pv, load + o.load, gridImport + o.gridImport, gridExport + o.gridExport,
        charge + o.charge, discharge + o.discharge, days + o.days,
    )

    /** Share of the PV production used on site (house or battery), 0..1. */
    val selfConsumption: Double? get() = if (pv > 0) ((pv - gridExport) / pv).coerceIn(0.0, 1.0) else null

    /** Share of the house consumption not taken from the grid, 0..1. */
    val selfSufficiency: Double? get() = if (load > 0) ((load - gridImport) / load).coerceIn(0.0, 1.0) else null

    /** Energy out of the battery / energy into it, 0..1. */
    val batteryEfficiency: Double? get() = if (charge > 0.5) (discharge / charge).coerceIn(0.0, 1.0) else null

    /** (house + export + battery charge) / (PV + import + battery discharge): losses of the whole system, 0..1. */
    val systemEfficiency: Double?
        get() {
            val input = pv + gridImport + discharge
            return if (input > 0.5) ((load + gridExport + charge) / input).coerceIn(0.0, 1.0) else null
        }

    /** PV energy used on site. */
    val selfConsumed: Double get() = max(0.0, pv - gridExport)

    /** Money saved (energy not bought) plus money earned (energy sold), €. */
    fun savings(s: StatsSettings) = selfConsumed * s.buyPrice + gridExport * s.sellPrice

    /** Energy that would have been bought without the system, €. */
    fun costWithout(s: StatsSettings) = load * s.buyPrice

    /** Energy actually bought, €. */
    fun cost(s: StatsSettings) = gridImport * s.buyPrice

    /** CO2 avoided by the PV production, kg. */
    fun co2Avoided(s: StatsSettings) = pv * s.co2PerKwh

    /** Trees needed to absorb the same CO2 in a year (about 22 kg each). */
    fun trees(s: StatsSettings) = co2Avoided(s) / 22.0

    /** Oil equivalent saved, kg (0.187 toe per MWh). */
    fun oilSavedKg() = pv * 0.187

    /** Full battery cycles: energy discharged / capacity. */
    fun batteryCycles(s: StatsSettings) = if (s.batteryKwh > 0) discharge / s.batteryKwh else null

    companion object {
        fun of(d: DaySummary) = EnergyTotals(d.pv, d.load, d.gridImport, d.gridExport, d.charge, d.discharge, 1)
        fun of(days: Iterable<DaySummary>) = days.fold(EnergyTotals()) { acc, d -> acc + of(d) }

        /** Lifetime totals from the inverter's own counters (total_* values, kWh). */
        fun lifetime(data: Map<String, Any?>): EnergyTotals? {
            fun n(k: String) = (data[k] as? Number)?.toDouble()
            val pv = n("total_production") ?: return null
            return EnergyTotals(
                pv = pv, load = n("total_load") ?: 0.0, gridImport = n("total_import") ?: 0.0,
                gridExport = n("total_export") ?: 0.0, charge = n("total_battery_charge") ?: 0.0,
                discharge = n("total_battery_discharge") ?: 0.0,
            )
        }

        /** Today's totals from the inverter's daily counters (today_* values, kWh). */
        fun today(data: Map<String, Any?>): EnergyTotals? {
            fun n(k: String) = (data[k] as? Number)?.toDouble()
            val pv = n("today_production") ?: return null
            return EnergyTotals(
                pv = pv, load = n("today_load") ?: 0.0, gridImport = n("today_import") ?: 0.0,
                gridExport = n("today_export") ?: 0.0, charge = n("today_battery_charge") ?: 0.0,
                discharge = n("today_battery_discharge") ?: 0.0, days = 1,
            )
        }

        /** Monthly totals, oldest first. */
        fun byMonth(days: List<DaySummary>): List<Pair<YearMonth, EnergyTotals>> =
            days.groupBy { YearMonth.from(it.date) }.toSortedMap().map { (m, d) -> m to of(d) }
    }
}

/** Battery usable energy from the registers: capacity (Ah) x nominal 51.2 V. */
fun batteryKwh(data: Map<String, Any?>): Double? {
    val ah = (data["battery_capacity"] as? Number)?.toDouble() ?: return null
    return if (ah > 0) ah * 51.2 / 1000 else null
}
