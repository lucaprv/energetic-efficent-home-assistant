package com.energeticefficiency.girasole.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.energeticefficiency.fortis.core.ConnectionConfig
import com.energeticefficiency.fortis.core.DataSource
import com.energeticefficiency.fortis.core.HomeAssistantClient
import com.energeticefficiency.fortis.core.TransportKind
import com.energeticefficiency.girasole.Plant
import com.energeticefficiency.girasole.PlantState
import com.energeticefficiency.girasole.PlantViewModel

private val KINDS = mapOf(
    TransportKind.SOLARMAN to "Logger Wi-Fi",
    TransportKind.MODBUS_TCP to "Modbus TCP",
    TransportKind.RTU_OVER_TCP to "RS485-TCP",
)

/** Registers the plant: inverter connection, address from outside, then name, size and place. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(state: PlantState, vm: PlantViewModel, onDone: (ConnectionConfig, Plant) -> Unit, onCancel: (() -> Unit)?) {
    val c = state.config.let { if (it.demo) it.copy(demo = false, host = if (it.host == "demo") "" else it.host) else it }
    val p = state.plant
    var kind by rememberSaveable { mutableStateOf(c.kind) }
    var serial by rememberSaveable { mutableStateOf(if (c.loggerSerial > 0) c.loggerSerial.toString() else "") }
    var host by rememberSaveable { mutableStateOf(c.host) }
    var port by rememberSaveable { mutableStateOf(c.port.toString()) }
    var remoteHost by rememberSaveable { mutableStateOf(p.remoteHost) }
    var remotePort by rememberSaveable { mutableStateOf(p.remotePort.toString()) }
    var useHa by rememberSaveable { mutableStateOf(c.usesHomeAssistant) }
    var haUrl by rememberSaveable { mutableStateOf(c.haUrl) }
    var haToken by rememberSaveable { mutableStateOf(c.haToken) }
    var name by rememberSaveable { mutableStateOf(p.name) }
    var kwp by rememberSaveable { mutableStateOf(p.kwp.toString().removeSuffix(".0").replace('.', ',')) }
    var place by remember { mutableStateOf(p.place) }
    var query by rememberSaveable { mutableStateOf("") }

    // Once found, the logger with the serial typed (or the only one) fills in the address by itself
    LaunchedEffect(state.loggers) {
        val found = state.loggers.orEmpty()
        (found.firstOrNull { it.serial.toString() == serial } ?: found.singleOrNull().takeIf { serial.isBlank() })?.let {
            host = it.ip
            serial = it.serial.toString()
            port = TransportKind.SOLARMAN.defaultPort.toString()
        }
    }

    fun portOf(text: String) = text.toIntOrNull()?.takeIf { it in 1..65535 }
    val serialValue = serial.toLongOrNull()?.takeIf { it in 1..0xFFFFFFFFL }
    val kwpValue = kwp.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it < 1000 }
    val direct = host.isNotBlank()
    val directOk = direct && portOf(port) != null && (kind != TransportKind.SOLARMAN || serialValue != null) &&
        (remoteHost.isBlank() || portOf(remotePort) != null)
    val haOk = haUrl.isNotBlank() && haToken.length >= 20
    val valid = kwpValue != null && name.isNotBlank() && (if (useHa) haOk && (!direct || directOk) else directOk)

    fun plant() = Plant(name.trim(), kwpValue ?: p.kwp, place, remoteHost, portOf(remotePort) ?: 8899)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (onCancel == null) "Registra il tuo impianto" else "Impostazioni") },
                navigationIcon = { onCancel?.let { IconButton(onClick = it) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } } },
            )
        },
    ) { padding ->
        Page(Modifier.padding(padding).imePadding()) {
            Panel("In casa") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KINDS.forEach { (k, label) ->
                        FilterChip(selected = kind == k, label = { Text(label, maxLines = 1) }, onClick = {
                            if (portOf(port) == kind.defaultPort) port = k.defaultPort.toString()
                            kind = k
                        })
                    }
                }
                if (kind == TransportKind.SOLARMAN) {
                    Field(serial, { serial = it.filter(Char::isDigit) }, "Numero di serie del logger", KeyboardType.Number)
                    Note("Sono le 10 cifre sull'etichetta della chiavetta Wi-Fi, non il seriale dell'inverter.")
                    FilledTonalButton(onClick = vm::discover, enabled = !state.searching) {
                        Text(if (state.searching) "Ricerca in corso…" else "Cerca il logger sul Wi-Fi")
                    }
                    state.loggers?.let { found ->
                        if (found.isEmpty()) Note("Nessun logger trovato. Controlla di essere sul Wi-Fi di casa oppure scrivi l'indirizzo IP a mano.")
                        found.forEach { l ->
                            TextButton(onClick = { host = l.ip; serial = l.serial.toString() }) { Text("${l.ip} · seriale ${l.serial}") }
                        }
                    }
                }
                Address(host, { host = it }, "Indirizzo IP in casa", port, { port = it }, portOf(port) == null)
            }

            Panel("Fuori casa (facoltativo)") {
                Address(remoteHost, { remoteHost = it }, "Indirizzo No-IP o VPN", remotePort, { remotePort = it }, portOf(remotePort) == null)
                Note("L'app prova prima l'indirizzo di casa e, se non risponde, usa questo.")
                if (remoteHost.isNotBlank()) {
                    Note(
                        "Il logger non ha password: se apri la sua porta sul modem, chi la trova può leggere l'inverter e cambiarne " +
                            "le impostazioni. È più sicuro raggiungerlo con una VPN sul router.",
                        MaterialTheme.colorScheme.error,
                    )
                }
                FilterChip(selected = useHa, onClick = { useHa = !useHa }, label = { Text("Usa anche Home Assistant") })
                if (useHa) {
                    Field(haUrl, { haUrl = it.trim() }, "Indirizzo di Home Assistant", KeyboardType.Uri)
                    Field(haToken, { haToken = it.trim() }, "Token di accesso a lungo termine", KeyboardType.Password, secret = true)
                    if (HomeAssistantClient.normalizeUrl(haUrl).startsWith("http://")) {
                        Note("Con http:// il token viaggia in chiaro: fuori casa usa un indirizzo https://.")
                    }
                }
            }

            Panel("Impianto") {
                Field(name, { name = it }, "Nome dell'impianto")
                Field(kwp, { kwp = it }, "Potenza dei pannelli (kWp)", KeyboardType.Decimal, error = kwpValue == null)
                Text("Località: ${place?.label ?: "non impostata"}")
                Field(query, { query = it }, "Cerca il comune")
                FilledTonalButton(onClick = { vm.searchPlace(query) }, enabled = query.trim().length >= 2) { Text("Cerca località") }
                state.placeError?.let { Note(it, MaterialTheme.colorScheme.error) }
                state.places.orEmpty().forEach { found ->
                    TextButton(onClick = { place = found; query = ""; vm.clearPlaces() }) { Text(found.label) }
                }
                Note("Serve per il meteo. Il nome cercato e la posizione, arrotondata a circa 1 km, sono inviati a Open-Meteo.com.")
            }

            Button(
                onClick = {
                    onDone(
                        ConnectionConfig(
                            kind = kind, host = host, port = portOf(port) ?: kind.defaultPort,
                            loggerSerial = if (kind == TransportKind.SOLARMAN) serialValue ?: 0 else 0, slave = c.slave,
                            haUrl = HomeAssistantClient.normalizeUrl(haUrl), haToken = haToken,
                            source = if (!useHa) DataSource.LOCAL else if (direct) DataSource.AUTO else DataSource.HOME_ASSISTANT,
                        ),
                        plant(),
                    )
                },
                enabled = valid,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Salva e collegati") }
            OutlinedButton(
                onClick = { onDone(state.config.copy(demo = true), plant()) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Prova con dati simulati") }
        }
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    type: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier.fillMaxWidth(),
    error: Boolean = false,
    secret: Boolean = false,
) = OutlinedTextField(
    value = value, onValueChange = onChange, label = { Text(label, maxLines = 1) }, singleLine = true, isError = error, modifier = modifier,
    keyboardOptions = KeyboardOptions(keyboardType = type),
    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
)

@Composable
private fun Address(host: String, onHost: (String) -> Unit, label: String, port: String, onPort: (String) -> Unit, portError: Boolean) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(host, { onHost(it.trim()) }, label, KeyboardType.Uri, Modifier.weight(2f))
        Field(port, { onPort(it.filter(Char::isDigit)) }, "Porta", KeyboardType.Number, Modifier.weight(1f), error = portError)
    }
