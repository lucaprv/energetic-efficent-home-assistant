package com.energeticefficiency.fortis.core

import java.time.LocalTime

/** Kinds of notification the user can turn on or off. */
enum class AlarmType(val title: String, val description: String, val defaultOn: Boolean) {
    FAULTS("Guasti e allarmi dell'inverter", "Un nuovo codice di guasto o di allarme è attivo sull'inverter.", true),
    OFFLINE("Impianto non raggiungibile", "L'app non riesce più a leggere i dati (inverter o Home Assistant).", true),
    GRID_LOSS("Mancanza di rete", "L'inverter è passato al funzionamento in isola, in gestione blackout o in guasto.", true),
    BATTERY_LOW("Batteria scarica", "La carica della batteria è scesa sotto la soglia scelta.", true),
    TEMPERATURE("Temperatura inverter alta", "La temperatura dell'inverter ha superato la soglia scelta.", true),
    GRID_IMPORT("Prelievo elevato dalla rete", "La potenza presa dalla rete ha superato la soglia scelta.", false),
    NO_PRODUCTION("Nessuna produzione di giorno", "Il fotovoltaico è fermo tra le 11 e le 14.", false),
    BATTERY_FULL("Batteria carica", "La batteria ha raggiunto il 100%.", false),
}

data class AlarmSettings(
    val enabled: Set<AlarmType> = AlarmType.entries.filter { it.defaultOn }.toSet(),
    val batteryLowSoc: Int = 15,
    val temperatureMax: Int = 65,
    val gridImportMaxW: Int = 3000,
)

/** An active condition. [key] identifies it, so the same condition is notified once until it clears. */
data class Alarm(val type: AlarmType, val key: String, val title: String, val text: String)

object AlarmRules {
    private val GRID_LOSS_STATES = setOf("Off grid", "Power failure handling", "Grid to off-grid", "Fault")

    /**
     * Conditions active now. [data] is null when the read failed; [failures] counts consecutive failed reads.
     */
    fun evaluate(
        data: Map<String, Any?>?,
        settings: AlarmSettings,
        now: LocalTime = LocalTime.now(),
        failures: Int = 0,
        error: String? = null,
    ): List<Alarm> {
        val on = settings.enabled
        val out = mutableListOf<Alarm>()
        if (data == null) {
            if (AlarmType.OFFLINE in on && failures >= 2) {
                out += Alarm(AlarmType.OFFLINE, "OFFLINE", "Impianto non raggiungibile", error ?: "Non riesco a leggere i dati dell'inverter.")
            }
            return out
        }
        fun n(k: String) = (data[k] as? Number)?.toDouble()

        if (AlarmType.FAULTS in on) {
            (data["faults"] as? List<*>)?.map { it.toString() }?.forEach { fault ->
                val code = fault.substringBefore(' ')
                out += Alarm(AlarmType.FAULTS, "FAULT:$code", "Allarme inverter $code", fault)
            }
        }
        val running = data["running_state"] as? String
        if (AlarmType.GRID_LOSS in on && running in GRID_LOSS_STATES) {
            val text = when (running) {
                "Off grid" -> "L'inverter funziona in isola: la rete elettrica non è disponibile."
                "Power failure handling" -> "L'inverter sta gestendo una mancanza di rete."
                "Fault" -> "L'inverter è in stato di guasto."
                else -> "L'inverter sta passando al funzionamento in isola."
            }
            out += Alarm(AlarmType.GRID_LOSS, "GRID_LOSS", "Mancanza di rete", text)
        }
        val soc = n("battery_soc")
        if (AlarmType.BATTERY_LOW in on && soc != null && soc <= settings.batteryLowSoc && data["battery_state"] != "No battery") {
            out += Alarm(AlarmType.BATTERY_LOW, "BATTERY_LOW", "Batteria scarica", "Carica della batteria al ${soc.toInt()}%.")
        }
        if (AlarmType.BATTERY_FULL in on && soc != null && soc >= 100) {
            out += Alarm(AlarmType.BATTERY_FULL, "BATTERY_FULL", "Batteria carica", "La batteria ha raggiunto il 100%.")
        }
        val temp = n("inverter_temperature")
        if (AlarmType.TEMPERATURE in on && temp != null && temp >= settings.temperatureMax) {
            out += Alarm(AlarmType.TEMPERATURE, "TEMPERATURE", "Temperatura inverter alta", "L'inverter è a ${"%.1f".format(temp)} °C.")
        }
        val grid = n("grid_power")
        if (AlarmType.GRID_IMPORT in on && grid != null && -grid >= settings.gridImportMaxW) {
            out += Alarm(AlarmType.GRID_IMPORT, "GRID_IMPORT", "Prelievo elevato dalla rete", "Stai prelevando ${(-grid).toInt()} W dalla rete.")
        }
        val pv = n("pv_power")
        if (AlarmType.NO_PRODUCTION in on && pv != null && pv < 10 && now >= LocalTime.of(11, 0) && now <= LocalTime.of(14, 0)) {
            out += Alarm(AlarmType.NO_PRODUCTION, "NO_PRODUCTION", "Fotovoltaico fermo", "A quest'ora il fotovoltaico non sta producendo.")
        }
        return out
    }

    /** Alarms to notify now: active ones that were not active at the previous check. */
    fun newAlarms(active: List<Alarm>, previousKeys: Set<String>): List<Alarm> = active.filter { it.key !in previousKeys }
}
