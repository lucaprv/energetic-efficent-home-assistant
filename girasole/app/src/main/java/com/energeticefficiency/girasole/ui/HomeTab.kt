package com.energeticefficiency.girasole.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.SolarPower
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.energeticefficiency.fortis.Format
import com.energeticefficiency.fortis.core.EnergyTotals
import com.energeticefficiency.girasole.PlantState
import com.energeticefficiency.girasole.domain.WeatherCode
import com.energeticefficiency.girasole.domain.advise
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun HomeTab(state: PlantState, modifier: Modifier) = Page(modifier) {
    state.error?.let { Panel("Inverter non raggiungibile", MaterialTheme.colorScheme.errorContainer) { Text(it) } }
    WeatherStrip(state)
    if (state.data.isEmpty()) {
        if (state.error == null) Text("Lettura dell'inverter in corso…")
        return@Page
    }
    val pv = state.number("pv_power") ?: 0.0
    val load = state.number("load_power") ?: 0.0
    val grid = state.number("grid_power") ?: 0.0
    val battery = state.number("battery_power") ?: 0.0
    val soc = state.number("battery_soc")

    Panel { FlowDiagram(pv, load, grid, battery, soc) }

    advise(pv, load, grid, battery, soc)?.let {
        Panel(it.title, if (it.good) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer) { Text(it.text) }
    }

    EnergyTotals.today(state.data)?.let { today ->
        Panel("Energia di oggi") {
            Line("Prodotta dal sole", Format.energy(today.pv))
            Line("Consumata in casa", Format.energy(today.load))
            Line("Immessa in rete", Format.energy(today.gridExport))
            Line("Prelevata dalla rete", Format.energy(today.gridImport))
            Line("Batteria caricata / scaricata", "${Format.energy(today.charge)} / ${Format.energy(today.discharge)}")
        }
        Panel("Quanto usi il tuo sole") {
            Share("Autoconsumo", "dell'energia prodotta è rimasta in casa", today.selfConsumption, SunColor)
            Share("Autosufficienza", "dei consumi coperti senza la rete", today.selfSufficiency, AccuColor)
        }
    }
}

@Composable
private fun WeatherStrip(state: PlantState) {
    val f = state.forecast ?: return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(skyIcon(f.now.code, f.now.isDay), null, Modifier.size(32.dp), tint = skyTint(f.now.code, f.now.isDay))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${f.now.temperature.roundToInt()}° · ${WeatherCode.text(f.now.code)}", style = MaterialTheme.typography.titleMedium)
            state.plant.place?.let { Note(it.name) }
        }
        f.days.firstOrNull { it.date == LocalDate.now() }?.let {
            Column(horizontalAlignment = Alignment.End) {
                Text(Format.energy(it.production(state.plant.kwp)), style = MaterialTheme.typography.titleMedium)
                Note("stima di oggi")
            }
        }
    }
}

@Composable
private fun Share(name: String, text: String, value: Double?, color: Color) {
    Text("$name ${value?.let { "${(it * 100).roundToInt()}%" } ?: "—"}", fontWeight = FontWeight.Medium)
    LinearProgressIndicator(progress = { value?.toFloat() ?: 0f }, modifier = Modifier.fillMaxWidth(), color = color, trackColor = color.copy(alpha = 0.18f))
    Note(text)
}

private const val IDLE = 15.0

/** Sun on top, battery and grid on the sides, house at the bottom. Dots run in the direction of the energy. */
@Composable
private fun FlowDiagram(pv: Double, load: Double, grid: Double, battery: Double, soc: Double?) {
    val phase by rememberInfiniteTransition(label = "flow").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "phase",
    )
    val idle = MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.fillMaxWidth().height(330.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val hub = Offset(size.width / 2, size.height / 2)
            val side = 52.dp.toPx()
            val top = Offset(hub.x, side)
            val bottom = Offset(hub.x, size.height - side)
            val left = Offset(side, hub.y)
            val right = Offset(size.width - side, hub.y)
            flow(top, hub, pv, SunColor, idle, phase)
            flow(hub, bottom, load, HouseColor, idle, phase)
            if (battery >= 0) flow(left, hub, battery, AccuColor, idle, phase) else flow(hub, left, -battery, AccuColor, idle, phase)
            if (grid >= 0) flow(hub, right, grid, PylonColor, idle, phase) else flow(right, hub, -grid, PylonColor, idle, phase)
            drawCircle(idle, 7.dp.toPx(), hub)
        }
        Node(Icons.Filled.SolarPower, "Sole", Format.power(pv), SunColor, Modifier.align(Alignment.TopCenter))
        Node(
            Icons.Filled.BatteryChargingFull, soc?.let { "${it.toInt()}% " + batteryWord(battery) } ?: "Batteria",
            Format.power(abs(battery)), AccuColor, Modifier.align(Alignment.CenterStart),
        )
        Node(
            Icons.Filled.ElectricalServices, if (grid > IDLE) "Immissione" else if (grid < -IDLE) "Prelievo" else "Rete",
            Format.power(abs(grid)), PylonColor, Modifier.align(Alignment.CenterEnd),
        )
        Node(Icons.Filled.Home, "Casa", Format.power(load), HouseColor, Modifier.align(Alignment.BottomCenter))
    }
}

private fun batteryWord(battery: Double) = if (battery > IDLE) "scarica" else if (battery < -IDLE) "carica" else "ferma"

private fun DrawScope.flow(from: Offset, to: Offset, watts: Double, color: Color, idle: Color, phase: Float) {
    val active = watts > IDLE
    drawLine(if (active) lerp(color, idle, 0.45f) else idle, from, to, strokeWidth = 3.dp.toPx())
    if (!active) return
    for (i in 0 until 3) {
        val t = (phase + i / 3f) % 1f
        drawCircle(color, 4.5.dp.toPx(), Offset(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t))
    }
}

@Composable
private fun Node(icon: ImageVector, label: String, value: String, color: Color, modifier: Modifier) = Column(
    modifier.size(104.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape).border(3.dp, color, CircleShape),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
) {
    Icon(icon, null, Modifier.size(26.dp), tint = color)
    Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
