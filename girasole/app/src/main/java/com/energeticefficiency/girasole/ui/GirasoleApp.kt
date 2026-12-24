package com.energeticefficiency.girasole.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.SolarPower
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.energeticefficiency.girasole.PlantState
import com.energeticefficiency.girasole.PlantViewModel
import com.energeticefficiency.girasole.Via
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GirasoleApp(vm: PlantViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    if (!state.registered || editing) {
        BackHandler(enabled = state.registered) { editing = false }
        SetupScreen(
            state, vm,
            onDone = { config, plant -> vm.register(config, plant); editing = false },
            onCancel = if (state.registered) ({ editing = false }) else null,
        )
    } else {
        Main(state, vm, onSettings = { editing = true })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Main(state: PlantState, vm: PlantViewModel, onSettings: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(
        "Impianto" to Icons.Filled.SolarPower,
        "Grafici" to Icons.Filled.ShowChart,
        "Meteo" to Icons.Filled.WbSunny,
        "Inverter" to Icons.Filled.Tune,
        "Allarmi" to Icons.Filled.Notifications,
    )
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(state.plant.name, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        Text(status(state), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    IconButton(onClick = vm::refresh, enabled = !state.refreshing) {
                        if (state.refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Filled.Refresh, contentDescription = "Aggiorna")
                    }
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Impostazioni") }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(icon, null) }, label = { Text(label) })
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (tab) {
            0 -> HomeTab(state, vm::history, onAlarms = { tab = 4 }, modifier)
            1 -> ChartsTab(state, vm::history, modifier)
            2 -> WeatherTab(state, onSettings, modifier)
            3 -> InverterTab(state, modifier)
            else -> AlarmsTab(state, modifier)
        }
    }
}

private fun status(state: PlantState): String {
    val time = state.lastUpdate?.let { SimpleDateFormat("HH:mm:ss", Locale.ITALY).format(Date(it)) }
    return when {
        state.error != null -> if (time == null) "Non collegato" else "Non collegato · ultimo dato alle $time"
        time == null -> "Collegamento in corso…"
        else -> when (state.via) {
            Via.DEMO -> "Demo · dati simulati · $time"
            Via.REMOTE -> "Da remoto · $time"
            Via.HOME_ASSISTANT -> "Via Home Assistant · $time"
            else -> "In casa · $time"
        }
    }
}
