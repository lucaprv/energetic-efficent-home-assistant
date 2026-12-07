# Dashboards

Esempi di card per una dashboard dell'inverter. Per la **dashboard Energia** di Home Assistant (statistiche e
grafici di produzione/consumo) vedi [Dashboard Energia](Dashboard-Energia).

Per usare un esempio: modifica la dashboard → **Aggiungi card** → **Manuale** e incolla lo YAML. Gli ID entità
sono quelli che ottieni rinominando il dispositivo in `Inverter` (vedi [Naming Scheme](Naming-Scheme#id-entità-più-corti)).

## Panoramica

```yaml
type: grid
columns: 2
square: false
cards:
  - type: tile
    entity: sensor.inverter_pv_power
    name: Fotovoltaico
  - type: tile
    entity: sensor.inverter_load_power
    name: Casa
  - type: tile
    entity: sensor.inverter_grid_power
    name: Rete (+ immissione)
  - type: tile
    entity: sensor.inverter_battery_power
    name: Batteria (+ scarica)
  - type: tile
    entity: sensor.inverter_running_state
    name: Stato
  - type: tile
    entity: sensor.inverter_faults_and_alarms
    name: Guasti
```

## Batteria

```yaml
type: vertical-stack
cards:
  - type: gauge
    entity: sensor.inverter_battery_soc
    name: Batteria
    min: 0
    max: 100
    needle: true
    severity:
      red: 0
      yellow: 20
      green: 50
  - type: entities
    entities:
      - entity: sensor.inverter_battery_state
        name: Stato
      - entity: sensor.inverter_battery_power
        name: Potenza (+ scarica / − carica)
      - entity: sensor.inverter_battery_voltage
        name: Tensione
      - entity: sensor.inverter_battery_temperature
        name: Temperatura
      - entity: sensor.inverter_battery_soh
        name: Stato di salute
```

## Grafico della giornata

```yaml
type: history-graph
title: Oggi
hours_to_show: 24
entities:
  - entity: sensor.inverter_pv_power
    name: FV
  - entity: sensor.inverter_load_power
    name: Casa
  - entity: sensor.inverter_grid_power
    name: Rete
  - entity: sensor.inverter_battery_power
    name: Batteria
```

## Energia di oggi

```yaml
type: glance
title: Energia di oggi
columns: 3
entities:
  - entity: sensor.inverter_today_pv_production
    name: Prodotta
  - entity: sensor.inverter_today_load_consumption
    name: Consumata
  - entity: sensor.inverter_today_energy_import
    name: Prelevata
  - entity: sensor.inverter_today_energy_export
    name: Immessa
  - entity: sensor.inverter_today_battery_charge
    name: In batteria
  - entity: sensor.inverter_today_battery_discharge
    name: Dalla batteria
```

## Flusso di energia

La card nativa **Distribuzione energetica** (`energy-distribution`) mostra i flussi della giornata a partire dalla
dashboard Energia: configura prima quella.

```yaml
type: energy-distribution
link_dashboard: true
```

Per un flusso **in tempo reale** è molto usata la card [Power Flow Card Plus](https://github.com/flixlix/power-flow-card-plus)
(da installare con HACS → Frontend). Con le convenzioni Afore la potenza di rete va invertita, la batteria no:

```yaml
type: custom:power-flow-card-plus
entities:
  solar:
    entity: sensor.inverter_pv_power
  grid:
    entity: sensor.inverter_grid_power
    invert_state: true          # Afore: + = immissione, la card vuole + = prelievo
  battery:
    entity: sensor.inverter_battery_power
    state_of_charge: sensor.inverter_battery_soc
  home:
    entity: sensor.inverter_load_power
```

Se i flussi di batteria o rete appaiono al contrario, aggiungi o togli `invert_state: true` per quella voce, oppure
usa i sensori separati per direzione di [Custom Sensors](Custom-Sensors#potenze-con-segno-separato).

## Controlli

Card per le impostazioni più usate (servono **Abilita controlli**, vedi [Controlli e automazioni](Controlli-e-automazioni)):

```yaml
type: entities
title: Gestione batteria
entities:
  - entity: select.inverter_ems_mode
    name: Modalità
  - type: section
    label: Carica da rete programmata
  - entity: switch.inverter_timed_ac_charging
    name: Attiva
  - entity: time.inverter_ac_charge_1_start
    name: Inizio
  - entity: time.inverter_ac_charge_1_end
    name: Fine
  - entity: number.inverter_ac_charge_power
    name: Potenza
  - entity: number.inverter_ac_charge_max_soc
    name: Fino al SOC
  - type: section
    label: Limiti
  - entity: number.inverter_battery_min_soc
    name: SOC minimo
  - entity: number.inverter_on_grid_min_soc
    name: SOC minimo con rete
```

## Diagnostica

```yaml
type: entities
title: Inverter
entities:
  - entity: sensor.inverter_inverter_temperature
    name: Temperatura inverter
  - entity: sensor.inverter_grid_voltage
    name: Tensione rete
  - entity: sensor.inverter_grid_frequency
    name: Frequenza rete
  - entity: sensor.inverter_grid_code
    name: Codice di rete
  - entity: sensor.inverter_battery_brand
    name: Marca batteria
  - entity: sensor.inverter_meter_type
    name: Contatore
```
