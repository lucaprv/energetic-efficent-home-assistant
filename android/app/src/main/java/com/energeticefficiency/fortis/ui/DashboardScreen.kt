package com.energeticefficiency.fortis.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Battery5Bar
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.SolarPower
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.energeticefficiency.fortis.ConnState
import com.energeticefficiency.fortis.Format
import com.energeticefficiency.fortis.Labels
import com.energeticefficiency.fortis.UiState
import kotlin.math.abs

private fun Map<String, Any?>.num(key: String): Double? = (this[key] as? Number)?.toDouble()

@Composable
fun DashboardScreen(state: UiState, modifier: Modifier = Modifier) {
    val d = state.data
    if (d.isEmpty()) {
        EmptyState(state, modifier)
        return
    }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (state.config.demo) DemoBanner()
        (state.conn as? ConnState.Error)?.let { ErrorBanner(it.message) }
        if (state.typeMismatch) {
            ErrorBanner(
                "Questo inverter riporta tipo ${state.identity?.inverterType} (${state.identity?.kind}): " +
                    "i dati potrebbero non essere corretti. L'app è pensata per gli ibridi monofase Afore (200-299).",
            )
        }
        PowerFlow(d)
        BatteryCard(d)
        TodayCard(d)
        StatusCard(d)
    }
}

@Composable
internal fun EmptyState(state: UiState, modifier: Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (val c = state.conn) {
            is ConnState.Error -> {
                Icon(Icons.Filled.WifiOff, contentDescription = null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(16.dp))
                Text(if (state.config.source == com.energeticefficiency.fortis.core.DataSource.HOME_ASSISTANT && !state.config.demo) "Home Assistant non raggiungibile" else "Inverter non raggiungibile", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(c.message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text("Riprovo tra pochi secondi…", style = MaterialTheme.typography.bodySmall)
            }
            else -> {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(connectingText(state), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun DemoBanner() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Text(
            "Modalità demo: i dati sono simulati, non vengono da un inverter vero.",
            Modifier.padding(12.dp),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
fun ErrorBanner(text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.width(12.dp))
            Text(text, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** +1 = energy flows from the node to the inverter, -1 = from the inverter to the node, 0 = idle. */
private fun direction(watts: Double?, positiveIsToInverter: Boolean): Int {
    if (watts == null || abs(watts) < 10) return 0
    val toInverter = (watts > 0) == positiveIsToInverter
    return if (toInverter) 1 else -1
}

@Composable
private fun PowerFlow(d: Map<String, Any?>) {
    val pv = d.num("pv_power")
    val grid = d.num("grid_power") // > 0 export
    val battery = d.num("battery_power") // > 0 discharge
    val load = d.num("load_power")
    val eps = d.num("eps_power")
    val soc = d.num("battery_soc")

    val flows = listOf(
        direction(pv, positiveIsToInverter = true),
        direction(grid, positiveIsToInverter = false),
        direction(load, positiveIsToInverter = false),
        direction(battery, positiveIsToInverter = true),
    )
    val colors = listOf(SolarColor, GridColor, HomeColor, BatteryColor)
    val transition = rememberInfiniteTransition(label = "flow")
    val phase by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "phase",
    )

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f).padding(8.dp)) {
            val size = maxWidth
            val node = size * 0.27f
            val lineColor = MaterialTheme.colorScheme.outlineVariant
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(this.size.width / 2, this.size.height / 2)
                val r = node.toPx() / 2
                val ends = listOf(
                    Offset(c.x, r), // top: PV
                    Offset(r, c.y), // left: grid
                    Offset(this.size.width - r, c.y), // right: home
                    Offset(c.x, this.size.height - r), // bottom: battery
                )
                ends.forEachIndexed { i, end ->
                    drawLine(lineColor, end, c, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                    val dir = flows[i]
                    if (dir != 0) {
                        for (k in 0 until 3) {
                            var t = (phase + k / 3f) % 1f
                            if (dir < 0) t = 1f - t
                            // from node edge (t=0) to inverter (t=1)
                            val p = Offset(end.x + (c.x - end.x) * t, end.y + (c.y - end.y) * t)
                            drawCircle(colors[i], radius = 5.dp.toPx(), center = p)
                        }
                    }
                }
            }
            FlowNode(Icons.Filled.SolarPower, "Solare", Format.power(pv), SolarColor, node,
                Modifier.align(Alignment.TopCenter))
            FlowNode(Icons.Filled.ElectricalServices, gridLabel(grid), Format.power(grid?.let(::abs)), GridColor, node,
                Modifier.align(Alignment.CenterStart))
            FlowNode(Icons.Filled.Home, "Casa", Format.power(load), HomeColor, node,
                Modifier.align(Alignment.CenterEnd))
            FlowNode(Icons.Filled.Battery5Bar, batteryLabel(battery, soc), Format.power(battery?.let(::abs)), BatteryColor, node,
                Modifier.align(Alignment.BottomCenter))
            // Inverter in the middle
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(node * 0.62f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Power, contentDescription = "Inverter", tint = Color.White, modifier = Modifier.size(node * 0.3f)) }
            if (eps != null && abs(eps) >= 10) {
                Text(
                    "Backup: ${Format.power(eps)}",
                    Modifier.align(Alignment.BottomEnd).offset(x = (-4).dp, y = (-4).dp),
                    style = MaterialTheme.typography.labelMedium, color = BackupColor,
                )
            }
        }
    }
}

private fun gridLabel(grid: Double?) = when {
    grid == null || abs(grid) < 10 -> "Rete"
    grid > 0 -> "Immissione"
    else -> "Prelievo"
}

private fun batteryLabel(battery: Double?, soc: Double?): String {
    val s = soc?.let { " ${it.toInt()}%" } ?: ""
    return when {
        battery == null || abs(battery) < 10 -> "Batteria$s"
        battery > 0 -> "Scarica$s"
        else -> "Carica$s"
    }
}

@Composable
private fun FlowNode(icon: ImageVector, label: String, value: String, color: Color, size: Dp, modifier: Modifier) {
    Column(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .border(3.dp, color, CircleShape)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(size * 0.26f))
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
    }
}

@Composable
private fun BatteryCard(d: Map<String, Any?>) {
    val soc = d.num("battery_soc")
    SectionCard("Batteria") {
        if (soc != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${soc.toInt()}%", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(16.dp))
                LinearProgressIndicator(
                    progress = { (soc / 100).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.weight(1f).height(10.dp).clip(CircleShape),
                    color = BatteryColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
        }
        InfoRow("Stato", (d["battery_state"] as? String)?.let(Labels::value) ?: "—")
        InfoRow("Potenza", d.num("battery_power")?.let {
            when {
                abs(it) < 10 -> "0 W"
                it > 0 -> "${Format.power(it)} in scarica"
                else -> "${Format.power(-it)} in carica"
            }
        } ?: "—")
        InfoRow("Tensione", d.num("battery_voltage")?.let { Format.number(it, "V") } ?: "—")
        InfoRow("Temperatura", d.num("battery_temperature")?.let { Format.number(it, "°C") } ?: "—")
        InfoRow("Salute (SOH)", d.num("battery_soh")?.let { "${it.toInt()}%" } ?: "—")
    }
}

@Composable
private fun TodayCard(d: Map<String, Any?>) {
    SectionCard("Oggi") {
        InfoRow("Produzione fotovoltaico", Format.energy(d.num("today_production")))
        InfoRow("Consumo casa", Format.energy(d.num("today_load")))
        HorizontalDivider()
        InfoRow("Prelevata dalla rete", Format.energy(d.num("today_import")))
        InfoRow("Immessa in rete", Format.energy(d.num("today_export")))
        HorizontalDivider()
        InfoRow("Carica batteria", Format.energy(d.num("today_battery_charge")))
        InfoRow("Scarica batteria", Format.energy(d.num("today_battery_discharge")))
        val prod = d.num("today_production")
        val export = d.num("today_export")
        if (prod != null && export != null && prod > 0) {
            val selfUse = ((prod - export) / prod * 100).coerceIn(0.0, 100.0)
            HorizontalDivider()
            InfoRow("Autoconsumo del fotovoltaico", "${selfUse.toInt()}%")
        }
    }
}

@Composable
private fun StatusCard(d: Map<String, Any?>) {
    val faults = (d["faults"] as? List<*>)?.map { it.toString() } ?: emptyList()
    SectionCard("Stato inverter") {
        InfoRow("Funzionamento", (d["running_state"] as? String)?.let(Labels::value) ?: "—")
        InfoRow("Rete", listOfNotNull(
            d.num("grid_voltage")?.let { Format.number(it, "V") },
            d.num("grid_frequency")?.let { Format.number(it, "Hz") },
        ).joinToString(" · ").ifEmpty { "—" })
        InfoRow("Temperatura inverter", d.num("inverter_temperature")?.let { Format.number(it, "°C") } ?: "—")
        InfoRow("Produzione totale", Format.energy(d.num("total_production")))
        HorizontalDivider()
        if (faults.isEmpty()) {
            InfoRow("Guasti e allarmi", "Nessuno")
        } else {
            Text("Guasti e allarmi attivi", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium)
            faults.forEach { Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
