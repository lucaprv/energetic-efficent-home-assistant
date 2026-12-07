package com.energeticefficiency.fortis.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.energeticefficiency.fortis.BuildConfig
import com.energeticefficiency.fortis.Labels
import com.energeticefficiency.fortis.UiState
import com.energeticefficiency.fortis.Via
import com.energeticefficiency.fortis.core.DataSource
import com.energeticefficiency.fortis.core.TransportKind

@Composable
fun DeviceScreen(state: UiState, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val id = state.identity
    val d = state.data
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Inverter", style = MaterialTheme.typography.titleMedium)
                Row2("Modello", id?.modelName)
                Row2("Numero di serie", id?.serial)
                Row2("Tipo", id?.let { "${it.inverterType ?: "—"} · ${it.kind}" })
                Row2("Potenza nominale", id?.ratedPower?.let { "$it W" })
                Row2("Versione protocollo", id?.protocolVersion)
                id?.firmware?.forEach { (k, v) -> Row2("Firmware $k", v) }
                Row2("Codice di rete", (d["grid_code"] as? String))
                Row2("Batteria", listOfNotNull(
                    (d["battery_brand_reported"] as? String),
                    (d["battery_type"] as? String)?.let(Labels::value),
                    (d["battery_capacity"] as? Number)?.let { "$it Ah" },
                ).joinToString(" · ").ifEmpty { null })
                Row2("Contatore", (d["meter_type"] as? String)?.let(Labels::value))
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Collegamento", style = MaterialTheme.typography.titleMedium)
                val c = state.config
                if (c.demo) {
                    Row2("Modalità", "Demo (inverter simulato)")
                } else {
                    Row2("Sorgente dati", when (c.source) {
                        DataSource.LOCAL -> "In casa"
                        DataSource.HOME_ASSISTANT -> "Home Assistant"
                        DataSource.AUTO -> "Automatica"
                    })
                    Row2("In uso ora", when (state.via) {
                        Via.LOCAL -> "Collegamento diretto"
                        Via.HOME_ASSISTANT -> "Home Assistant"
                        Via.DEMO -> "Demo"
                        null -> "—"
                    })
                    if (c.usesLocal) {
                        Row2("Tipo", when (c.kind) {
                            TransportKind.SOLARMAN -> "Chiavetta Solarman (V5)"
                            TransportKind.MODBUS_TCP -> "Modbus TCP"
                            TransportKind.RTU_OVER_TCP -> "RS485 trasparente (RTU su TCP)"
                        })
                        Row2("Indirizzo", "${c.host}:${c.port}")
                        if (c.kind == TransportKind.SOLARMAN) Row2("Seriale chiavetta", c.loggerSerial.toString())
                        Row2("Indirizzo Modbus", c.slave.toString())
                    }
                    if (c.usesHomeAssistant) Row2("Home Assistant", c.haUrl.substringAfter("://"))
                }
                OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) { Text(if (state.config.demo) "Collega l'inverter vero" else "Modifica collegamento") }
            }
        }
        Text(
            "Fortis Inverter ${BuildConfig.VERSION_NAME} · sola lettura",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Row2(label: String, value: String?) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: "—", fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
    }
}
