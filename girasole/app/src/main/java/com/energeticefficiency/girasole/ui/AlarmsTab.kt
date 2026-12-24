package com.energeticefficiency.girasole.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.energeticefficiency.fortis.core.Alarm
import com.energeticefficiency.fortis.core.AlarmRules
import com.energeticefficiency.fortis.core.AlarmSettings
import com.energeticefficiency.girasole.PlantState

/** Conditions active at the last reading, with the same rules as the Fortis app. */
fun activeAlarms(state: PlantState): List<Alarm> = when {
    state.error != null -> AlarmRules.evaluate(null, AlarmSettings(), failures = 2, error = state.error)
    state.data.isEmpty() -> emptyList()
    else -> AlarmRules.evaluate(state.data, AlarmSettings())
}

@Composable
fun AlarmsTab(state: PlantState, modifier: Modifier) = Page(modifier) {
    val alarms = activeAlarms(state)
    if (alarms.isEmpty()) {
        Panel(if (state.data.isEmpty()) "In attesa dei dati" else "Nessun allarme attivo") {
            Text(if (state.data.isEmpty()) "Gli allarmi compaiono dopo la prima lettura." else "L'inverter non segnala guasti e i valori sono nella norma.")
        }
    }
    alarms.forEach { Panel(it.title, MaterialTheme.colorScheme.errorContainer) { Text(it.text) } }
    Note("L'elenco mostra la situazione all'ultima lettura. L'app non invia notifiche quando è chiusa.")
}
