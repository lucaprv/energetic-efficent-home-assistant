# Risoluzione dei problemi

## Prima di tutto: attiva il log di debug

Aggiungi in `configuration.yaml` e riavvia:

```yaml
logger:
  default: warning
  logs:
    custom_components.fortis: debug
```

Oppure, senza riavviare: pagina dell'integrazione → **⋮ → Abilita il debug**, riproduci il problema, poi
**Disabilita il debug** e scarica il file di log.

Con il debug attivo vedi ogni richiesta e risposta Modbus (`SENT PDU` / `RECV PDU`), i tentativi falliti e i
blocchi che non si riescono a leggere. Lo stesso dettaglio, dal PC e senza Home Assistant, lo ottieni con lo
[strumento da riga di comando](Strumento-da-riga-di-comando) e l'opzione `-v`.

## Diagnostica

Pagina del dispositivo → **⋮ → Scarica diagnostica**. Il file contiene configurazione, identità dell'inverter
(modello, Inverter Type, firmware, versione protocollo), profilo e ultimi valori letti. IP, numero di serie del
logger e numero di serie dell'inverter sono oscurati, quindi puoi allegarlo a una issue.

## Problemi di connessione

### "Il logger non risponde" (Solarman)

- **Numero di serie del logger sbagliato.** È la causa più comune: il logger ignora le richieste con un seriale
  diverso dal suo. Usa le 10 cifre sull'etichetta del **logger**, non quelle dell'inverter. Puoi verificarlo con
  `python tools/fortis_cli.py discover`.
- **IP sbagliato o cambiato.** Controlla nel router; meglio assegnare un IP fisso al logger.
- **Porta 8899 chiusa.** Alcuni logger dopo un aggiornamento firmware non accettano più connessioni locali.
  Prova `nc -vz <ip> 8899` (o `Test-NetConnection <ip> -Port 8899` su Windows).
- **Rete diversa / VLAN.** Home Assistant deve poter raggiungere il logger in TCP. La ricerca automatica (UDP
  48899, broadcast) funziona solo nella stessa sottorete, ma non è necessaria: basta inserire il seriale a mano.

### "Inverter non raggiungibile" (RS485)

- A e B invertiti: scambiali e riprova.
- Baud rate / parità / indirizzo diversi dai default (9600 8N1, indirizzo 1): controlla nel menu comunicazione
  del display.
- Logger Solarman e cavo RS485 sulla stessa linea: due master si disturbano, vedi
  [Collegamento all'inverter](Collegamento-all-inverter#cavo-rs485-modbus-rtu).
- La porta seriale non è quella giusta o è usata da un altro add-on: usa il percorso `/dev/serial/by-id/...`.

### Adattatore RTU su TCP / Modbus TCP non risponde

- Controlla che la modalità dell'adattatore corrisponda a quella scelta (*trasparente* = RTU su TCP,
  *Modbus TCP to RTU* = Modbus TCP).
- Parametri seriali dell'adattatore: 9600 8N1.
- Numero massimo di client TCP dell'adattatore: se è 1 e c'è un'altra connessione aperta, la tua viene rifiutata.

## Entità "non disponibili"

- **Tutte**: la lettura fallisce. Guarda il log: con il debug attivo vedi `Reading block … failed`.
  L'integrazione riprova a ogni ciclo, e se all'avvio l'inverter non risponde Home Assistant ritenta il
  caricamento da solo più tardi.
- **Solo alcune**: probabilmente il firmware non supporta quei registri (nel log c'è
  `Register … not supported by this inverter`). Se ti servono, apri una issue con la diagnostica.
- **Ogni tanto, per pochi minuti**: con il logger Solarman qualche lettura persa è normale (Wi-Fi, logger
  occupato a inviare i dati al cloud). Se succede spesso vedi la sezione successiva.

## Timeout frequenti con Solarman

- Un'altra integrazione o l'app locale sta usando il logger: tienine una sola.
- Intervallo di lettura troppo basso: portalo a 15-30 s in **Configura**.
- Segnale Wi-Fi debole sul logger: controlla l'RSSI nella pagina web del logger.

## Valori strani

| Sintomo | Spiegazione |
|---|---|
| `Grid power` positivo mentre prelevi | convenzione Afore: positivo = immissione. Vedi [Entità](Entita#convenzioni-di-segno) |
| `Battery power` negativo mentre carica | convenzione Afore: negativo = carica |
| Contatori *Today* azzerati a un'ora strana | l'orologio dell'inverter non è giusto: correggilo dal display o dall'app |
| Contatori che tornano indietro | succede se l'inverter si resetta; Home Assistant gestisce i `total_increasing` come un nuovo ciclo |
| Avviso `Inverter type … is outside the range` | l'inverter non è un ibrido monofase: il profilo potrebbe non essere corretto, vedi [Profili dei registri](Profili-dei-registri) |

## I controlli non compaiono

- **Abilita controlli** è spento: *Configura → Abilita controlli*.
- Alcuni controlli sono disattivati di default (vedi [Entità](Entita)): attivali dall'elenco entità.

## Una scrittura dà errore

- Il valore è fuori dai limiti min/max dell'entità: viene rifiutato prima di essere inviato.
- L'inverter risponde con un'eccezione Modbus: quel registro non è scrivibile su questo firmware o il valore non è
  accettato. Il messaggio d'errore in Home Assistant riporta il dettaglio.

## Segnalare un problema

Apri una [issue](https://github.com/lucaprv/energetic-efficent-home-assistant/issues) con:

1. modello dell'inverter e collegamento usato;
2. il file di **diagnostica**;
3. il log con il debug attivo (togli eventuali dati personali);
4. cosa ti aspettavi e cosa è successo.
