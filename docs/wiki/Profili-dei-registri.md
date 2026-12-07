# Profili dei registri

Tutto quello che l'integrazione legge e scrive è descritto in un file YAML, il **profilo**, nella cartella
[`custom_components/fortis/profiles/`](https://github.com/lucaprv/energetic-efficent-home-assistant/tree/main/custom_components/fortis/profiles).
Il codice non contiene indirizzi di registro: per aggiungere un sensore o supportare un'altra famiglia di
inverter basta modificare o aggiungere un profilo.

Profilo incluso: **`afore_hybrid_1p.yaml`**, ibridi monofase a batteria bassa tensione (Afore AFxK-SLP e
rebrand come Fortis FRT-6M-SLP; il registro input 6 deve valere 200-299).

## Fonte dei registri

*Register parameter table of Afore inverter (external) v1.4_20231205 – Classification of hybrid Inverter.*

- Indirizzi **decimali, base 0**, come nella tabella Afore.
- **Input** (funzione 0x04) = dati di funzionamento, **holding** (0x03 lettura, 0x06/0x10 scrittura) = impostazioni.
- Valori a 32 bit con la **parola alta per prima**.

Gli altri documenti di protocollo sono elencati in [Documentation](Documentation).

### Tipi di inverter (input 6)

| Valore | Tipo |
|---|---|
| 0-99 | monofase di rete |
| 100-199 | trifase di rete |
| 200-299 | **ibrido monofase** (questo profilo) |
| 300-399 | ibrido trifase |

## Struttura del file

```yaml
info:
  manufacturer: Afore
  model: Single phase LV hybrid
  inverter_types: [200, 299]  # intervallo accettato per input 6 (fuori intervallo = solo un avviso)
  max_gap: 16                 # unisce letture separate da al massimo N registri inutilizzati
  max_size: 100               # massimo numero di registri per lettura

defaults: { code: 0x04, interval: 10 }

identity:                     # letti una volta all'avvio (seriale, modello, firmware…)
  - { key: serial_number, name: Serial number, address: 41, type: ascii, count: 8 }

groups:
  - name: Battery             # le chiavi del gruppo (code, interval, entity_category, type, platform…) valgono per tutti i suoi item
    interval: 10
    items:
      - key: battery_power    # id stabile -> unique_id dell'entità "<seriale>_battery_power"
        name: Battery power
        address: 2007         # decimale, base 0, come nelle tabelle Afore
        type: s32             # u16 s16 u32 s32 ascii hm faults (32 bit = parola alta per prima)
        scale: 1              # valore = grezzo * scale
        unit: W
        device_class: power
        state_class: measurement
```

L'integrazione raggruppa da sola gli item vicini in poche letture (rispettando `max_gap` e `max_size`), così
anche con decine di sensori bastano poche richieste per ciclo.

## Chiavi degli item

| Chiave | Significato |
|---|---|
| `key` | identificativo stabile; **non cambiarlo** dopo il rilascio, altrimenti l'entità cambia |
| `name` | nome dell'entità |
| `address` | indirizzo del registro (decimale, base 0) |
| `type` | `u16` (default), `s16`, `u32`, `s32`, `ascii`, `hm`, `faults` |
| `count` | numero di registri (per `ascii` e `faults`) |
| `scale` | moltiplicatore: valore = grezzo × scale |
| `unit`, `device_class`, `state_class`, `icon` | come in Home Assistant |
| `code` | 0x04 input (default) o 0x03 holding. Le piattaforme scrivibili leggono sempre con 0x03 |
| `interval` | secondi tra una lettura e l'altra |
| `lookup` | `{grezzo: "testo"}`: sensore enum o opzioni di una selezione |
| `platform` | `sensor` (default), `select`, `number`, `switch`, `time`, `button` |
| `bit` | legge/modifica/scrive un singolo bit (es. FuncEn 206-207) |
| `value_on` / `value_off` | valori grezzi di un interruttore (es. 0xAA / 0xBB) |
| `press` | valore grezzo scritto da un pulsante |
| `min` / `max` / `step` | limiti di un numero in unità fisiche; `max: rated_power` usa la potenza nominale (input 7-8) |
| `write_code` | 0x06 o 0x10 (default: 0x06 per 1 registro, 0x10 per 2) |
| `enabled` | `false` = entità disattivata di default |
| `entity_category` | `diagnostic` o `config` |
| `description` | mostrata come attributo |

Tipi speciali:

- `hm`: un orario salvato come `ora << 8 | minuti` (diventa un'entità `time`).
- `faults`: decodifica i registri input 3000-3027 con la tabella guasti generata da `tools/extract_faults.py`.

> Evita come chiavi YAML `on:` / `off:` / `yes:` / `no:`: YAML 1.1 le trasforma in booleani. Per gli
> interruttori usa `value_on` / `value_off`.

## Aggiungere un sensore

Esempio: la tensione della stringa PV3 su un modello con tre stringhe (indirizzo ipotetico, controllalo sulla
tabella registri):

```yaml
  - name: PV
    items:
      # …
      - { key: pv3_voltage, name: PV3 voltage, address: 561, scale: 0.1, unit: V, device_class: voltage, state_class: measurement }
```

1. Prova prima il registro con `python tools/fortis_cli.py … raw 4 561 1`.
2. Aggiungi l'item al profilo e riavvia Home Assistant (o ricarica l'integrazione).
3. Lancia i test (`pytest`), che controllano anche la validità del profilo.

## Aggiungere un modello

1. Copia `afore_hybrid_1p.yaml` con un nome nuovo, es. `afore_hybrid_3p.yaml`.
2. Aggiorna `info` (modello, `inverter_types`) e gli indirizzi secondo la tabella registri del modello.
3. Il nuovo profilo compare da solo nel campo **Profilo registri** della configurazione.
4. Apri una pull request: vedi [Sviluppo](Sviluppo).
