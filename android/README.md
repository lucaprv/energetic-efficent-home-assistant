# App Android Fortis Inverter

App per telefono che legge l'inverter **direttamente** sulla rete locale, senza Home Assistant e senza cloud.
Usa lo stesso profilo registri dell'integrazione (`custom_components/fortis/profiles/afore_hybrid_1p.yaml`).

## Installazione

1. Dal telefono apri la pagina **Releases** del repository e scarica l'ultimo `fortis-inverter-<n>.apk`
   (le pull request pubblicano un'anteprima nella pre-release *android-preview*).
2. Aprilo e consenti l'installazione da origini sconosciute quando Android lo chiede.
3. Le versioni successive si installano sopra la precedente, senza perdere le impostazioni.

Serve Android 8.0 o superiore.

## Da dove legge i dati

Nelle impostazioni di collegamento si sceglie la sorgente:

- **In casa**: direttamente dall'inverter sulla rete locale (tabella sotto).
- **Home Assistant**: dall'integrazione Fortis installata in Home Assistant, tramite il suo **indirizzo remoto**
  (Nabu Casa, DuckDNS, VPN…), quindi anche fuori casa. Servono l'indirizzo e un **token di accesso a lungo termine**
  (Home Assistant → profilo → Sicurezza → *Token di accesso a lungo termine*). Con un utente amministratore l'app legge
  tutte le entità e i dati del dispositivo con una sola richiesta (`/api/template`); con un utente normale usa
  `/api/states` e riconosce le entità dal nome.
- **Automatico**: in casa legge dall'inverter; se non risponde passa a Home Assistant e ogni 5 minuti riprova il
  collegamento diretto.

Il token resta salvato solo sul telefono. Usa un indirizzo `https://`: con `http://` su internet il token viaggia in chiaro.

## Collegamento in casa

| Scelta nell'app | Hardware | Porta |
|---|---|---|
| **Chiavetta** | Datalogger Solarman Wi-Fi/LAN (protocollo V5). Serve il numero di serie della chiavetta (10 cifre sull'etichetta). Il pulsante *Cerca* lo trova da solo se il telefono è sulla stessa rete. | 8899 |
| **Modbus TCP** | Adattatore RS485-Ethernet/Wi-Fi in modalità Modbus TCP | 502 |
| **RS485-TCP** | Adattatore RS485-Ethernet/Wi-Fi trasparente (Elfin EW11, USR-TCP232…), 9600 8N1 | 8899 |

Il telefono deve essere sulla stessa rete dell'inverter. La chiavetta Solarman accetta poche connessioni
contemporanee: se l'app va in timeout chiudi le altre app che la usano. L'app si collega solo mentre è aperta.

## Cosa mostra

- **Casa**: riepilogo con la casa illustrata (solare, casa, batteria, rete con potenze e flussi animati, di giorno
  e di notte) e le schede di sintesi: stato inverter, energia in batteria, prodotta e consumata oggi,
  autosufficienza, scambio con la rete.
- **Flusso**: flusso di energia (fotovoltaico, rete, casa, batteria, backup), batteria, energia di oggi con
  percentuale di autoconsumo, stato dell'inverter e guasti attivi. Aggiornamento ogni 10 secondi.
- **Statistiche**: per giorno, settimana, mese, anno e totale. Grafico delle potenze e della carica della batteria
  nella giornata, barre di produzione/consumo e rete/batteria per giorni o mesi; energia prodotta, consumata,
  prelevata, immessa, caricata e scaricata; dove va la produzione e da dove arriva il consumo; autoconsumo,
  autosufficienza, efficienza del sistema e della batteria; cicli, salute (SOH) e carica minima/massima della
  batteria; risparmio in euro (prezzi modificabili), CO₂ evitata, alberi equivalenti, petrolio risparmiato.
  I dati vengono salvati sul telefono a ogni lettura (riepilogo giornaliero e potenze degli ultimi 90 giorni);
  i totali dall'installazione vengono dai contatori dell'inverter. In demo c'è un anno di storico simulato.
- **Dati**: tutti i valori letti, raggruppati; i dati avanzati si attivano con l'apposito filtro.
- **Dispositivo**: modello, numero di serie, tipo, potenza nominale, firmware, batteria e contatore.

**Modalità demo**: dalla schermata di collegamento, *Prova la modalità demo* avvia un inverter simulato da 6 kW con
batteria da 10 kWh. Sole (con stagioni e nuvole), consumi di casa, batteria e rete seguono l'ora del giorno e i
contatori di oggi crescono come su un impianto vero. Utile per vedere l'app senza inverter.

**Impostazioni** (icona ingranaggio):

- *Collegamento*: in casa, Home Assistant o automatico, oppure demo.
- *Notifiche*: allarmi attivabili o disattivabili e scelta di quali ricevere (guasti inverter, impianto non
  raggiungibile, mancanza di rete, batteria scarica, temperatura alta, prelievo elevato, fotovoltaico fermo,
  batteria carica) con le soglie. Il controllo avviene in background circa ogni 15 minuti (WorkManager) e salva
  anche le letture per le statistiche.
- *Sicurezza*: password per aprire l'app, richiesta di nuovo dopo il tempo scelto in background.
- *Statistiche*: prezzi di acquisto/vendita dell'energia, fattore CO₂, cancellazione dello storico.
- *Info*: guida all'uso, disclaimer, sviluppatore (Gianluca Privitera), versione e licenze.

L'app è in **sola lettura**: non scrive nessun registro dell'inverter.

## Sviluppo

```
cd android
./gradlew :core:test                 # protocolli, anche end-to-end contro l'inverter simulato (serve python3 + pyyaml)
./gradlew :app:assembleRelease       # APK (serve l'Android SDK)
./gradlew -PcoreOnly :core:test      # senza Android SDK
```

- `core/`: Kotlin puro, port di `pyfortis` (Modbus RTU/TCP, Solarman V5, profilo YAML, client, ricerca chiavette).
- `app/`: Jetpack Compose + Material 3.
- `tools/fake_inverter_server.py`: avvia l'inverter simulato dei test Python, utile anche per provare l'app da
  emulatore (`python -I android/tools/fake_inverter_server.py solarman --host 0.0.0.0 --port 8899`,
  poi nell'app IP `10.0.2.2`, seriale `2712345678`).
- `tools/gen_faults.py`: rigenera `core/src/main/resources/fortis/faults.tsv` da `pyfortis/faults.py`.
- La CI (`.github/workflows/android.yml`) esegue i test, compila l'APK, lo avvia su un emulatore Android 14 contro
  l'inverter simulato e pubblica l'APK nelle Releases.

L'APK è firmato con la chiave `app/fortis-sideload.jks` presente nel repository, così ogni build aggiorna la
precedente. Prima di una pubblicazione sul Play Store va sostituita con una chiave tenuta segreta.
