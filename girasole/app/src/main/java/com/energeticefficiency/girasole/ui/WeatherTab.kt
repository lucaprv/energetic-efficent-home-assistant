package com.energeticefficiency.girasole.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.energeticefficiency.fortis.Format
import com.energeticefficiency.fortis.ui.LineChart
import com.energeticefficiency.fortis.ui.LineSeries
import com.energeticefficiency.girasole.PlantState
import com.energeticefficiency.girasole.domain.WeatherCode
import com.energeticefficiency.girasole.domain.estimatedPower
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun WeatherTab(state: PlantState, onSettings: () -> Unit, modifier: Modifier) = Page(modifier) {
    val place = state.plant.place
    if (place == null) {
        Panel("Dove si trova l'impianto?") {
            Text("Scegli la località per vedere il meteo e la produzione prevista.")
            Button(onClick = onSettings) { Text("Imposta la località") }
        }
        return@Page
    }
    state.weatherError?.let { Panel("Meteo non aggiornato", MaterialTheme.colorScheme.errorContainer) { Text(it) } }
    val f = state.forecast
    if (f == null) {
        if (state.weatherError == null) Text("Carico le previsioni…")
        return@Page
    }
    val today = LocalDate.now()
    val hm = DateTimeFormatter.ofPattern("HH:mm")
    Panel(place.name) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(skyIcon(f.now.code, f.now.isDay), null, Modifier.size(56.dp), tint = skyTint(f.now.code, f.now.isDay))
            Spacer(Modifier.width(16.dp))
            Column {
                Text("${f.now.temperature.roundToInt()}°", style = MaterialTheme.typography.displaySmall)
                Text(WeatherCode.text(f.now.code))
            }
        }
        f.days.firstOrNull { it.date == today }?.let { d ->
            if (d.sunrise != null && d.sunset != null) Note("Sole dalle ${d.sunrise!!.format(hm)} alle ${d.sunset!!.format(hm)}")
        }
    }
    val curve = f.hours.filter { it.time.toLocalDate() == today }
        .map { it.time.hour.toFloat() to estimatedPower(it.radiation, state.plant.kwp).toFloat() }
    if (curve.size > 1) {
        Panel("Produzione prevista oggi") { LineChart(listOf(LineSeries("Prevista", SunColor, curve, fill = true)), "W", height = 160.dp) }
    }
    Panel("Prossimi giorni") {
        f.days.forEach { d ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(skyIcon(d.code), WeatherCode.text(d.code), Modifier.size(24.dp), tint = skyTint(d.code))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (d.date == today) "Oggi" else d.date.format(DateTimeFormatter.ofPattern("EEEE d", Locale.ITALY)))
                    Note("${d.min.roundToInt()}° / ${d.max.roundToInt()}°")
                }
                Text(Format.energy(d.production(state.plant.kwp)), style = MaterialTheme.typography.titleSmall)
            }
        }
        Note(
            "Stima indicativa per ${Format.number(state.plant.kwp, "kWp")}, calcolata dal sole previsto su una superficie orizzontale: " +
                "non considera inclinazione, orientamento e ombre.",
        )
    }
    val uri = LocalUriHandler.current
    Text(
        "Dati meteo: Open-Meteo.com (CC BY 4.0)",
        Modifier.clickable { uri.openUri("https://open-meteo.com/") }.padding(vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
    )
}
