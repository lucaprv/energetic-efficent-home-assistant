# Configurazione

## Aggiungere l'inverter

**Impostazioni → Dispositivi e servizi → Aggiungi integrazione → Fortis / Afore Inverter.**
Il primo passo chiede come è collegato Home Assistant all'inverter (vedi
[Collegamento all'inverter](Collegamento-all-inverter)).

### Datalogger Solarman (due passi)

1. **Indirizzo del logger**: IP e porta (8899).
2. **Numero di serie del logger**: la finestra mostra l'esito della ricerca automatica.
   - ✅ seguito da un numero: il logger ha risposto e il campo è già compilato, controlla che coincida con l'etichetta.
   - ❌: il logger non ha risposto alla ricerca (succede, non è un errore). Scrivi a mano le cifre dell'etichetta.

   Nello stesso passo trovi anche indirizzo Modbus, profilo e *Abilita controlli* (vedi sotto).

### Cavo RS485

| Campo | Valore |
|---|---|
| Porta seriale | scegli dalla lista o scrivi il percorso, es. `/dev/serial/by-id/usb-...` |
| Baud rate | 9600 |
| Parità | None |
| Bit di stop | 1 |

### RTU su TCP / Modbus TCP

IP e porta dell'adattatore (8899 per RTU su TCP, 502 per Modbus TCP).

### Campi comuni

| Campo | Significato |
|---|---|
| **Indirizzo Modbus** | ID slave dell'inverter, di solito 1 |
| **Profilo registri** | `afore_hybrid_1p.yaml` per gli ibridi monofase come Fortis FRT-6M-SLP |
| **Abilita controlli** | spento di default: crea solo sensori (sola lettura). Acceso: crea anche le entità che modificano le impostazioni dell'inverter |

## Cosa succede quando premi Invia

1. L'integrazione si collega e legge i registri d'identità: nome modello, *Inverter Type* (input 6), potenza
   nominale, numero di serie e versioni firmware.
2. Controlla che *Inverter Type* sia nell'intervallo del profilo (**200-299** = ibrido monofase). Se non lo è
   l'inverter viene aggiunto lo stesso, ma nel log compare un avviso: probabilmente serve un altro profilo.
3. Il dispositivo viene registrato con il **numero di serie dell'inverter**: lo stesso inverter non può essere
   aggiunto due volte (se lo riaggiungi con un altro collegamento, i dati di connessione vengono aggiornati).

### Errori possibili

| Messaggio | Cosa controllare |
|---|---|
| *Il logger non risponde* | IP/porta, numero di serie del logger (con un seriale sbagliato non risponde), altre integrazioni collegate allo stesso logger |
| *Inverter non raggiungibile* | IP/porta, cablaggio A/B, baud rate, indirizzo Modbus |
| *Connesso, ma l'inverter non ha restituito dati di identificazione* | profilo sbagliato o inverter non Afore |
| *Inserisci solo le cifre del numero di serie del logger* | il campo accetta solo numeri |

Altri casi in [Risoluzione dei problemi](Risoluzione-dei-problemi).

## Opzioni (dopo l'installazione)

**Impostazioni → Dispositivi e servizi → Fortis / Afore Inverter → Configura**

| Opzione | Default | Significato |
|---|---|---|
| **Intervallo di lettura** | 10 s (5-600) | ogni quanto vengono letti i valori istantanei |
| **Abilita controlli** | come scelto all'inizio | attiva o disattiva le entità di scrittura |

Gli altri gruppi hanno intervalli propri, indipendenti da questa opzione: contatori di energia ogni **60 s**,
impostazioni (controlli) ogni **5 minuti** e subito dopo ogni scrittura, informazioni del dispositivo ogni **ora**.
In pratica ogni gruppo viene letto al primo ciclo utile dopo che il suo intervallo è scaduto.

> Con il datalogger Solarman non scendere sotto i 10 s: il logger è lento e risponde peggio se interrogato troppo spesso.

## Cambiare IP o collegamento

Se cambia l'IP del logger, la via più semplice è aggiungere di nuovo l'integrazione con i dati nuovi: visto che
l'inverter ha lo stesso numero di serie, Home Assistant aggiorna la voce esistente invece di crearne una nuova
(entità e storico restano).

## Dispositivo in Home Assistant

La pagina del dispositivo mostra produttore, modello, *Inverter Type* (come ID modello), numero di serie,
firmware master (come versione software) e versione hardware. Da lì puoi anche scaricare la **diagnostica**
(vedi [Risoluzione dei problemi](Risoluzione-dei-problemi#diagnostica)).
