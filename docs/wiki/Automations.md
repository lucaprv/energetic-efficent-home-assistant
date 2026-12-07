# Automations

Esempi pronti di automazioni. Si incollano in **Impostazioni → Automazioni → Crea automazione → ⋮ → Modifica in YAML**
(senza la riga `automation:` e il trattino iniziale) oppure in `automations.yaml`.

Gli ID entità sono quelli che ottieni rinominando il dispositivo in `Inverter`
(vedi [Naming Scheme](Naming-Scheme#id-entità-più-corti)). Le automazioni che scrivono sull'inverter richiedono
**Abilita controlli** (vedi [Controlli e automazioni](Controlli-e-automazioni)).

> Scrivi sull'inverter solo quando un valore deve davvero cambiare, non a ogni aggiornamento di un sensore:
> molti inverter salvano le impostazioni in una memoria con cicli di scrittura limitati.

## Notifiche

### Guasto o allarme

```yaml
automation:
  - alias: "Inverter: guasto o allarme"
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

### Blackout: l'inverter è passato in off-grid

```yaml
automation:
  - alias: "Inverter: mancanza rete"
    triggers:
      - trigger: state
        entity_id: sensor.inverter_running_state
        to: "Off grid"
    actions:
      - action: notify.notify
        data:
          title: "Blackout"
          message: >
            Manca la rete, la casa va a batteria ({{ states('sensor.inverter_battery_soc') }} %).
  - alias: "Inverter: rete tornata"
    triggers:
      - trigger: state
        entity_id: sensor.inverter_running_state
        from: "Off grid"
        to: "On grid"
    actions:
      - action: notify.notify
        data:
          message: "La rete è tornata."
```

Le opzioni dello stato sono in [Entità](Entita#stato-batteria-e-stato-di-funzionamento).

### Batteria quasi scarica

```yaml
automation:
  - alias: "Batteria sotto il 15 %"
    triggers:
      - trigger: numeric_state
        entity_id: sensor.inverter_battery_soc
        below: 15
    actions:
      - action: notify.notify
        data:
          message: "Batteria al {{ states('sensor.inverter_battery_soc') }} %."
```

### Inverter non raggiungibile

Avvisa se l'integrazione non riesce a leggere l'inverter per 10 minuti (logger spento, Wi-Fi, cavo…).

```yaml
automation:
  - alias: "Inverter non raggiungibile"
    triggers:
      - trigger: state
        entity_id: sensor.inverter_pv_power
        to: "unavailable"
        for:
          minutes: 10
    actions:
      - action: notify.notify
        data:
          message: "Home Assistant non riesce a leggere l'inverter da 10 minuti."
```

## Carica della batteria

### Carica notturna dalla rete se domani è nuvoloso

Imposta una volta sola dalla pagina del dispositivo: `AC charge 1 start` = 00:00, `AC charge 1 end` = 06:00,
`AC charge power` = 50 %, `AC charge max SOC` = 80 %. L'automazione accende la carica da rete solo quando la
previsione di produzione per domani è bassa (qui con l'integrazione Forecast.Solar).

```yaml
automation:
  - alias: "Carica notturna se domani è nuvoloso"
    triggers:
      - trigger: time
        at: "23:30:00"
    actions:
      - if:
          - condition: numeric_state
            entity_id: sensor.energy_production_tomorrow
            below: 10
        then:
          - action: switch.turn_on
            target:
              entity_id: switch.inverter_timed_ac_charging
        else:
          - action: switch.turn_off
            target:
              entity_id: switch.inverter_timed_ac_charging
```

### Quanto caricare in base alla previsione

Variante: carica sempre di notte, ma tanto più quanto meno sole è previsto.

```yaml
automation:
  - alias: "SOC di carica notturna dalla previsione"
    triggers:
      - trigger: time
        at: "23:30:00"
    actions:
      - variables:
          previsione: "{{ states('sensor.energy_production_tomorrow') | float(0) }}"
          soc: "{{ 90 if previsione < 5 else 60 if previsione < 15 else 30 }}"
      - if:
          - condition: template
            value_template: "{{ states('number.inverter_ac_charge_max_soc') | float(0) != soc | float }}"
        then:
          - action: number.set_value
            target:
              entity_id: number.inverter_ac_charge_max_soc
            data:
              value: "{{ soc }}"
```

### Tenere carica la batteria prima di un temporale

Alza il SOC minimo con rete quando è prevista un'allerta (qui un `input_boolean` che accendi tu o un'altra
automazione meteo), così la batteria resta di riserva per un eventuale blackout.

```yaml
automation:
  - alias: "Riserva batteria per temporale"
    triggers:
      - trigger: state
        entity_id: input_boolean.allerta_temporale
    actions:
      - action: number.set_value
        target:
          entity_id: number.inverter_on_grid_min_soc
        data:
          value: "{{ 80 if trigger.to_state.state == 'on' else 20 }}"
```

## Fasce orarie

### Cambiare l'orario di una fascia

```yaml
action: time.set_value
target:
  entity_id: time.inverter_ac_charge_1_end
data:
  time: "05:30:00"
```

### Orari diversi d'estate e d'inverno

```yaml
automation:
  - alias: "Fascia di carica stagionale"
    triggers:
      - trigger: time
        at: "12:00:00"
    conditions:
      - condition: template
        value_template: "{{ now().day == 1 and now().month in [4, 10] }}"
    actions:
      - action: time.set_value
        target:
          entity_id: time.inverter_ac_charge_1_end
        data:
          time: "{{ '05:00:00' if now().month == 4 else '07:00:00' }}"
```

## Bloccare la scarica

### Non scaricare la batteria mentre carichi l'auto

Con un caricatore che espone uno stato (qui `binary_sensor.wallbox_in_carica`): mentre l'auto carica, la batteria
di casa non deve svuotarsi nell'auto.

Imposta una volta `Discharge block 1 start` = 00:00 e `Discharge block 1 end` = 23:59, poi:

```yaml
automation:
  - alias: "Blocco scarica durante la ricarica auto"
    triggers:
      - trigger: state
        entity_id: binary_sensor.wallbox_in_carica
    actions:
      - action: "switch.turn_{{ 'on' if trigger.to_state.state == 'on' else 'off' }}"
        target:
          entity_id: switch.inverter_timed_discharge_block
```

## Modalità di lavoro

### Priorità vendita nelle ore di prezzo alto

```yaml
automation:
  - alias: "Export first nelle ore di punta"
    triggers:
      - trigger: time
        at: "18:00:00"
        id: punta
      - trigger: time
        at: "21:00:00"
        id: fine
    actions:
      - action: select.select_option
        target:
          entity_id: select.inverter_ems_mode
        data:
          option: "{{ 'Export first' if trigger.id == 'punta' else 'Self use' }}"
```

Valuta bene prima di usarla: con *Export first* l'inverter dà precedenza all'immissione, e il comportamento esatto
della batteria dipende dal firmware. Prova a mano e osserva prima di automatizzare.

Hai un'automazione utile da condividere? Aprila come
[issue](https://github.com/lucaprv/energetic-efficent-home-assistant/issues) e la aggiungiamo qui.
