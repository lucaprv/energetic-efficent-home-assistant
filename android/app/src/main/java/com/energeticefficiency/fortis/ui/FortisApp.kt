package com.energeticefficiency.fortis.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TableRows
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.energeticefficiency.fortis.AppViewModel
import com.energeticefficiency.fortis.ConnState
import com.energeticefficiency.fortis.UiState
import com.energeticefficiency.fortis.Via
import com.energeticefficiency.fortis.core.DataSource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class Tab(val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("Casa", Icons.Filled.Home),
    Tab("Flusso", Icons.Filled.Dashboard),
    Tab("Statistiche", Icons.Filled.Insights),
    Tab("Dati", Icons.Filled.TableRows),
    Tab("Dispositivo", Icons.Filled.Info),
)

@Composable
fun FortisApp(vm: AppViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    when {
        state.locked -> LockScreen(onUnlock = vm::unlock)
        state.editingSettings -> SetupScreen(state, onSave = vm::saveAndConnect, onDiscover = vm::discover, onCancel = vm::cancelEdit)
        settingsPage != null -> SettingsHost(vm, state, settingsPage!!, onPage = { settingsPage = it }, onClose = { settingsPage = null })
        else -> MainScaffold(state, vm, onRefresh = vm::refresh, onSettings = { settingsPage = SettingsPage.MENU }, onConnection = vm::editSettings)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScaffold(state: UiState, vm: AppViewModel, onRefresh: () -> Unit, onSettings: () -> Unit, onConnection: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(state.identity?.modelName ?: "Fortis Inverter", style = MaterialTheme.typography.titleLarge)
                        Text(statusLine(state), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !state.refreshing) {
                        if (state.refreshing) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = "Aggiorna")
                        }
                    }
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Impostazioni") }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                TABS.forEachIndexed { index, t ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (tab) {
            0 -> HomeScreen(state, modifier)
            1 -> DashboardScreen(state, modifier)
            2 -> StatsScreen(state, store = vm::history, modifier)
            3 -> DataScreen(state, modifier)
            else -> DeviceScreen(state, onConnection, modifier)
        }
    }
}

private fun statusLine(state: UiState): String {
    val time = state.lastUpdate?.let { SimpleDateFormat("HH:mm:ss", Locale.ITALY).format(Date(it)) }
    return when (state.conn) {
        ConnState.Idle -> "In attesa"
        ConnState.Connecting -> connectingText(state)
        ConnState.Connected -> when (state.via) {
            Via.DEMO -> "Modalità demo · dati simulati · $time"
            Via.HOME_ASSISTANT -> "Via Home Assistant · aggiornato alle $time"
            else -> "In casa · aggiornato alle $time"
        }
        is ConnState.Error -> if (time != null) "Errore di comunicazione · ultimo dato alle $time" else "Non collegato"
    }
}

fun connectingText(state: UiState): String {
    val c = state.config
    return when {
        c.demo -> "Avvio della demo…"
        c.source == DataSource.HOME_ASSISTANT -> "Connessione a Home Assistant…"
        c.source == DataSource.AUTO -> "Connessione all'inverter o a Home Assistant…"
        else -> "Connessione a ${c.host}:${c.port}…"
    }
}
