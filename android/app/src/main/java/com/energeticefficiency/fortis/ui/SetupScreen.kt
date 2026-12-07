package com.energeticefficiency.fortis.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.energeticefficiency.fortis.UiState
import com.energeticefficiency.fortis.core.ConnectionConfig
import com.energeticefficiency.fortis.core.DataSource
import com.energeticefficiency.fortis.core.HomeAssistantClient
import com.energeticefficiency.fortis.core.TransportKind

private val SOURCE_LABELS = mapOf(
    DataSource.LOCAL to "In casa",
    DataSource.HOME_ASSISTANT to "Home Assistant",
    DataSource.AUTO to "Automatico",
)

private val SOURCE_HELP = mapOf(
    DataSource.LOCAL to "L'app si collega direttamente all'inverter sulla rete Wi-Fi di casa. Non funziona fuori casa.",
    DataSource.HOME_ASSISTANT to "L'app legge i dati da Home Assistant tramite il suo indirizzo remoto, quindi funziona ovunque. " +
        "In Home Assistant deve essere installata l'integrazione Fortis.",
    DataSource.AUTO to "In casa legge direttamente dall'inverter. Quando l'inverter non è raggiungibile, ad esempio fuori casa, " +
        "passa da solo a Home Assistant e torna al collegamento diretto appena possibile.",
)

private val KIND_LABELS = mapOf(
    TransportKind.SOLARMAN to "Chiavetta",
    TransportKind.MODBUS_TCP to "Modbus TCP",
    TransportKind.RTU_OVER_TCP to "RS485-TCP",
)

private val KIND_HELP = mapOf(
    TransportKind.SOLARMAN to "Chiavetta Wi-Fi/LAN Solarman collegata all'inverter. Servono il suo IP e il numero di serie " +
        "della chiavetta (10 cifre sull'etichetta, non il seriale dell'inverter). Porta 8899.",
    TransportKind.MODBUS_TCP to "Adattatore RS485-Ethernet/Wi-Fi in modalità Modbus TCP, cablato ai morsetti RS485 " +
        "dell'inverter. Di solito porta 502.",
    TransportKind.RTU_OVER_TCP to "Adattatore RS485-Ethernet/Wi-Fi trasparente (es. Elfin EW11, USR-TCP232), " +
        "impostato a 9600 8N1. Di solito porta 8899.",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(
    state: UiState,
    onSave: (ConnectionConfig) -> Unit,
    onDiscover: () -> Unit,
    onCancel: () -> Unit,
) {
    val initial = if (state.config.demo) state.config.copy(demo = false) else state.config
    var source by rememberSaveable { mutableStateOf(initial.source) }
    var kind by rememberSaveable { mutableStateOf(initial.kind) }
    var host by rememberSaveable { mutableStateOf(initial.host) }
    var port by rememberSaveable { mutableStateOf(initial.port.toString()) }
    var serial by rememberSaveable { mutableStateOf(if (initial.loggerSerial > 0) initial.loggerSerial.toString() else "") }
    var slave by rememberSaveable { mutableStateOf(initial.slave.toString()) }
    var haUrl by rememberSaveable { mutableStateOf(initial.haUrl) }
    var haToken by rememberSaveable { mutableStateOf(initial.haToken) }
    var showToken by rememberSaveable { mutableStateOf(false) }

    val portValue = port.toIntOrNull()
    val serialValue = serial.toLongOrNull()
    val slaveValue = slave.toIntOrNull()
    val needsLocal = source != DataSource.HOME_ASSISTANT
    val needsHa = source != DataSource.LOCAL
    val localValid = host.isNotBlank() && portValue != null && portValue in 1..65535 &&
        slaveValue != null && slaveValue in 1..247 &&
        (kind != TransportKind.SOLARMAN || (serialValue != null && serialValue in 1..0xFFFFFFFFL))
    val haValid = haUrl.isNotBlank() && haToken.trim().length >= 20
    val valid = (!needsLocal || localValid) && (!needsHa || haValid)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Collegamento") },
                navigationIcon = {
                    if (state.configured) {
                        IconButton(onClick = onCancel) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro") }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Da dove leggere i dati?", style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                DataSource.entries.forEachIndexed { index, s ->
                    SegmentedButton(
                        selected = source == s,
                        onClick = { source = s },
                        shape = SegmentedButtonDefaults.itemShape(index, DataSource.entries.size),
                    ) { Text(SOURCE_LABELS.getValue(s), maxLines = 1) }
                }
            }
            Text(SOURCE_HELP.getValue(source), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (needsLocal) {
                Section(Icons.Filled.Router, "Collegamento in casa") {
                    Text("Come è collegato l'inverter?", style = MaterialTheme.typography.bodyLarge)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        TransportKind.entries.forEachIndexed { index, k ->
                            SegmentedButton(
                                selected = kind == k,
                                onClick = {
                                    if (port.toIntOrNull() == kind.defaultPort) port = k.defaultPort.toString()
                                    kind = k
                                },
                                shape = SegmentedButtonDefaults.itemShape(index, TransportKind.entries.size),
                            ) { Text(KIND_LABELS.getValue(k), maxLines = 1) }
                        }
                    }
                    Text(KIND_HELP.getValue(kind), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (kind == TransportKind.SOLARMAN) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Wifi, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Cerca la chiavetta sulla rete Wi-Fi", Modifier.weight(1f))
                            FilledTonalButton(onClick = onDiscover, enabled = !state.discovering) {
                                if (state.discovering) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.Search, contentDescription = null, Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text("Cerca")
                            }
                        }
                        state.discovered.forEach { logger ->
                            FilledTonalButton(
                                onClick = {
                                    host = logger.ip
                                    serial = logger.serial.toString()
                                    port = TransportKind.SOLARMAN.defaultPort.toString()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("${logger.ip} · seriale ${logger.serial}") }
                        }
                        state.discoveryMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    OutlinedTextField(
                        value = host, onValueChange = { host = it.trim() },
                        label = { Text("Indirizzo IP") }, placeholder = { Text("192.168.1.50") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = port, onValueChange = { port = it.filter(Char::isDigit) },
                            label = { Text("Porta") }, singleLine = true, modifier = Modifier.weight(1f),
                            isError = portValue == null || portValue !in 1..65535,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        )
                        OutlinedTextField(
                            value = slave, onValueChange = { slave = it.filter(Char::isDigit) },
                            label = { Text("Indirizzo Modbus") }, singleLine = true, modifier = Modifier.weight(1f),
                            isError = slaveValue == null || slaveValue !in 1..247,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        )
                    }
                    if (kind == TransportKind.SOLARMAN) {
                        OutlinedTextField(
                            value = serial, onValueChange = { serial = it.filter(Char::isDigit) },
                            label = { Text("Numero di serie della chiavetta") }, placeholder = { Text("27xxxxxxxx") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            supportingText = { Text("10 cifre, sull'etichetta della chiavetta") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        )
                    }
                }
            }

            if (needsHa) {
                Section(Icons.Filled.Cloud, "Home Assistant (da remoto)") {
                    OutlinedTextField(
                        value = haUrl, onValueChange = { haUrl = it.trim() },
                        label = { Text("Indirizzo remoto di Home Assistant") },
                        placeholder = { Text("https://casa.duckdns.org:8123") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text("Lo stesso indirizzo che usi nell'app di Home Assistant fuori casa (Nabu Casa, DuckDNS, VPN…)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    )
                    OutlinedTextField(
                        value = haToken, onValueChange = { haToken = it.trim() },
                        label = { Text("Token di accesso a lungo termine") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showToken = !showToken }) {
                                Icon(if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = "Mostra token")
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    )
                    Text(
                        "Per creare il token: in Home Assistant apri il tuo profilo, scheda Sicurezza, " +
                            "\"Token di accesso a lungo termine\", Crea token. Copialo e incollalo qui: viene mostrato una volta sola. " +
                            "Con un utente amministratore la lettura è più precisa.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val normalized = HomeAssistantClient.normalizeUrl(haUrl)
                    if (normalized.startsWith("http://") && !isPrivateAddress(normalized)) {
                        Text(
                            "Attenzione: con http:// il token viaggia in chiaro su internet. Se puoi usa un indirizzo https://.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            source = source,
                            kind = kind,
                            host = host.trim(),
                            port = portValue ?: kind.defaultPort,
                            loggerSerial = if (kind == TransportKind.SOLARMAN) serialValue ?: 0 else 0,
                            slave = slaveValue ?: 1,
                            haUrl = HomeAssistantClient.normalizeUrl(haUrl),
                            haToken = haToken.trim(),
                            demo = false,
                        ),
                    )
                },
                enabled = valid,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Salva e collegati") }
            OutlinedButton(
                onClick = { onSave(state.config.copy(demo = true)) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Icon(Icons.Filled.PlayCircle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Prova la modalità demo")
            }
            Text(
                "La demo simula un inverter da 6 kW con batteria da 10 kWh: sole, nuvole, consumi di casa e batteria " +
                    "seguono l'ora del giorno, senza collegarsi a nulla.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Section(icon: ImageVector, title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

private fun isPrivateAddress(url: String): Boolean {
    val host = url.substringAfter("://").substringBefore('/').substringBefore(':')
    return host.startsWith("192.168.") || host.startsWith("10.") || host.endsWith(".local") || host == "localhost" ||
        Regex("^172\\.(1[6-9]|2\\d|3[01])\\.").containsMatchIn(host)
}
