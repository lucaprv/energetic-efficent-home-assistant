package com.energeticefficiency.fortis.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.energeticefficiency.fortis.AlarmWorker
import com.energeticefficiency.fortis.AppPrefs
import com.energeticefficiency.fortis.AppViewModel
import com.energeticefficiency.fortis.BuildConfig
import com.energeticefficiency.fortis.UiState
import com.energeticefficiency.fortis.core.Alarm
import com.energeticefficiency.fortis.core.AlarmType
import com.energeticefficiency.fortis.core.StatsSettings

/** Pages of the settings menu. */
enum class SettingsPage(val title: String) {
    MENU("Impostazioni"),
    NOTIFICATIONS("Notifiche"),
    SECURITY("Sicurezza"),
    STATS("Statistiche"),
    INFO("Info"),
    HELP("Guida"),
    DISCLAIMER("Disclaimer"),
    LICENSES("Licenze"),
}

const val DEVELOPER = "Gianluca Privitera"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsHost(
    vm: AppViewModel,
    state: UiState,
    page: SettingsPage,
    onPage: (SettingsPage) -> Unit,
    onClose: () -> Unit,
) {
    val back: () -> Unit = {
        when (page) {
            SettingsPage.MENU -> onClose()
            SettingsPage.HELP, SettingsPage.DISCLAIMER, SettingsPage.LICENSES -> onPage(SettingsPage.INFO)
            else -> onPage(SettingsPage.MENU)
        }
    }
    BackHandler(onBack = back)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(page.title) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
            )
        },
    ) { padding ->
        val modifier = Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())
        when (page) {
            SettingsPage.MENU -> MenuPage(state, onPage, onConnection = vm::editSettings, modifier)
            SettingsPage.NOTIFICATIONS -> NotificationsPage(state, modifier)
            SettingsPage.SECURITY -> SecurityPage(onChanged = vm::passwordChanged, modifier)
            SettingsPage.STATS -> StatsSettingsPage(onClearHistory = vm::clearHistory, demo = state.config.demo, modifier)
            SettingsPage.INFO -> InfoPage(onPage, modifier)
            SettingsPage.HELP -> TextPage(HELP, modifier)
            SettingsPage.DISCLAIMER -> TextPage(DISCLAIMER, modifier)
            SettingsPage.LICENSES -> TextPage(LICENSES, modifier)
        }
    }
}

@Composable
private fun MenuItem(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MenuPage(state: UiState, onPage: (SettingsPage) -> Unit, onConnection: () -> Unit, modifier: Modifier) {
    val prefs = AppPrefs(LocalContext.current)
    Column(modifier) {
        val c = state.config
        MenuItem(Icons.Filled.Router, "Collegamento", when {
            c.demo -> "Modalità demo"
            c.usesHomeAssistant && c.usesLocal -> "Automatico: in casa o Home Assistant"
            c.usesHomeAssistant -> "Home Assistant"
            else -> "In casa · ${c.host}"
        }, onConnection)
        HorizontalDivider()
        MenuItem(Icons.Filled.Notifications, "Notifiche", if (prefs.notificationsOn) "Allarmi attivi" else "Disattivate") { onPage(SettingsPage.NOTIFICATIONS) }
        HorizontalDivider()
        MenuItem(Icons.Filled.Lock, "Sicurezza", if (prefs.passwordSet) "Protetta da password" else "Nessuna password") { onPage(SettingsPage.SECURITY) }
        HorizontalDivider()
        MenuItem(Icons.Filled.BarChart, "Statistiche", "Prezzi dell'energia e fattore CO₂") { onPage(SettingsPage.STATS) }
        HorizontalDivider()
        MenuItem(Icons.Filled.Info, "Info", "Guida, disclaimer, sviluppatore") { onPage(SettingsPage.INFO) }
    }
}

// -------------------------------------------------------------------- notifications

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun ThresholdSlider(label: String, value: Int, range: IntRange, step: Int, unit: String, enabled: Boolean, onDone: (Int) -> Unit) {
    var v by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.padding(horizontal = 32.dp)) {
        Text("$label: ${v.toInt()} $unit", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = v,
            onValueChange = { v = (Math.round(it / step) * step).toFloat() },
            onValueChangeFinished = { onDone(v.toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first) / step - 1,
            enabled = enabled,
        )
    }
}

@Composable
private fun NotificationsPage(state: UiState, modifier: Modifier) {
    val context = LocalContext.current
    val prefs = remember { AppPrefs(context) }
    var on by remember { mutableStateOf(prefs.notificationsOn) }
    var record by remember { mutableStateOf(prefs.backgroundRecording) }
    var alarms by remember { mutableStateOf(prefs.alarms) }
    var permissionDenied by remember { mutableStateOf(false) }

    fun apply() {
        prefs.notificationsOn = on
        prefs.backgroundRecording = record
        prefs.alarms = alarms
        if (!on) prefs.activeAlarmKeys = emptySet()
        AlarmWorker.schedule(context)
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        on = granted
        apply()
    }

    Column(modifier) {
        Text(
            "L'app controlla l'impianto anche quando è chiusa, circa ogni 15 minuti (l'intervallo minimo di Android), " +
                "e ti avvisa quando compare una delle anomalie scelte. Funziona con il collegamento in casa e con Home Assistant, " +
                "non in modalità demo.",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.config.demo) {
            Text("Sei in modalità demo: le notifiche partiranno quando collegherai l'impianto vero.",
                Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        SwitchRow("Notifiche allarmi", "Avvisi sulle anomalie dell'impianto", on) { want ->
            if (want && Build.VERSION.SDK_INT >= 33 && !AlarmWorker.canNotify(context)) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                on = want
                apply()
            }
        }
        if (permissionDenied) {
            Text("Permesso negato: attiva le notifiche per questa app nelle impostazioni di Android.",
                Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        SwitchRow("Registra i dati in background", "Salva le letture per le statistiche anche ad app chiusa", record) {
            record = it
            apply()
        }

        SectionTitle("Quali notifiche ricevere")
        AlarmType.entries.forEach { type ->
            SwitchRow(type.title, type.description, type in alarms.enabled, enabled = on) { checked ->
                alarms = alarms.copy(enabled = if (checked) alarms.enabled + type else alarms.enabled - type)
                apply()
            }
            when (type) {
                AlarmType.BATTERY_LOW -> ThresholdSlider("Soglia", alarms.batteryLowSoc, 5..50, 5, "%", on && type in alarms.enabled) {
                    alarms = alarms.copy(batteryLowSoc = it); apply()
                }
                AlarmType.TEMPERATURE -> ThresholdSlider("Soglia", alarms.temperatureMax, 45..85, 5, "°C", on && type in alarms.enabled) {
                    alarms = alarms.copy(temperatureMax = it); apply()
                }
                AlarmType.GRID_IMPORT -> ThresholdSlider("Soglia", alarms.gridImportMaxW, 1000..6000, 500, "W", on && type in alarms.enabled) {
                    alarms = alarms.copy(gridImportMaxW = it); apply()
                }
                else -> {}
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(
            onClick = {
                if (!AlarmWorker.canNotify(context)) {
                    if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    AlarmWorker.notify(context, Alarm(AlarmType.FAULTS, "TEST", "Notifica di prova", "Le notifiche dell'impianto funzionano."))
                }
            },
            modifier = Modifier.padding(horizontal = 16.dp),
        ) { Text("Invia una notifica di prova") }
        Spacer(Modifier.height(24.dp))
    }
}

// -------------------------------------------------------------------- security

@Composable
private fun SecurityPage(onChanged: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val prefs = remember { AppPrefs(context) }
    var hasPassword by remember { mutableStateOf(prefs.passwordSet) }
    var current by remember { mutableStateOf("") }
    var pw1 by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var lockAfter by remember { mutableStateOf(prefs.lockAfterMinutes) }
    var confirmRemove by remember { mutableStateOf(false) }

    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (hasPassword) "L'app è protetta da password: viene chiesta all'apertura e dopo un periodo in background."
            else "Puoi proteggere l'app con una password, chiesta ogni volta che la apri.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (hasPassword) {
            OutlinedTextField(current, { current = it; error = null }, Modifier.fillMaxWidth(), label = { Text("Password attuale") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        }
        OutlinedTextField(pw1, { pw1 = it; error = null }, Modifier.fillMaxWidth(), label = { Text(if (hasPassword) "Nuova password" else "Password") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        OutlinedTextField(pw2, { pw2 = it; error = null }, Modifier.fillMaxWidth(), label = { Text("Ripeti la password") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        Button(onClick = {
            error = when {
                hasPassword && !prefs.checkPassword(current) -> "La password attuale non è corretta."
                pw1.length < 4 -> "Usa almeno 4 caratteri."
                pw1 != pw2 -> "Le due password non coincidono."
                else -> null
            }
            if (error == null) {
                prefs.setPassword(pw1)
                hasPassword = true
                current = ""; pw1 = ""; pw2 = ""
                onChanged()
                Toast.makeText(context, "Password salvata", Toast.LENGTH_SHORT).show()
            }
        }) { Text(if (hasPassword) "Cambia password" else "Imposta password") }

        if (hasPassword) {
            HorizontalDivider()
            Text("Chiedi di nuovo la password dopo", style = MaterialTheme.typography.titleSmall)
            val options = listOf(0 to "Subito", 1 to "1 min", 5 to "5 min", 30 to "30 min")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (minutes, label) ->
                    SegmentedButton(
                        selected = lockAfter == minutes,
                        onClick = { lockAfter = minutes; prefs.lockAfterMinutes = minutes },
                        shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    ) { Text(label) }
                }
            }
            HorizontalDivider()
            TextButton(onClick = {
                if (!prefs.checkPassword(current)) error = "Per togliere la password scrivi quella attuale." else confirmRemove = true
            }) { Text("Togli la password", color = MaterialTheme.colorScheme.error) }
        }
        Text(
            "Se dimentichi la password puoi solo cancellare i dati dell'app dalle impostazioni di Android (le impostazioni e lo storico andranno persi).",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Togliere la password?") },
            text = { Text("L'app si aprirà senza chiedere nulla.") },
            confirmButton = {
                TextButton(onClick = {
                    prefs.clearPassword(); hasPassword = false; current = ""; confirmRemove = false; onChanged()
                }) { Text("Togli") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Annulla") } },
        )
    }
}

// -------------------------------------------------------------------- statistics

@Composable
private fun StatsSettingsPage(onClearHistory: () -> Unit, demo: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val prefs = remember { AppPrefs(context) }
    val initial = remember { prefs.stats }
    var buy by remember { mutableStateOf(initial.buyPrice.toString().replace('.', ',')) }
    var sell by remember { mutableStateOf(initial.sellPrice.toString().replace('.', ',')) }
    var co2 by remember { mutableStateOf(initial.co2PerKwh.toString().replace('.', ',')) }
    var confirmClear by remember { mutableStateOf(false) }
    fun parse(s: String) = s.trim().replace(',', '.').toDoubleOrNull()
    val valid = listOf(buy, sell, co2).all { (parse(it) ?: -1.0) >= 0 }

    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Valori usati per calcolare risparmio e benefici ambientali nella sezione Statistiche.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val number = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        OutlinedTextField(buy, { buy = it }, Modifier.fillMaxWidth(), label = { Text("Prezzo energia acquistata (€/kWh)") }, singleLine = true, keyboardOptions = number)
        OutlinedTextField(sell, { sell = it }, Modifier.fillMaxWidth(), label = { Text("Prezzo energia immessa (€/kWh)") }, singleLine = true, keyboardOptions = number)
        OutlinedTextField(co2, { co2 = it }, Modifier.fillMaxWidth(), label = { Text("CO₂ della rete (kg/kWh)") }, singleLine = true, keyboardOptions = number,
            supportingText = { Text("Valore indicativo per l'Italia: 0,25 kg/kWh") })
        Button(enabled = valid, onClick = {
            prefs.stats = StatsSettings(parse(buy)!!, parse(sell)!!, parse(co2)!!)
            Toast.makeText(context, "Salvato", Toast.LENGTH_SHORT).show()
        }) { Text("Salva") }
        HorizontalDivider()
        Text("Storico", style = MaterialTheme.typography.titleSmall)
        Text(
            "Le letture sono salvate solo su questo telefono: un riepilogo per ogni giorno e l'andamento delle potenze degli ultimi 90 giorni." +
                if (demo) " In modalità demo lo storico è simulato e separato da quello vero." else "",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = { confirmClear = true }) { Text("Cancella lo storico") }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Cancellare lo storico?") },
            text = { Text("Le statistiche ripartiranno da zero. I totali dei contatori dell'inverter restano disponibili.") },
            confirmButton = { TextButton(onClick = { onClearHistory(); confirmClear = false }) { Text("Cancella") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Annulla") } },
        )
    }
}

// -------------------------------------------------------------------- info

@Composable
private fun InfoPage(onPage: (SettingsPage) -> Unit, modifier: Modifier) {
    Column(modifier) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Fortis Inverter", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text("Versione ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider()
        MenuItem(Icons.AutoMirrored.Filled.HelpOutline, "Guida", "Come usare l'app") { onPage(SettingsPage.HELP) }
        HorizontalDivider()
        MenuItem(Icons.Filled.Gavel, "Disclaimer", "Limitazione di responsabilità") { onPage(SettingsPage.DISCLAIMER) }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Column {
                Text("Sviluppatore", style = MaterialTheme.typography.bodyLarge)
                Text(DEVELOPER, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider()
        MenuItem(Icons.Filled.Code, "Licenze", "Componenti open source usati") { onPage(SettingsPage.LICENSES) }
        HorizontalDivider()
        Text(
            "App indipendente, non affiliata né approvata dai produttori dell'inverter o del logger.",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Simple formatted text: lines starting with "# " are headings. */
@Composable
private fun TextPage(text: String, modifier: Modifier) {
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        text.trimIndent().split("\n\n").forEach { block ->
            if (block.startsWith("# ")) {
                Text(block.removePrefix("# "), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            } else {
                Text(block, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private val HELP = """
# Cosa fa l'app

Fortis Inverter legge i dati dell'inverter ibrido Fortis / Afore (FRT-6M-SLP e modelli compatibili) e li mostra sul telefono: produzione fotovoltaica, consumi della casa, batteria, rete, energia giornaliera e totale, stato e allarmi.

# Collegamento

Impostazioni › Collegamento. Puoi scegliere fra tre modi:

• In casa: il telefono parla direttamente con la chiavetta Wi-Fi dell'inverter (protocollo Solarman V5, porta 8899) o con un convertitore Modbus TCP. Tocca "Cerca" per trovare la chiavetta in rete, oppure inserisci IP e numero di serie (è stampato sull'etichetta della chiavetta).

• Home Assistant: l'app legge i sensori dell'integrazione Fortis dal tuo Home Assistant, anche fuori casa. Serve l'indirizzo (per esempio https://casa.duckdns.org:8123 o l'indirizzo Nabu Casa) e un token di accesso a lunga durata, che crei in Home Assistant dal tuo profilo › Sicurezza.

• Automatico: in casa usa la chiavetta, fuori casa passa da solo a Home Assistant.

Con "Prova la modalità demo" vedi l'app con dati simulati, senza impianto.

# Le schede

• Casa: il riepilogo con l'immagine dell'impianto e i valori principali.

• Flusso: le potenze istantanee e la direzione dell'energia fra fotovoltaico, batteria, rete e casa.

• Statistiche: grafici e indicatori per giorno, settimana, mese, anno e totale. Puoi scorrere i periodi con le frecce.

• Dati: tutti i valori letti dall'inverter, divisi per gruppo.

• Dispositivo: modello, numero di serie, firmware e allarmi attivi.

# Statistiche

• Autoconsumo: quanta parte della produzione usi in casa o accumuli in batteria invece di immetterla in rete.

• Autosufficienza: quanta parte dei consumi copri con l'impianto senza prelevare dalla rete.

• Efficienza del sistema: rapporto fra l'energia consegnata e quella entrata; la differenza sono le perdite di conversione.

• Efficienza della batteria: energia scaricata rispetto a quella caricata.

• Cicli completi: energia scaricata divisa per la capacità della batteria.

• Risparmio: energia autoconsumata per il prezzo di acquisto più energia immessa per il prezzo di vendita. I prezzi si cambiano in Impostazioni › Statistiche.

Le statistiche si basano sulle letture salvate sul telefono, quindi si riempiono col tempo. Per non avere buchi lascia attiva la registrazione in background (Impostazioni › Notifiche). I totali "dall'installazione" vengono invece dai contatori dell'inverter.

# Notifiche

In Impostazioni › Notifiche attivi gli avvisi e scegli quali ricevere: guasti dell'inverter, impianto non raggiungibile, mancanza di rete, batteria scarica, temperatura alta, prelievo elevato, fotovoltaico fermo, batteria carica. Il controllo avviene circa ogni 15 minuti anche ad app chiusa. Se il telefono è in risparmio energetico Android può ritardarlo.

# Password

In Impostazioni › Sicurezza puoi proteggere l'app con una password e scegliere dopo quanto tempo in background viene richiesta.

# Problemi comuni

• "Nessuna risposta": controlla di essere sulla stessa rete Wi-Fi dell'inverter e il numero di serie della chiavetta.

• Home Assistant risponde 401: il token è sbagliato o scaduto.

• Mancano valori: alcuni dati dipendono dal modello e dal firmware dell'inverter.
"""

private val DISCLAIMER = """
# Limitazione di responsabilità

Questa applicazione è fornita "così com'è", gratuitamente, senza garanzie di alcun tipo, esplicite o implicite, comprese quelle di funzionamento, accuratezza dei dati, idoneità a uno scopo particolare e assenza di errori.

Lo sviluppatore, $DEVELOPER, non è responsabile di danni diretti o indiretti, perdite economiche, guasti, malfunzionamenti dell'impianto, dell'inverter, della batteria o di altri apparecchi, perdita di dati, mancati risparmi o mancati avvisi derivanti dall'uso o dall'impossibilità di usare l'app.

# Dati e stime

I valori mostrati sono letti dall'inverter o da Home Assistant e possono essere imprecisi, incompleti o in ritardo. Le statistiche economiche e ambientali (risparmio, CO₂, alberi, petrolio) sono stime indicative calcolate con parametri modificabili e non hanno valore contabile o fiscale. Per fatturazione, incentivi e misure ufficiali fanno fede i contatori del distributore e del GSE.

# Notifiche

Le notifiche sono un aiuto e non sostituiscono i sistemi di protezione e di allarme dell'impianto. Possono arrivare in ritardo o non arrivare (rete assente, risparmio energetico del telefono, app chiusa forzatamente). Non affidarti all'app per la sicurezza di persone o cose.

# Uso improprio

L'app è pensata per la sola lettura e il monitoraggio del proprio impianto. È vietato usarla per accedere a impianti di altri senza autorizzazione, per modificare parametri dell'inverter o per qualunque scopo illecito. Qualsiasi intervento sull'impianto elettrico va fatto da un installatore qualificato, nel rispetto delle norme vigenti. L'utente è l'unico responsabile dell'uso che fa dell'app e delle informazioni che fornisce.

# Marchi

Fortis, Afore, Solarman e Home Assistant sono marchi dei rispettivi proprietari. Questa app è indipendente e non è affiliata, sponsorizzata o approvata da essi.

Usando l'app accetti queste condizioni.
"""

private val LICENSES = """
# Componenti open source

• Mappa dei registri dell'inverter: derivata da ha-solarman (David Rapan), licenza MIT.

• AndroidX, Jetpack Compose, Material Components, WorkManager: Apache License 2.0, The Android Open Source Project.

• Kotlin, kotlinx.coroutines, kotlinx.serialization: Apache License 2.0, JetBrains.

• SnakeYAML Engine: Apache License 2.0.

I testi completi delle licenze sono disponibili nel repository del progetto.
"""
