# Girasole FV

Seconda app Android del progetto, separata da [Fortis Inverter](../android/README.md) e installabile accanto ad essa.
Mostra l'impianto fotovoltaico in tempo reale, con meteo e grafici a 5 minuti. È in **sola lettura**: non scrive
nessun registro dell'inverter. Nome, icona e grafica sono originali.

## Schermate

- **Impianto**: stato del collegamento, allarmi e meteo; casa illustrata con i flussi tra sole, casa, batteria e rete;
  consigli per usare più energia propria; schede Sole, Batteria, Rete e Casa con i valori di oggi, mese,
  anno e totale.
- **Grafici**: giorno (medie di 5 minuti), mese e anno.
- **Meteo**: situazione attuale, produzione prevista oggi e nei prossimi giorni.
- **Inverter**: modello, guasti, valori letti e totali dall'installazione.
- **Allarmi**: guasti e condizioni anomale all'ultima lettura (nessuna notifica ad app chiusa).

L'app salva una lettura al minuto mentre è aperta e circa una ogni 15 minuti in background (il minimo consentito da
Android), quindi il grafico del giorno è completo a 5 minuti solo nelle ore in cui l'app è rimasta aperta.

## Collegamento

1. **In casa**: IP e porta del logger Solarman (8899) e numero di serie del logger, con ricerca automatica sul Wi-Fi.
   In alternativa Modbus TCP o RS485-TCP.
2. **Fuori casa**: un secondo indirizzo con la sua porta (No-IP, DuckDNS, VPN). L'app prova prima quello di casa e, se
   non risponde, passa da sola a questo; ogni 5 minuti riprova quello di casa.
3. **Home Assistant**, facoltativo, tramite l'integrazione Fortis.

> ⚠️ Il protocollo del logger non ha password né cifratura: richiede solo il numero di serie, che viaggia in chiaro. Se la
> porta 8899 è aperta su internet, chi la trova può leggere l'inverter e cambiarne le impostazioni. È meglio una VPN
> sul router (per esempio WireGuard), aprendo solo la porta della VPN.

Il logger accetta poche connessioni: se compaiono timeout chiudi le altre app che lo usano.

## Meteo

Dati di [Open-Meteo](https://open-meteo.com/) (CC BY 4.0), senza chiave. Il servizio gratuito è per uso **non
commerciale**: per distribuire l'app a clienti serve un loro abbonamento. La stima di produzione è
`radiazione orizzontale × kWp × 0,8` e non considera inclinazione, orientamento e ombre.

## Sviluppo

```
android/gradlew -p girasole -PcoreOnly :domain:test    # senza Android SDK
android/gradlew -p girasole :app:assembleRelease       # APK
```

- `../android/core`: protocolli, registri, client Home Assistant e demo, in comune con l'app Fortis.
- `domain/`: meteo, stima, medie a 5 minuti, consigli (Kotlin puro).
- `app/`: Jetpack Compose. Storico, impostazioni di collegamento, etichette e grafici sono compilati dai file
  dell'app Fortis (vedi `sharedSources` in `app/build.gradle.kts`), senza copie.
- La CI (`.github/workflows/girasole.yml`) prova l'app su un emulatore con logger e meteo simulati.

### Firma

Le release sono firmate con una chiave segreta che non è nel repository. La CI la legge dal segreto GitHub
`GIRASOLE_SIGNING`, una sola riga: `<password>:<keystore PKCS12 in base64>`. Senza il segreto la CI esegue le prove ma
non pubblica l'APK. Conserva una copia della chiave: se va persa non si possono più pubblicare aggiornamenti
installabili sopra la versione precedente.
