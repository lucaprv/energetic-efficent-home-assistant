package com.energeticefficiency.girasole.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.energeticefficiency.fortis.Format
import com.energeticefficiency.fortis.HistoryStore
import com.energeticefficiency.fortis.Labels
import com.energeticefficiency.fortis.core.EnergyTotals
import com.energeticefficiency.girasole.PlantState
import com.energeticefficiency.girasole.domain.advise
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt

/** Energy of today, this month, this year and since the installation. */
private class Periods(val today: EnergyTotals?, val month: EnergyTotals?, val year: EnergyTotals?, val total: EnergyTotals?)

@Composable
fun HomeTab(state: PlantState, history: () -> HistoryStore, onAlarms: () -> Unit, modifier: Modifier) = Page(modifier) {
    StatusRow(state, onAlarms)
    state.error?.let { Panel("Inverter non raggiungibile", MaterialTheme.colorScheme.errorContainer) { Text(it) } }
    if (state.data.isEmpty()) {
        if (state.error == null) Text("Lettura dell'inverter in corso…")
        return@Page
    }
    val flows = Flows(
        state.number("pv_power") ?: 0.0, state.number("load_power") ?: 0.0, state.number("grid_power") ?: 0.0,
        state.number("battery_power") ?: 0.0, state.number("battery_soc"),
    )
    PlantScene(flows, day = state.forecast?.now?.isDay ?: (LocalTime.now().hour in 7..18))

    advise(flows.pv, flows.load, flows.grid, flows.battery, flows.soc)?.let {
        Panel(it.title, if (it.good) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer) { Text(it.text) }
    }

    var saved by remember { mutableStateOf<Pair<EnergyTotals, EnergyTotals>?>(null) }
    LaunchedEffect(state.historyTick) {
        val db = history()
        saved = withContext(Dispatchers.IO) {
            val today = LocalDate.now()
            val year = db.days(today.withDayOfYear(1), today)
            EnergyTotals.of(year.filter { it.date.month == today.month }) to EnergyTotals.of(year)
        }
    }
    Details(state, flows, Periods(EnergyTotals.today(state.data), saved?.first, saved?.second, EnergyTotals.lifetime(state.data)))
}

@Composable
private fun StatusRow(state: PlantState, onAlarms: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    val ok = state.error == null && state.lastUpdate != null
    Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.CloudOff, null, Modifier.size(18.dp), tint = if (ok) AccuColor else MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.width(6.dp))
    Text(if (ok) "Collegato" else if (state.error == null) "Mi collego…" else "Non collegato", style = MaterialTheme.typography.bodyMedium)
    val count = activeAlarms(state).size
    TextButton(onClick = onAlarms) {
        val tint = if (count > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        Icon(Icons.Filled.Notifications, null, Modifier.size(18.dp), tint = tint)
        Spacer(Modifier.width(4.dp))
        Text(if (count == 0) "Nessun allarme" else if (count == 1) "1 allarme" else "$count allarmi", color = tint)
    }
    Spacer(Modifier.weight(1f))
    state.forecast?.now?.let {
        Icon(skyIcon(it.code, it.isDay), null, Modifier.size(24.dp), tint = skyTint(it.code, it.isDay))
        Spacer(Modifier.width(6.dp))
        Text("${it.temperature.roundToInt()}°", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Details(state: PlantState, f: Flows, p: Periods) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val kwp = state.plant.kwp
    Panel {
        ScrollableTabRow(tab, containerColor = Color.Transparent, edgePadding = 0.dp) {
            listOf("Produzione", "Batteria", "Rete", "Consumi").forEachIndexed { i, name ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(name) })
            }
        }
        when (tab) {
            0 -> {
                Ring(f.pv / (kwp * 1000), "della potenza dei pannelli", SunColor, "Potenza" to Format.power(f.pv), "Pannelli" to Format.number(kwp, "kWp"))
                Totals(p) { it.pv }
            }
            1 -> {
                Ring(
                    (f.soc ?: 0.0) / 100, "di carica", AccuColor,
                    (if (f.battery > 15) "In scarica" else if (f.battery < -15) "In carica" else "Ferma") to Format.power(abs(f.battery)),
                    "Stato" to ((state.data["battery_state"] as? String)?.let(Labels::value) ?: "—"),
                )
                Text("Caricata", style = MaterialTheme.typography.titleSmall)
                Totals(p) { it.charge }
                Text("Scaricata", style = MaterialTheme.typography.titleSmall)
                Totals(p) { it.discharge }
            }
            2 -> {
                Ring(
                    p.today?.selfSufficiency, "senza la rete, oggi", PylonColor,
                    (if (f.grid >= 0) "Immissione" else "Prelievo") to Format.power(abs(f.grid)),
                    "Tensione" to (state.number("grid_voltage")?.let { "${it.roundToInt()} V" } ?: "—"),
                )
                Text("Immessa in rete", style = MaterialTheme.typography.titleSmall)
                Totals(p) { it.gridExport }
                Text("Prelevata dalla rete", style = MaterialTheme.typography.titleSmall)
                Totals(p) { it.gridImport }
            }
            else -> {
                Ring(
                    p.today?.selfConsumption, "del sole usato in casa, oggi", HouseColor,
                    "Potenza" to Format.power(f.load), "Dal sole oggi" to Format.energy(p.today?.selfConsumed),
                )
                Totals(p) { it.load }
            }
        }
        Note("Mese e anno contano dal primo giorno salvato dall'app. Il totale viene dal contatore dell'inverter.")
    }
}

@Composable
private fun Ring(share: Double?, caption: String, color: Color, first: Pair<String, String>, second: Pair<String, String>) = Row(
    Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val value = share?.coerceIn(0.0, 1.0)
    Box(Modifier.size(148.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = 13.dp.toPx()
            val box = Size(size.width - s, size.height - s)
            drawArc(color.copy(alpha = 0.18f), 0f, 360f, false, Offset(s / 2, s / 2), box, style = Stroke(s))
            if (value != null && value > 0) drawArc(color, -90f, (360 * value).toFloat(), false, Offset(s / 2, s / 2), box, style = Stroke(s, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(96.dp)) {
            Text(value?.let { "${(it * 100).roundToInt()}%" } ?: "—", style = MaterialTheme.typography.headlineMedium)
            Text(
                caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
    Spacer(Modifier.width(24.dp))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(first, second).forEach { (label, text) ->
            Column {
                Note(label)
                Text(text, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun Totals(p: Periods, value: (EnergyTotals) -> Double) {
    listOf(listOf("Oggi" to p.today, "Mese" to p.month), listOf("Anno" to p.year, "Totale" to p.total)).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { (label, totals) ->
                Column(Modifier.weight(1f)) {
                    Note(label)
                    Text(Format.energy(totals?.let(value)), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
