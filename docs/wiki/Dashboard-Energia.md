# Dashboard Energia

I contatori di energia sono letti ogni 60 secondi, in **kWh** con risoluzione 0,1 kWh, con
`state_class: total_increasing`: Home Assistant li accetta direttamente nella dashboard Energia.

**Impostazioni → Dashboard → Energia** e collega così:

| Sezione della dashboard | Entità |
|---|---|
| Rete elettrica → **Consumo dalla rete** | `Total energy import` |
| Rete elettrica → **Ritorno alla rete** | `Total energy export` |
| Pannelli solari → **Produzione solare** | `Total PV production` |
| Accumulo domestico → **Energia in ingresso nella batteria** | `Total battery charge` |
| Accumulo domestico → **Energia in uscita dalla batteria** | `Total battery discharge` |

Usa i contatori **Total…** (crescono sempre). Funzionano anche i **Today…**, che si azzerano a mezzanotte, ma
i totali sono più robusti se l'orologio dell'inverter non è allineato a quello di Home Assistant.

`Total load consumption` (consumo della casa misurato dall'inverter) non serve nella dashboard Energia, che
calcola i consumi da sola, ma è utile per confronti o per una card dedicata.

> I contatori compaiono nella dashboard solo dopo che Home Assistant ha raccolto le prime statistiche
> (di solito entro un'ora dall'installazione).

## Produzione per stringa

`Today PV1 production` e `Today PV2 production` sono disattivati di default: attivali se vuoi vedere le due
stringhe separate. Sono giornalieri (si azzerano a mezzanotte).

## Potenze con segno separato

Molte card (es. power flow) vogliono potenze sempre positive, separate per direzione. Con le convenzioni Afore
(`Grid power` > 0 = immissione, `Battery power` > 0 = scarica) puoi creare questi sensori template in
`configuration.yaml`. Sostituisci gli ID entità con quelli del tuo inverter.

```yaml
template:
  - sensor:
      - name: "Rete prelievo"
        unit_of_measurement: W
        device_class: power
        state_class: measurement
        state: "{{ [0, -(states('sensor.inverter_grid_power') | float(0))] | max }}"
      - name: "Rete immissione"
        unit_of_measurement: W
        device_class: power
        state_class: measurement
        state: "{{ [0, states('sensor.inverter_grid_power') | float(0)] | max }}"
      - name: "Batteria carica"
        unit_of_measurement: W
        device_class: power
        state_class: measurement
        state: "{{ [0, -(states('sensor.inverter_battery_power') | float(0))] | max }}"
      - name: "Batteria scarica"
        unit_of_measurement: W
        device_class: power
        state_class: measurement
        state: "{{ [0, states('sensor.inverter_battery_power') | float(0)] | max }}"
```

Per trovare l'ID entità giusto: apri l'entità → ⚙️ → **ID entità**.
