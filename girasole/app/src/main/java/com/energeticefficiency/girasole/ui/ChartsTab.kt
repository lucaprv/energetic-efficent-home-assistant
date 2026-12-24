package com.energeticefficiency.girasole.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.energeticefficiency.fortis.Format
import com.energeticefficiency.fortis.HistoryStore
import com.energeticefficiency.fortis.core.DaySummary
import com.energeticefficiency.fortis.core.EnergyTotals
import com.energeticefficiency.fortis.core.PowerSample
import com.energeticefficiency.fortis.ui.BarChart
import com.energeticefficiency.fortis.ui.BarSeries
import com.energeticefficiency.fortis.ui.Legend
import com.energeticefficiency.fortis.ui.LineChart
import com.energeticefficiency.fortis.ui.LineSeries
import com.energeticefficiency.girasole.PlantState
import com.energeticefficiency.girasole.domain.fiveMinutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class Period(val label: String) { DAY("Giorno"), MONTH("Mese"), YEAR("Anno") }

private class Range(val from: LocalDate, val to: LocalDate, val title: String)

private fun range(period: Period, offset: Long, today: LocalDate): Range = when (period) {
    Period.DAY -> today.plusDays(offset).let { d ->
        Range(d, d, if (offset == 0L) "Oggi" else d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ITALY)))
    }
    Period.MONTH -> today.withDayOfMonth(1).plusMonths(offset).let {
        Range(it, it.plusMonths(1).minusDays(1), it.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.ITALY)))
    }
    Period.YEAR -> today.withDayOfYear(1).plusYears(offset).let { Range(it, it.plusYears(1).minusDays(1), it.year.toString()) }
}

@Composable
fun ChartsTab(state: PlantState, history: () -> HistoryStore, modifier: Modifier) = Page(modifier) {
    var period by rememberSaveable { mutableStateOf(Period.DAY) }
    var offset by rememberSaveable { mutableLongStateOf(0L) }
    val today = LocalDate.now()
    val range = remember(period, offset, today) { range(period, offset, today) }
    var days by remember { mutableStateOf(emptyList<DaySummary>()) }
    var samples by remember { mutableStateOf(emptyList<PowerSample>()) }
    LaunchedEffect(range, state.historyTick) {
        val db = history()
        val (d, s) = withContext(Dispatchers.IO) {
            db.days(range.from, range.to) to if (period == Period.DAY) fiveMinutes(db.samples(range.from)) else emptyList()
        }
        days = d
        samples = s
    }

    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Period.entries.forEachIndexed { i, p ->
            SegmentedButton(
                selected = period == p,
                onClick = { period = p; offset = 0 },
                shape = SegmentedButtonDefaults.itemShape(i, Period.entries.size),
            ) { Text(p.label) }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { offset-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Periodo precedente") }
        Text(range.title, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { offset++ }, enabled = offset < 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Periodo successivo") }
    }

    if (period == Period.DAY) {
        if (samples.size < 2) {
            Panel { Text(if (offset == 0L) "Il grafico compare dopo le prime letture: l'app ne salva una al minuto quando è aperta." else "Nessuna lettura salvata in questo giorno.") }
        } else {
            DayCharts(samples)
        }
    } else if (days.isEmpty()) {
        Panel { Text("Nessun dato salvato in questo periodo.") }
    } else {
        EnergyBars(period, range, days)
    }

    if (days.isNotEmpty()) {
        val t = EnergyTotals.of(days)
        Panel("Totali") {
            Line("Prodotta", Format.energy(t.pv))
            Line("Consumata", Format.energy(t.load))
            Line("Immessa in rete", Format.energy(t.gridExport))
            Line("Prelevata dalla rete", Format.energy(t.gridImport))
        }
    }
}

@Composable
private fun DayCharts(samples: List<PowerSample>) {
    fun line(name: String, color: androidx.compose.ui.graphics.Color, fill: Boolean = false, value: (PowerSample) -> Double?) =
        LineSeries(name, color, samples.mapNotNull { s -> value(s)?.let { (s.time.hour + s.time.minute / 60f) to it.toFloat() } }, fill)

    val power = listOf(line("Sole", SunColor, true) { it.pv }, line("Casa", HouseColor) { it.load })
    val exchange = listOf(line("Rete", PylonColor) { it.grid }, line("Batteria", AccuColor) { it.battery })
    Panel("Produzione e consumo") {
        LineChart(power, "W")
        Legend(power.map { it.name to it.color })
        Note("Medie di 5 minuti")
    }
    Panel("Rete e batteria") {
        LineChart(exchange, "W")
        Legend(exchange.map { it.name to it.color })
        Note("Rete: sopra lo zero immetti, sotto prelevi. Batteria: sopra si scarica, sotto si carica.")
    }
    if (samples.any { it.soc != null }) {
        Panel("Carica della batteria") { LineChart(listOf(line("Carica", AccuColor, true) { it.soc }), "%", yMin = 0f, yMax = 100f) }
    }
}

@Composable
private fun EnergyBars(period: Period, range: Range, days: List<DaySummary>) {
    val byMonth = period == Period.YEAR
    val slots = if (byMonth) 12 else range.to.dayOfMonth
    val totals = (1..slots).map { n -> EnergyTotals.of(days.filter { (if (byMonth) it.date.monthValue else it.date.dayOfMonth) == n }) }
    val labels = if (byMonth) listOf("G", "F", "M", "A", "M", "G", "L", "A", "S", "O", "N", "D") else (1..slots).map { it.toString() }
    val energy = listOf(
        BarSeries("Prodotta", SunColor, totals.map { it.pv.toFloat() }),
        BarSeries("Consumata", HouseColor, totals.map { it.load.toFloat() }),
    )
    val grid = listOf(
        BarSeries("Immessa", AccuColor, totals.map { it.gridExport.toFloat() }),
        BarSeries("Prelevata", PylonColor, totals.map { it.gridImport.toFloat() }),
    )
    listOf("Produzione e consumo (kWh)" to energy, "Scambio con la rete (kWh)" to grid).forEach { (title, series) ->
        Panel(title) {
            BarChart(labels, series, "", labelEvery = if (byMonth) 1 else 5)
            Legend(series.map { it.name to it.color })
        }
    }
}
