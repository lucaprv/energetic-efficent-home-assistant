# Controlli e automazioni

> ⚠️ I controlli scrivono direttamente le impostazioni dell'inverter. Un valore sbagliato può scaricare la
> batteria fino al minimo, impedirne la carica o cambiare il comportamento verso la rete. Cambia una cosa alla
> volta e controlla sul display o nell'app che l'inverter faccia quello che ti aspetti.

## Attivare i controlli

I controlli sono **spenti di default**. Per attivarli:
*Impostazioni → Dispositivi e servizi → Fortis / Afore Inverter → Configura → Abilita controlli*.
L'integrazione si ricarica e compaiono le entità di configurazione (sezione *Configurazione* della pagina del dispositivo).

Con i controlli spenti l'integrazione non manda **mai** comandi di scrittura all'inverter.

Ogni scrittura viene subito riletta: se l'inverter rifiuta o corregge il valore, l'entità mostra quello reale.
I numeri hanno limiti (min/max) controllati prima di scrivere; un valore fuori limite dà un errore e non viene inviato.

> Evita automazioni che scrivono ogni pochi secondi: molti inverter salvano le impostazioni in memoria non
> volatile, che ha un numero limitato di cicli di scrittura. Scrivi solo quando il valore deve cambiare.

## Modalità EMS

Entità **EMS mode** (holding 2500):

| Opzione | Comportamento |
|---|---|
| **Self use** (autoconsumo) | il FV alimenta la casa, il surplus carica la batteria, poi va in rete. La batteria copre i consumi quando il FV non basta. È la modalità normale |
| **Charge first** (priorità carica) | il FV carica prima la batteria |
| **Export first** (priorità vendita) | il FV va prima in rete |
| **Battery maintenance** | manutenzione batteria |
| **Command mode** | la batteria segue il comando di potenza (vedi sotto) |
| **External EMS** | la batteria è gestita da un EMS esterno |
| **Peak shaving**, **Imbalance compensation**, **Q compensation** | funzioni avanzate, lasciale stare se non sai a cosa servono |

## Fasce orarie

Ci sono quattro tipi di fascia, ognuno con un **interruttore** che lo abilita e fino a **4 fasce** (inizio/fine):

| Interruttore | Fasce | Parametri |
|---|---|---|
| **Timed AC charging** (carica da rete programmata) | AC charge 1…4 start/end | `AC charge power` (%), `AC charge max SOC` |
| **Timed forced charging** (carica forzata) | Forced charge 1…4 start/end | `Forced charge power` (%), `Forced charge max SOC` |
| **Timed forced discharging** (scarica forzata) | Forced discharge 1…4 start/end | `Forced discharge power` (%), `Forced discharge min SOC` |
| **Timed discharge block** (blocco scarica) | Discharge block 1…4 start/end | – |

Le fasce 2-4 di carica forzata, scarica forzata e blocco scarica sono disattivate di default: attivale se ti servono.

## Altre impostazioni

| Entità | Significato |
|---|---|
| `Battery min SOC` / `Battery max SOC` | limiti generali della batteria |
| `On-grid min SOC` | SOC sotto cui la batteria smette di scaricare quando c'è rete (di solito per tenere una riserva per il backup) |
| `Backup (EPS) output` | abilita l'uscita backup |
| `ECO mode` | disattivata di default |
| `Battery max charge/discharge current` | disattivate di default; non superare i limiti della batteria |
| `Active power limit` (%) | limite della potenza attiva in uscita; disattivata di default |
| `Grid export limit` (W) | limite di immissione; disattivata di default (vedi avviso) |
| `Restart inverter` | pulsante, riavvia l'inverter; disattivato di default |

> ⚠️ **Grid export limit** (holding 2039-2040) è in **W** nel protocollo v1.4, ma nel vecchio protocollo T6
> era una **percentuale** (0,1 %). Prima di abilitarlo controlla la versione di protocollo nella diagnostica
> e il valore attuale letto dall'integrazione: se ti sembra una percentuale, non usarlo.

## Command mode

Per comandare la batteria direttamente (es. da un EMS in Home Assistant):

1. `EMS mode` → **Command mode**;
2. `Battery charge/discharge command` → acceso (scrive 0xAA) per eseguire il comando, spento (0xBB) per fermarlo;
3. `Battery power command` (W, da −6000 a 6000): secondo la tabella Afore > 0 = scarica, < 0 = carica.
   **Verifica il segno sul tuo inverter** con una potenza bassa prima di usarlo in un'automazione.

Torna in **Self use** quando hai finito.

## Esempi di automazione

Negli esempi gli ID entità sono indicativi: i tuoi dipendono dal nome del dispositivo
(apri l'entità → ⚙️ → **ID entità**).

### Caricare la batteria dalla rete di notte (tariffa bioraria)

Imposta una volta sola dalla pagina del dispositivo: `AC charge 1 start` = 00:00, `AC charge 1 end` = 06:00,
`AC charge power` = 50 %, `AC charge max SOC` = 80 %. Poi accendi o spegni la carica con un'automazione,
ad esempio solo se la previsione di produzione per domani è bassa:

```yaml
automation:
  - alias: "Carica notturna se domani è nuvoloso"
    triggers:
      - trigger: time
        at: "23:30:00"
    actions:
      - choose:
          - conditions:
              - condition: numeric_state
                entity_id: sensor.energy_production_tomorrow   # es. integrazione Forecast.Solar
                below: 10
            sequence:
              - action: switch.turn_on
                target:
                  entity_id: switch.inverter_timed_ac_charging
        default:
          - action: switch.turn_off
            target:
              entity_id: switch.inverter_timed_ac_charging
```

### Cambiare l'orario di una fascia

```yaml
action: time.set_value
target:
  entity_id: time.inverter_ac_charge_1_end
data:
  time: "05:30:00"
```

### Tenere carica la batteria prima di un temporale

```yaml
action: number.set_value
target:
  entity_id: number.inverter_on_grid_min_soc
data:
  value: 80
```

### Notifica in caso di guasto

```yaml
automation:
  - alias: "Inverter in errore"
    triggers:
      - trigger: state
        entity_id: sensor.inverter_faults_and_alarms
    conditions:
      - condition: template
        value_template: "{{ trigger.to_state.state not in ['OK', 'unknown', 'unavailable'] }}"
    actions:
      - action: notify.notify
        data:
          title: "Inverter"
          message: "Guasti/allarmi attivi: {{ trigger.to_state.state }}"
```
