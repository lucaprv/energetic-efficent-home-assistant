package com.energeticefficiency.girasole.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.energeticefficiency.fortis.Format
import com.energeticefficiency.fortis.Labels
import com.energeticefficiency.fortis.core.EnergyTotals
import com.energeticefficiency.fortis.core.Profile
import com.energeticefficiency.girasole.BuildConfig
import com.energeticefficiency.girasole.PlantState

private val SHOWN = listOf("PV", "Grid", "Battery", "Status")

@Composable
fun InverterTab(state: PlantState, modifier: Modifier) = Page(modifier) {
    val profile = remember { Profile.loadResource() }
    state.error?.let { Panel("Inverter non raggiungibile", MaterialTheme.colorScheme.errorContainer) { Text(it) } }
    val faults = (state.data["faults"] as? List<*>).orEmpty()
    if (faults.isNotEmpty()) {
        Panel("Guasti attivi", MaterialTheme.colorScheme.errorContainer) { faults.forEach { Text(it.toString()) } }
    }
    state.identity?.let { id ->
        Panel(id.modelName ?: "Inverter") {
            Line("Tipo", id.kind)
            id.ratedPower?.let { Line("Potenza nominale", Format.power(it)) }
            id.serial?.let { Line("Numero di serie", it) }
            id.firmware["master"]?.let { Line("Firmware", it) }
            if (state.typeMismatch) Note("Questo modello non è un ibrido monofase: alcuni valori possono essere sbagliati.", MaterialTheme.colorScheme.error)
        }
    }
    SHOWN.forEach { group ->
        val rows = profile.items.filter { it.group == group && !it.writable && it.key != "faults" && state.data[it.key] != null }
        if (rows.isNotEmpty()) {
            Panel(Labels.group(group)) { rows.forEach { Line(Labels.name(it), Format.value(it, state.data[it.key])) } }
        }
    }
    EnergyTotals.lifetime(state.data)?.let { t ->
        Panel("Dall'installazione") {
            Line("Prodotta", Format.energy(t.pv))
            Line("Consumata", Format.energy(t.load))
            Line("Immessa in rete", Format.energy(t.gridExport))
            Line("Prelevata dalla rete", Format.energy(t.gridImport))
        }
    }
    Note("Girasole FV ${BuildConfig.VERSION_NAME} · sola lettura: l'app non modifica le impostazioni dell'inverter.")
}
