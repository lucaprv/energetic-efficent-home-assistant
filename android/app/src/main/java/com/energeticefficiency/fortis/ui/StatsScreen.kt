package com.energeticefficiency.fortis.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.energeticefficiency.fortis.AppPrefs
import com.energeticefficiency.fortis.HistoryStore
import com.energeticefficiency.fortis.UiState
import com.energeticefficiency.fortis.core.DaySummary
import com.energeticefficiency.fortis.core.EnergyTotals
import com.energeticefficiency.fortis.core.PowerSample
import com.energeticefficiency.fortis.core.batteryKwh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

enum class Period(val label: String) { DAY("Giorno"), WEEK("Settimana"), MONTH("Mese"), YEAR("Anno"), TOTAL("Totale") }

private val IT = Locale.ITALY

/** What the statistics screen shows for the chosen period. */
private data class StatsData(
    val period: Period,
    val from: LocalDate,
    val to: LocalDate,
    val days: List<DaySummary>,
    val samples: List<PowerSample>,
    val totals: EnergyTotals,
    val fromCounters: Boolean,
    val firstDay: LocalDate?,
)

private fun range(period: Period, anchor: LocalDate, first: LocalDate?): Pair<LocalDate, LocalDate> = when (period) {
    Period.DAY -> anchor to anchor
    Period.WEEK -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { it to it.plusDays(6) }
    Period.MONTH -> anchor.withDayOfMonth(1).let { it to it.plusMonths(1).minusDays(1) }
    Period.YEAR -> anchor.withDayOfYear(1).let { it to it.plusYears(1).minusDays(1) }
    Period.TOTAL -> (first ?: anchor) to LocalDate.now()
}

private fun load(store: HistoryStore, period: Period, anchor: LocalDate, data: Map<String, Any?>): StatsData {
    val first = store.firstDay()
    val (from, to) = range(period, anchor, first)
    val today = LocalDate.now()
    val days = store.days(from, to)
    val samples = if (period == Period.DAY) store.samples(anchor) else emptyList()
    // Today: the inverter's own counters are the freshest values
    val live = EnergyTotals.today(data)
    var totals = EnergyTotals.of(days.filter { it.date != today || live == null })
    if (live != null && !today.isBefore(from) && !today.isAfter(to)) totals += live
    var counters = false
    if (period == Period.TOTAL) {
        EnergyTotals.lifetime(data)?.let { totals = it.copy(days = days.size); counters = true }
    }
    return StatsData(period, from, to, days, samples, totals, counters, first)
}

@Composable
fun StatsScreen(state: UiState, store: () -> HistoryStore, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { AppPrefs(context) }
    var period by rememberSaveable { mutableStateOf(Period.DAY) }
    var anchorText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val anchor = LocalDate.parse(anchorText)
    var stats by remember { mutableStateOf<StatsData?>(null) }
    // reload at most once a minute while the data flows, and at once when the period changes
    val tick = state.historyTick / 6
    LaunchedEffect(period, anchorText, tick, state.config.demo) {
        stats = withContext(Dispatchers.IO) { runCatching { load(store(), period, anchor, state.data) }.getOrNull() }
    }
    val settings = prefs.stats.copy(batteryKwh = batteryKwh(state.data) ?: 0.0)

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.config.demo) DemoBanner()
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Period.entries.forEach { p ->
                FilterChip(selected = period == p, onClick = { period = p }, label = { Text(p.label) })
            }
        }
        if (period != Period.TOTAL) {
            PeriodNavigator(period, anchor) { anchorText = it.toString() }
        }
        val s = stats
        when {
            s == null -> Text("Caricamento…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            s.totals.pv <= 0.0 && s.totals.load <= 0.0 && s.samples.isEmpty() -> NoHistory(state)
            else -> StatsContent(s, settings, state.data)
        }
    }
}

@Composable
private fun PeriodNavigator(period: Period, anchor: LocalDate, onChange: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    fun shift(n: Long): LocalDate = when (period) {
        Period.DAY -> anchor.plusDays(n)
        Period.WEEK -> anchor.plusWeeks(n)
        Period.MONTH -> anchor.plusMonths(n)
        else -> anchor.plusYears(n)
    }
    val (from, to) = range(period, anchor, null)
    val label = when (period) {
        Period.DAY -> if (anchor == today) "Oggi" else anchor.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", IT))
        Period.WEEK -> "${from.format(DateTimeFormatter.ofPattern("d MMM", IT))} – ${to.format(DateTimeFormatter.ofPattern("d MMM yyyy", IT))}"
        Period.MONTH -> anchor.format(DateTimeFormatter.ofPattern("MMMM yyyy", IT))
        else -> anchor.year.toString()
    }.replaceFirstChar { it.titlecase(IT) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(shift(-1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Periodo precedente") }
        Text(label, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { val next = shift(1); onChange(if (next.isAfter(today)) today else next) }, enabled = to < today) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Periodo successivo")
        }
    }
}

@Composable
private fun NoHistory(state: UiState) {
    StatCard("Nessun dato per questo periodo") {
        Text(
            "Le statistiche si costruiscono con i dati letti dall'app: ogni lettura viene salvata sul telefono. " +
                "Con le notifiche o la registrazione in background attive (Impostazioni › Notifiche) l'app legge l'impianto " +
                "anche quando è chiusa, circa ogni 15 minuti." +
                if (state.lastUpdate == null) "\n\nIn questo momento l'app non è collegata all'impianto." else "",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StatsContent(s: StatsData, settings: com.energeticefficiency.fortis.core.StatsSettings, data: Map<String, Any?>) {
    val t = s.totals
    // ---------------------------------------------------------------- charts
    when (s.period) {
        Period.DAY -> if (s.samples.size >= 2) {
            val pts: List<Pair<Float, PowerSample>> =
                s.samples.map { (it.time.hour + it.time.minute / 60f + it.time.second / 3600f) to it }
            StatCard("Andamento della giornata") {
                LineChart(
                    listOf(
                        LineSeries("Fotovoltaico", SolarColor, pts.map { it.first to it.second.pv.toFloat() }, fill = true),
                        LineSeries("Casa", HomeColor, pts.map { it.first to it.second.load.toFloat() }),
                        LineSeries("Batteria", BatteryColor, pts.map { it.first to it.second.battery.toFloat() }),
                        LineSeries("Rete", GridColor, pts.map { it.first to it.second.grid.toFloat() }),
                    ),
                    unit = "W",
                )
                Spacer(Modifier.height(8.dp))
                Legend(listOf("Fotovoltaico" to SolarColor, "Casa" to HomeColor, "Batteria (+ scarica)" to BatteryColor, "Rete (+ immissione)" to GridColor))
            }
            val soc: List<Pair<Float, Float>> = pts.mapNotNull { pair -> pair.second.soc?.let { pair.first to it.toFloat() } }
            if (soc.size >= 2) {
                StatCard("Carica della batteria") {
                    LineChart(listOf(LineSeries("SOC", BatteryColor, soc, fill = true)), unit = "%", height = 140.dp, yMin = 0f, yMax = 100f)
                }
            }
        }
        Period.WEEK, Period.MONTH -> {
            val dates = generateSequence(s.from) { it.plusDays(1) }.takeWhile { !it.isAfter(s.to) }.toList()
            val byDate = s.days.associateBy { it.date }
            val labels = dates.map {
                if (s.period == Period.WEEK) it.dayOfWeek.getDisplayName(TextStyle.SHORT, IT).take(3) else it.dayOfMonth.toString()
            }
            EnergyBars(labels, dates.map { byDate[it]?.let { d -> EnergyTotals.of(d) } }, labelEvery = if (s.period == Period.MONTH) 5 else 1)
        }
        Period.YEAR -> {
            val months = EnergyTotals.byMonth(s.days).associate { it.first.monthValue to it.second }
            val labels = (1..12).map { java.time.Month.of(it).getDisplayName(TextStyle.NARROW, IT) }
            EnergyBars(labels, (1..12).map { months[it] })
        }
        Period.TOTAL -> {
            val years = s.days.groupBy { it.date.year }.toSortedMap()
            if (years.size > 1) EnergyBars(years.keys.map { it.toString() }, years.values.map { EnergyTotals.of(it) })
            else if (years.size == 1) {
                val months = EnergyTotals.byMonth(s.days)
                EnergyBars(months.map { it.first.month.getDisplayName(TextStyle.SHORT, IT) }, months.map { it.second }, labelEvery = if (months.size > 6) 2 else 1)
            }
        }
    }

    // ---------------------------------------------------------------- energy
    StatCard("Energia") {
        if (s.period == Period.TOTAL) {
            Text(
                if (s.fromCounters) "Totali dai contatori dell'inverter (dall'installazione)."
                else "Totali dei giorni salvati sul telefono${s.firstDay?.let { " dal " + it.format(DateTimeFormatter.ofPattern("d MMMM yyyy", IT)) } ?: ""}.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }
        TileGrid(
            listOf(
                Tile("Produzione", kwh(t.pv), SolarColor),
                Tile("Consumo", kwh(t.load), HomeColor),
                Tile("Prelevata dalla rete", kwh(t.gridImport), GridColor),
                Tile("Immessa in rete", kwh(t.gridExport), GridColor),
                Tile("Caricata in batteria", kwh(t.charge), BatteryColor),
                Tile("Scaricata dalla batteria", kwh(t.discharge), BatteryColor),
            ),
        )
        val dayCount = if (s.period == Period.TOTAL && s.fromCounters) 0 else maxOf(s.days.size, t.days)
        if (s.period != Period.DAY && dayCount > 1) {
            Spacer(Modifier.height(8.dp))
            val best = s.days.maxByOrNull { it.pv }
            Text(
                "Media giornaliera: ${kwh(t.pv / dayCount)} prodotti, ${kwh(t.load / dayCount)} consumati" +
                    (best?.let { "\nGiorno migliore: ${it.date.format(DateTimeFormatter.ofPattern("d MMMM", IT))} con ${kwh(it.pv)}" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val peak = s.days.maxOfOrNull { it.maxPv } ?: 0.0
        if (peak > 0) {
            Text("Picco di produzione: ${com.energeticefficiency.fortis.Format.power(peak)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    // ---------------------------------------------------------------- where the energy goes
    if (t.pv > 0 || t.load > 0) {
        val direct = (t.pv - t.gridExport - t.charge).coerceAtLeast(0.0)
        StatCard("Dove va l'energia") {
            if (t.pv > 0) {
                Text("Produzione fotovoltaica", style = MaterialTheme.typography.labelLarge)
                Stacked(listOf(direct to HomeColor, t.charge to BatteryColor, t.gridExport to GridColor))
                Legend(listOf("Casa ${pct(direct / t.pv)}" to HomeColor, "Batteria ${pct(t.charge / t.pv)}" to BatteryColor, "Rete ${pct(t.gridExport / t.pv)}" to GridColor))
                Spacer(Modifier.height(12.dp))
            }
            if (t.load > 0) {
                val fromPv = direct.coerceAtMost(t.load)
                Text("Consumo della casa coperto da", style = MaterialTheme.typography.labelLarge)
                Stacked(listOf(fromPv to SolarColor, t.discharge to BatteryColor, t.gridImport to GridColor))
                val sum = fromPv + t.discharge + t.gridImport
                if (sum > 0) Legend(listOf("Sole ${pct(fromPv / sum)}" to SolarColor, "Batteria ${pct(t.discharge / sum)}" to BatteryColor, "Rete ${pct(t.gridImport / sum)}" to GridColor))
            }
        }
    }

    // ---------------------------------------------------------------- efficiency
    StatCard("Efficienza") {
        Ratio("Autoconsumo", t.selfConsumption, "Quota della produzione usata in casa o in batteria invece di essere immessa in rete.", SolarColor)
        Ratio("Autosufficienza", t.selfSufficiency, "Quota dei consumi coperta dall'impianto senza prelevare dalla rete.", HomeColor)
        Ratio("Efficienza del sistema", t.systemEfficiency, "Energia consegnata (casa, rete, batteria) rispetto a quella entrata (sole, rete, batteria): misura le perdite di conversione.", BrandOrange)
        Ratio("Efficienza della batteria", t.batteryEfficiency, "Energia scaricata rispetto a quella caricata nel periodo (dipende anche dalla carica a inizio e fine periodo).", BatteryColor)
    }

    // ---------------------------------------------------------------- battery
    val minSoc = s.days.mapNotNull { it.minSoc }.minOrNull()
    val maxSoc = s.days.mapNotNull { it.maxSoc }.maxOrNull()
    val soh = (data["battery_soh"] as? Number)?.toDouble()
    val cycles = t.batteryCycles(settings)
    if (t.charge > 0 || t.discharge > 0 || soh != null) {
        StatCard("Batteria") {
            TileGrid(
                listOfNotNull(
                    if (settings.batteryKwh > 0) Tile("Capacità", "%.1f kWh".format(IT, settings.batteryKwh), BatteryColor) else null,
                    cycles?.let { Tile("Cicli completi", "%.1f".format(IT, it), BatteryColor) },
                    soh?.let { Tile("Salute (SOH)", "${it.toInt()} %", BatteryColor) },
                    (data["battery_soc"] as? Number)?.let { Tile("Carica attuale", "${it.toInt()} %", BatteryColor) },
                    minSoc?.let { Tile("Carica minima", "${it.toInt()} %", BatteryColor) },
                    maxSoc?.let { Tile("Carica massima", "${it.toInt()} %", BatteryColor) },
                    (data["battery_temperature"] as? Number)?.let { Tile("Temperatura", "%.1f °C".format(IT, it.toDouble()), BatteryColor) },
                ),
            )
        }
    }

    // ---------------------------------------------------------------- money
    StatCard("Risparmio") {
        TileGrid(
            listOf(
                Tile("Risparmio totale", euro(t.savings(settings)), BrandOrange),
                Tile("Guadagno da immissione", euro(t.gridExport * settings.sellPrice), GridColor),
                Tile("Spesa senza impianto", euro(t.costWithout(settings)), HomeColor),
                Tile("Spesa con impianto", euro(t.cost(settings)), HomeColor),
            ),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Stima con energia acquistata a ${"%.3f".format(IT, settings.buyPrice)} €/kWh e venduta a ${"%.3f".format(IT, settings.sellPrice)} €/kWh. " +
                "Puoi cambiare i prezzi in Impostazioni › Statistiche.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    // ---------------------------------------------------------------- environment
    StatCard("Ambiente") {
        TileGrid(
            listOf(
                Tile("CO₂ evitata", if (t.co2Avoided(settings) >= 1000) "%.2f t".format(IT, t.co2Avoided(settings) / 1000) else "%.0f kg".format(IT, t.co2Avoided(settings)), BatteryColor),
                Tile("Alberi equivalenti", "%.1f".format(IT, t.trees(settings)), BatteryColor),
                Tile("Petrolio risparmiato", "%.0f kg".format(IT, t.oilSavedKg()), BatteryColor),
            ),
        )
    }
}

@Composable
private fun EnergyBars(labels: List<String>, values: List<EnergyTotals?>, labelEvery: Int = 1) {
    StatCard("Produzione e consumo") {
        BarChart(
            labels,
            listOf(
                BarSeries("Produzione", SolarColor, values.map { (it?.pv ?: 0.0).toFloat() }),
                BarSeries("Consumo", HomeColor, values.map { (it?.load ?: 0.0).toFloat() }),
            ),
            unit = "kWh", labelEvery = labelEvery,
        )
        Spacer(Modifier.height(8.dp))
        Legend(listOf("Produzione" to SolarColor, "Consumo" to HomeColor))
    }
    StatCard("Rete e batteria") {
        BarChart(
            labels,
            listOf(
                BarSeries("Immessa", GridColor, values.map { (it?.gridExport ?: 0.0).toFloat() }),
                BarSeries("Prelevata", BrandOrange, values.map { (it?.gridImport ?: 0.0).toFloat() }),
                BarSeries("Scarica batteria", BatteryColor, values.map { (it?.discharge ?: 0.0).toFloat() }),
            ),
            unit = "kWh", labelEvery = labelEvery, height = 160.dp,
        )
        Spacer(Modifier.height(8.dp))
        Legend(listOf("Immessa in rete" to GridColor, "Prelevata dalla rete" to BrandOrange, "Scaricata dalla batteria" to BatteryColor))
    }
}

private data class Tile(val label: String, val value: String, val color: Color)

@Composable
private fun TileGrid(tiles: List<Tile>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tile ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(tile.color, CircleShape))
                            Spacer(Modifier.width(6.dp))
                            Text(tile.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(tile.value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Ratio(label: String, value: Double?, help: String, color: Color) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(value?.let { pct(it) } ?: "—", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { (value ?: 0.0).toFloat() },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        Spacer(Modifier.height(4.dp))
        Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Stacked(parts: List<Pair<Double, Color>>) {
    val total = parts.sumOf { it.first.coerceAtLeast(0.0) }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(14.dp).clip(RoundedCornerShape(7.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        if (total > 0) parts.forEach { (v, c) ->
            if (v > 0) Box(Modifier.weight((v / total).toFloat()).fillMaxSize().background(c))
        }
    }
}

@Composable
internal fun StatCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
}

private fun kwh(v: Double) = if (v >= 1000) "%.2f MWh".format(IT, v / 1000) else "%.1f kWh".format(IT, v)
private fun pct(v: Double) = "%.0f %%".format(IT, v * 100)
private fun euro(v: Double) = "%.2f €".format(IT, v)
