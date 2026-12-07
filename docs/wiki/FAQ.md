# FAQ

### Serve una connessione a Internet o il cloud Solarman?
No. L'integrazione parla con l'inverter solo in rete locale (o via cavo). Il logger Solarman, se presente,
continua comunque a mandare i dati al cloud, quindi l'app resta funzionante.

### Posso usare insieme l'app Solarman e questa integrazione?
Sì: l'app passa dal cloud, non si collega al logger in locale. Evita invece di usare in parallelo un'altra
integrazione locale (es. ha-solarman) sullo stesso logger.

### Dove trovo il numero di serie del logger?
Sull'etichetta del datalogger (la chiavetta Wi-Fi inserita nell'inverter): sono 10 cifre. Non è il seriale
dell'inverter. In alternativa `python tools/fortis_cli.py discover` lo mostra se il logger risponde alla ricerca.

### Meglio logger Solarman o cavo RS485?
Il cavo RS485 è più affidabile (nessun limite di connessioni, nessun Wi-Fi). Il logger è più comodo perché non
richiede cablaggi. Se hai timeout frequenti con il logger, passa al cavo o a un adattatore RS485-Wi-Fi tipo EW11.

### L'integrazione può danneggiare l'inverter?
In sola lettura (default) no: legge solo registri. Con **Abilita controlli** può cambiare le impostazioni, come
farebbe l'app o il display: usa i controlli con attenzione, vedi [Controlli e automazioni](Controlli-e-automazioni).

### Perché la potenza di rete è positiva quando immetto?
È la convenzione della tabella registri Afore: `Grid power` > 0 = immissione, < 0 = prelievo. Per la
batteria `Battery power` > 0 = scarica, < 0 = carica. Per invertirle usa un sensore template, vedi [Custom Sensors](Custom-Sensors#potenze-con-segno-separato).

### Ho un inverter Afore trifase / un rebrand diverso: funziona?
Il profilo incluso è per gli ibridi monofase (Inverter Type 200-299). Per altri modelli serve un profilo con la
loro mappa registri: vedi [Profili dei registri](Profili-dei-registri). Se hai la tabella registri del tuo modello,
apri una issue.

### Posso collegare più inverter?
Sì, aggiungi l'integrazione una volta per inverter. Sulla stessa linea RS485 ognuno deve avere un indirizzo Modbus diverso.

### Ogni quanto vengono aggiornati i dati?
Valori istantanei ogni 10 s (modificabile da **Configura**), energia ogni 60 s, impostazioni ogni 5 minuti e
dopo ogni scrittura, informazioni del dispositivo ogni ora.

### Che cosa significa il codice di guasto che vedo?
Il sensore **Faults and alarms** mostra codice e nome del guasto dalla tabella Afore (es. `C01 GridLossFault`).
Le famiglie sono elencate in [Entità](Entita#guasti-e-allarmi); per il dettaglio consulta il manuale dell'inverter.
