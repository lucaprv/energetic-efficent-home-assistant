package com.energeticefficiency.girasole.domain

import com.energeticefficiency.fortis.core.PowerSample
import java.util.Locale

/** Mean power of each 5-minute slot. Slots without readings are left out. */
fun fiveMinutes(samples: List<PowerSample>): List<PowerSample> =
    samples.groupBy { it.time.toLocalDate() to (it.time.hour * 60 + it.time.minute) / 5 }
        .map { (slot, s) ->
            val soc = s.mapNotNull { it.soc }
            PowerSample(
                time = slot.first.atStartOfDay().plusMinutes(slot.second * 5L),
                pv = s.map { it.pv }.average(),
                load = s.map { it.load }.average(),
                battery = s.map { it.battery }.average(),
                grid = s.map { it.grid }.average(),
                soc = if (soc.isEmpty()) null else soc.average(),
            )
        }
        .sortedBy { it.time }

/** What to do right now to use more of the solar energy. */
data class Advice(val title: String, val text: String, val good: Boolean)

/** grid > 0 = export, battery > 0 = discharge (W), as in the inverter registers. */
fun advise(pv: Double, load: Double, grid: Double, battery: Double, soc: Double?): Advice? {
    fun kw(w: Double) = String.format(Locale.ITALY, "%.1f kW", w / 1000)
    return when {
        grid >= 500 -> Advice(
            "È il momento di consumare",
            "Stai cedendo ${kw(grid)} alla rete. Se devi avviare lavatrice, lavastoviglie o boiler, fallo adesso.",
            true,
        )
        battery <= -800 && pv > load && grid > -100 -> Advice(
            "C'è sole in più",
            "La batteria si sta caricando con ${kw(-battery)}. Puoi usare un elettrodomestico senza prelevare dalla rete.",
            true,
        )
        grid <= -500 && pv < 200 -> Advice(
            "Stai comprando energia",
            "Prelevi ${kw(-grid)} dalla rete e il sole non copre i consumi. Se puoi, rimanda gli elettrodomestici alle ore di sole.",
            false,
        )
        grid <= -500 -> Advice(
            "I consumi superano il sole",
            "Prelevi ${kw(-grid)} dalla rete. Evita di accendere altri elettrodomestici insieme.",
            false,
        )
        battery >= 100 && soc != null && soc <= 25 -> Advice(
            "Batteria quasi scarica",
            "Resta il ${soc.toInt()}% di carica. Quando finisce la casa userà la rete.",
            false,
        )
        else -> null
    }
}
