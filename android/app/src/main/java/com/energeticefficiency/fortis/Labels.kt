package com.energeticefficiency.fortis

import com.energeticefficiency.fortis.core.Item
import java.time.LocalTime
import java.util.Locale
import kotlin.math.abs

/** Italian labels for the profile items (the YAML profile is in English). */
object Labels {
    private val IT = mapOf(
        "pv_power" to "Potenza fotovoltaico",
        "pv1_voltage" to "Tensione PV1", "pv1_current" to "Corrente PV1", "pv1_power" to "Potenza PV1",
        "pv2_voltage" to "Tensione PV2", "pv2_current" to "Corrente PV2", "pv2_power" to "Potenza PV2",
        "bus_voltage" to "Tensione bus", "insulation_resistance" to "Resistenza di isolamento",
        "leakage_current" to "Corrente di dispersione",
        "grid_voltage" to "Tensione rete", "inverter_current" to "Corrente inverter", "grid_frequency" to "Frequenza rete",
        "inverter_power" to "Potenza inverter", "inverter_reactive_power" to "Potenza reattiva inverter",
        "inverter_power_factor" to "Fattore di potenza", "inverter_apparent_power" to "Potenza apparente inverter",
        "grid_power" to "Potenza rete (+ immissione / − prelievo)", "grid_reactive_power" to "Potenza reattiva rete",
        "load_power" to "Consumo casa",
        "eps_voltage" to "Tensione backup", "eps_current" to "Corrente backup", "eps_frequency" to "Frequenza backup",
        "eps_power" to "Potenza backup", "eps_apparent_power" to "Potenza apparente backup",
        "gen_voltage" to "Tensione generatore", "gen_power" to "Potenza generatore",
        "battery_state" to "Stato batteria", "battery_temperature" to "Temperatura batteria",
        "battery_soc" to "Carica batteria (SOC)", "battery_soh" to "Salute batteria (SOH)",
        "battery_voltage" to "Tensione batteria", "battery_current" to "Corrente batteria (+ scarica)",
        "battery_power" to "Potenza batteria (+ scarica / − carica)",
        "running_state" to "Stato di funzionamento", "power_limit_mode" to "Motivo limitazione potenza",
        "inverter_temperature" to "Temperatura inverter", "transformer_temperature" to "Temperatura trasformatore",
        "temperature_1" to "Temperatura 1", "temperature_2" to "Temperatura 2", "faults" to "Guasti e allarmi",
        "today_export" to "Immessa in rete oggi", "today_import" to "Prelevata dalla rete oggi",
        "today_load" to "Consumo casa oggi", "today_production" to "Produzione FV oggi",
        "today_pv1_production" to "Produzione PV1 oggi", "today_pv2_production" to "Produzione PV2 oggi",
        "total_export" to "Immessa in rete totale", "total_import" to "Prelevata dalla rete totale",
        "total_load" to "Consumo casa totale", "total_production" to "Produzione FV totale",
        "today_eps_discharge" to "Energia backup oggi", "total_eps_discharge" to "Energia backup totale",
        "today_battery_charge" to "Carica batteria oggi", "today_battery_discharge" to "Scarica batteria oggi",
        "total_battery_charge" to "Carica batteria totale", "total_battery_discharge" to "Scarica batteria totale",
        "grid_code" to "Codice di rete", "battery_brand_reported" to "Marca batteria", "battery_type" to "Tipo batteria",
        "battery_capacity" to "Capacità batteria", "meter_type" to "Tipo contatore",
    )

    private val GROUPS = mapOf(
        "PV" to "Fotovoltaico", "Grid" to "Rete", "Backup" to "Backup (EPS)", "Battery" to "Batteria",
        "Status" to "Stato", "Energy" to "Energia", "Device info" to "Informazioni dispositivo",
    )

    private val VALUES = mapOf(
        // battery_state
        "No battery" to "Nessuna batteria", "Fault" to "Guasto", "Sleep" to "Riposo", "Start" to "Avvio",
        "Charging" to "In carica", "Discharging" to "In scarica", "Off" to "Spenta", "Wake up" to "Risveglio",
        // running_state
        "Initialising" to "Inizializzazione", "Standby" to "Standby", "Starting" to "Avvio", "On grid" to "In rete",
        "Off grid" to "Fuori rete (isola)", "Generator" to "Generatore", "Grid to off-grid" to "Passaggio a isola",
        "Off-grid to grid" to "Ritorno in rete", "Power failure handling" to "Gestione blackout", "Shutdown" to "Spento",
        "Upgrading" to "Aggiornamento", "Aging" to "Collaudo", "Open loop" to "Anello aperto",
        "Sampling calibration" to "Calibrazione",
        // battery_type / meter_type
        "Lithium" to "Litio", "Lead-acid" to "Piombo", "Simulated" to "Simulata", "No meter" to "Nessun contatore",
        "Meter" to "Contatore", "Dual meter" to "Doppio contatore", "Dual CT" to "Doppio CT",
    )

    fun name(item: Item) = IT[item.key] ?: item.name
    fun group(name: String) = GROUPS[name] ?: name
    fun value(text: String) = VALUES[text] ?: text
}

object Format {
    private val locale = Locale.ITALY

    /** "2,45 kW" or "850 W". */
    fun power(watts: Number?): String {
        if (watts == null) return "—"
        val w = watts.toDouble()
        return if (abs(w) >= 1000) String.format(locale, "%.2f kW", w / 1000) else String.format(locale, "%.0f W", w)
    }

    fun energy(kwh: Number?): String = if (kwh == null) "—" else String.format(locale, "%.1f kWh", kwh.toDouble())

    fun number(value: Number, unit: String?): String {
        val text = when (value) {
            is Double -> if (value == Math.floor(value) && abs(value) < 1e15) String.format(locale, "%.0f", value)
            else String.format(locale, "%s", value.toString().replace('.', ','))
            else -> value.toString()
        }
        return if (unit.isNullOrEmpty()) text else "$text $unit"
    }

    /** Any decoded profile value as text. */
    fun value(item: Item, value: Any?): String = when (value) {
        null -> "—"
        is Boolean -> if (value) "Sì" else "No"
        is LocalTime -> value.toString()
        is List<*> -> if (value.isEmpty()) "Nessuno" else value.joinToString("\n")
        is Number -> if (item.unit == "W") power(value) else number(value, item.unit)
        is String -> Labels.value(value)
        else -> value.toString()
    }
}
