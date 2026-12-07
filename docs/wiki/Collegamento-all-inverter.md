# Collegamento all'inverter

L'integrazione parla con l'inverter in **Modbus**, sempre in locale. Ci sono quattro modi per arrivarci:

| Collegamento | Quando sceglierlo | Cosa serve | Parametri |
|---|---|---|---|
| **Datalogger Solarman** (Wi-Fi/LAN, protocollo V5) | hai già il logger nell'inverter e non vuoi cablare nulla | IP del logger + numero di serie del logger | TCP 8899 |
| **Cavo RS485** (Modbus RTU) | Home Assistant è vicino all'inverter; il modo più affidabile | adattatore USB-RS485 | 9600 8N1, indirizzo 1 |
| **RS485-Ethernet/Wi-Fi trasparente** (RTU su TCP) | vuoi il cavo RS485 ma Home Assistant è lontano | es. Elfin EW11, USR-TCP232 | di solito porta 8899 |
| **Gateway Modbus TCP** | hai un adattatore RS485 che fa da gateway Modbus TCP | adattatore in modalità Modbus TCP | porta 502 |

## Datalogger Solarman

Il datalogger Wi-Fi/LAN Solarman (la chiavetta inserita nell'inverter che manda i dati all'app) espone sulla
rete locale la porta **TCP 8899** con il protocollo **Solarman V5**: dentro ogni pacchetto viaggia un normale
frame Modbus RTU, accompagnato dal numero di serie del logger.

Ti servono due dati:

1. **Indirizzo IP del logger.** Lo trovi nella lista dei client DHCP del router. Conviene assegnargli un
   IP fisso (prenotazione DHCP) così non cambia dopo un riavvio.
2. **Numero di serie del logger.** È il numero a **10 cifre** stampato sull'etichetta del logger
   (spesso inizia con 27, 23, 17…). **Non è il seriale dell'inverter**: con un seriale sbagliato il logger
   semplicemente non risponde. Se il logger risponde alla ricerca automatica (UDP 48899) Home Assistant lo
   compila da solo.

Limiti da conoscere:

- Il logger accetta **poche connessioni contemporanee**. Se usi anche un'altra integrazione (es. ha-solarman)
  o strumenti di test in parallelo possono comparire timeout. Usa una sola integrazione alla volta.
- Il logger continua a mandare i dati al cloud Solarman: l'app resta funzionante.
- Alcuni firmware del logger chiudono la porta 8899 dopo un aggiornamento. Se smette di rispondere, controlla
  che la porta sia ancora aperta (es. con `python tools/fortis_cli.py discover`, vedi
  [Strumento da riga di comando](Strumento-da-riga-di-comando)).

## Cavo RS485 (Modbus RTU)

È il collegamento più stabile: nessun limite di connessioni, nessuna dipendenza dal Wi-Fi.

Cosa serve:

- un adattatore **USB-RS485** (va bene uno qualsiasi basato su CH340, FTDI o CP2102);
- un cavo a doppino intrecciato (va bene un cavo di rete, usando una coppia).

Cablaggio:

1. Individua sull'inverter la porta **RS485 / COM** (morsettiera o connettore). La posizione esatta dei pin
   **A (+)** e **B (−)** è sul manuale d'installazione dell'inverter.
2. Collega **A → A** e **B → B** dell'adattatore. Se non ricevi risposte, prova a invertire A e B: alcuni
   adattatori hanno le etichette scambiate.
3. Se l'adattatore ha il morsetto **GND**, collegalo alla massa RS485 dell'inverter (se presente): aiuta
   con cavi lunghi.
4. Per tratte lunghe (decine di metri) abilita la resistenza di terminazione da 120 Ω sull'adattatore, se ce l'ha.

Parametri di default Afore: **9600 baud, 8 bit, nessuna parità, 1 bit di stop (8N1), indirizzo Modbus 1**.

> **Datalogger e RS485 insieme.** Su molti inverter il datalogger Solarman usa la stessa linea RS485 interna.
> Due "master" sulla stessa linea si disturbano: se colleghi il cavo RS485 togli il logger, oppure usa la
> porta RS485 dedicata (se l'inverter ne ha una separata da quella del logger). Controlla il manuale.

In Home Assistant OS l'adattatore compare come `/dev/ttyUSB0` o, meglio, con un percorso stabile tipo
`/dev/serial/by-id/usb-1a86_USB_Serial-if00-port0`. Usa il percorso *by-id*: non cambia se colleghi altri
dispositivi USB.

## Adattatore RS485-Ethernet/Wi-Fi (RTU su TCP)

Adattatori come **Elfin EW11**, **EW11A**, **USR-TCP232-304/410s** collegano la linea RS485 alla rete e
inoltrano i frame Modbus RTU così come sono ("modalità trasparente").

Configurazione tipica dell'adattatore:

- seriale: **9600, 8, N, 1**, nessun controllo di flusso;
- protocollo: **None / Transparent** (non Modbus TCP);
- server TCP in ascolto, porta (es.) **8899**;
- numero massimo di client: almeno 1, meglio 2-3 se vuoi fare test in parallelo.

In Home Assistant scegli **Adattatore RS485-Ethernet/Wi-Fi (RTU su TCP)** e inserisci IP e porta.

## Gateway Modbus TCP

Se l'adattatore è configurato come **gateway Modbus TCP** (protocollo *Modbus TCP ↔ RTU*), traduce lui i
frame. In Home Assistant scegli **Gateway Modbus TCP**, porta **502** di default.

> Non sai quale modalità usa il tuo adattatore? Prova prima *RTU su TCP*; se non risponde prova *Modbus TCP*.
> Nella pagina web dell'adattatore la modalità si chiama di solito "Protocol: None" (trasparente) oppure
> "Modbus TCP to RTU".

## Indirizzo Modbus (slave ID)

Di default è **1**. Si cambia dal display dell'inverter (menu comunicazione / indirizzo RS485). Se hai più
inverter sulla stessa linea RS485, ognuno deve avere un indirizzo diverso e va aggiunto in Home Assistant
come un'integrazione separata.
