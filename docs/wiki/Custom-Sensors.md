# Custom Sensors

Sensori calcolati a partire da quelli dell'integrazione, da aggiungere in `configuration.yaml` (oppure come helper
*Template* da **Impostazioni → Dispositivi e servizi → Helper → Crea helper → Template**).

Gli ID entità negli esempi sono quelli che ottieni rinominando il dispositivo in `Inverter`
(vedi [Naming Scheme](Naming-Scheme#id-entità-più-corti)). Se non l'hai fatto, sostituiscili con i tuoi.

Dopo aver modificato `configuration.yaml`: **Strumenti per sviluppatori → YAML → Entità template** (ricarica) oppure
riavvia Home Assistant.

## Potenze con segno separato

Molte card (es. power flow) e alcuni calcoli vogliono potenze sempre positive, separate per direzione.
Ricorda le convenzioni Afore: `Grid power` > 0 = immissione, `Battery power` > 0 = scarica.

```yaml
template:
  - sensor:
      - name: "Rete prelievo"
        unique_id: fortis_grid_import_power
        unit_of_measurement: W
        device_class: power
        state_class: measurement
        state: "{{ [0, -(states('sensor.inverter_grid_power') | float(0))] | max }}"
        availability: "{{ has_value('sensor.inverter_grid_power') }}"
      - name: "Rete immissione"
        unique_id: fortis_grid_export_power
        unit_of_measurement: W
        device_class: power
        state_class: measurement
        state: "{{ [0, states('sensor.inverter_grid_power') | float(0)] | max }}"
        availability: "{{ has_value('sensor.inverter_grid_power') }}"
      - name: "Batteria carica"
        unique_id: fortis_battery_charge_power
        unit_of_measurement: W
        device_class: power
        state_class: measurement
        state: "{{ [0, -(states('sensor.inverter_battery_power') | float(0))] | max }}"
        availability: "{{ has_value('sensor.inverter_battery_power') }}"
      - name: "Batteria scarica"
        unique_id: fortis_battery_discharge_power
        unit_of_measurement: W
        device_class: power
        state_class: measurement
        state: "{{ [0, states('sensor.inverter_battery_power') | float(0)] | max }}"
        availability: "{{ has_value('sensor.inverter_battery_power') }}"
```

## Energia residua in batteria

Usa la capacità impostata nell'inverter (**Battery capacity**, in Ah, sensore diagnostico), la tensione e il SOC.
È una stima: non tiene conto del SOC minimo né del rendimento.

```yaml
template:
  - sensor:
      - name: "Batteria energia residua"
        unique_id: fortis_battery_energy_left
        unit_of_measurement: kWh
        device_class: energy_storage
        state_class: measurement
        state: >
          {{ (states('sensor.inverter_battery_capacity') | float(0)
              * states('sensor.inverter_battery_voltage') | float(0)
              * states('sensor.inverter_battery_soc') | float(0) / 100 / 1000) | round(2) }}
        availability: >
          {{ has_value('sensor.inverter_battery_capacity') and has_value('sensor.inverter_battery_voltage')
             and has_value('sensor.inverter_battery_soc') }}
```

## Autonomia della batteria

Tempo stimato prima che la batteria si scarichi (o si riempia) con la potenza attuale. Richiede il sensore
*Batteria energia residua* qui sopra.

```yaml
template:
  - sensor:
      - name: "Batteria autonomia"
        unique_id: fortis_battery_time_left
        unit_of_measurement: h
        device_class: duration
        state: >
          {% set p = states('sensor.inverter_battery_power') | float(0) %}
          {% set e = states('sensor.batteria_energia_residua') | float(0) %}
          {% set cap = states('sensor.inverter_battery_capacity') | float(0)
                       * states('sensor.inverter_battery_voltage') | float(0) / 1000 %}
          {% if p > 50 %}{{ (e / (p / 1000)) | round(1) }}
          {% elif p < -50 %}{{ ((cap - e) / (-p / 1000)) | round(1) }}
          {% else %}0{% endif %}
        attributes:
          direzione: >
            {% set p = states('sensor.inverter_battery_power') | float(0) %}
            {{ 'scarica' if p > 50 else 'carica' if p < -50 else 'ferma' }}
```

## Autoconsumo e autosufficienza giornalieri

Dai contatori giornalieri dell'inverter (si azzerano a mezzanotte, ora dell'inverter):

- **autoconsumo** = quota della produzione FV usata in casa (o messa in batteria) invece di andare in rete;
- **autosufficienza** = quota dei consumi della casa coperta senza prelevare dalla rete.

```yaml
template:
  - sensor:
      - name: "Autoconsumo oggi"
        unique_id: fortis_self_consumption_today
        unit_of_measurement: "%"
        state_class: measurement
        icon: mdi:home-percent
        state: >
          {% set prod = states('sensor.inverter_today_pv_production') | float(0) %}
          {% set exp = states('sensor.inverter_today_energy_export') | float(0) %}
          {{ ((prod - exp) / prod * 100) | round(0) if prod > 0 else 0 }}
      - name: "Autosufficienza oggi"
        unique_id: fortis_self_sufficiency_today
        unit_of_measurement: "%"
        state_class: measurement
        icon: mdi:home-battery
        state: >
          {% set load = states('sensor.inverter_today_load_consumption') | float(0) %}
          {% set imp = states('sensor.inverter_today_energy_import') | float(0) %}
          {{ ((1 - imp / load) * 100) | round(0) if load > 0 else 0 }}
```

## Prelievo per fascia (bioraria F1 / F23)

Con l'helper **Contatore di utenze** (utility meter) puoi dividere il prelievo dalla rete nelle fasce orarie della
bolletta. Esempio per la tariffa bioraria (F1 = lunedì-venerdì 8-19, F23 = il resto; le festività nazionali sono
tutte F23 e qui non sono gestite):

```yaml
utility_meter:
  prelievo_rete_mensile:
    source: sensor.inverter_total_energy_import
    cycle: monthly
    tariffs: [F1, F23]

automation:
  - alias: "Cambio fascia F1/F23"
    triggers:
      - trigger: time
        at: "08:00:00"
      - trigger: time
        at: "19:00:00"
      - trigger: homeassistant
        event: start
    actions:
      - action: select.select_option
        target:
          entity_id: select.prelievo_rete_mensile
        data:
          option: >
            {{ 'F1' if now().isoweekday() <= 5 and 8 <= now().hour < 19 else 'F23' }}
```

Ottieni `sensor.prelievo_rete_mensile_f1` e `sensor.prelievo_rete_mensile_f23`. Lo stesso schema funziona per
l'immissione (`sensor.inverter_total_energy_export`).

## Media della potenza FV

Per grafici meno nervosi o per automazioni che non devono scattare a ogni nuvola, usa l'helper
**Statistiche** (media su 5 minuti):

```yaml
sensor:
  - platform: statistics
    name: "FV potenza media 5 min"
    unique_id: fortis_pv_power_mean_5m
    entity_id: sensor.inverter_pv_power
    state_characteristic: mean
    max_age:
      minutes: 5
```

Ti servono altri sensori calcolati? Proponili in una
[issue](https://github.com/lucaprv/energetic-efficent-home-assistant/issues).
