# Naming Scheme

Come vengono chiamati dispositivo ed entità, e come rinominarli senza perdere lo storico.

## Dispositivo

Il nome del dispositivo è il titolo della voce dell'integrazione:

```
Inverter <nome modello letto dall'inverter> <numero di serie>
```

Il nome modello viene dai registri input 0-5, il numero di serie dai registri input 41-48.

## Entità

| Cosa | Formato | Esempio |
|---|---|---|
| **Nome visualizzato** | `<nome dispositivo> <nome entità>` | *Inverter FRT6M 1234567890 Battery SOC* |
| **ID entità** (`entity_id`) | `<dominio>.<nome dispositivo>_<nome entità>` in minuscolo, spazi → `_` | `sensor.inverter_frt6m_1234567890_battery_soc` |
| **ID univoco** (`unique_id`) | `<seriale inverter>_<key>` | `1234567890_battery_soc` |

- I **nomi delle entità** sono in inglese e vengono dal campo `name` del profilo registri.
- L'**ID univoco** usa il campo `key` del profilo, che non cambia mai fra una versione e l'altra: anche se un
  aggiornamento cambia il nome di un'entità, Home Assistant la riconosce come la stessa e lo storico resta.
- Se l'inverter non restituisce il numero di serie, al suo posto viene usato l'ID della voce dell'integrazione.

## ID entità più corti

Gli ID con il seriale dentro sono lunghi. Il modo più veloce per accorciarli tutti insieme:

1. **Impostazioni → Dispositivi e servizi → Dispositivi** → apri l'inverter.
2. ✏️ in alto → rinomina il dispositivo, ad esempio in `Inverter`.
3. Alla domanda **"Vuoi rinominare anche gli ID entità?"** rispondi **Rinomina**.

Risultato: `sensor.inverter_battery_soc`, `select.inverter_ems_mode`, `switch.inverter_timed_ac_charging`…
Sono gli ID usati negli esempi di questa wiki ([Automations](Automations), [Custom Sensors](Custom-Sensors),
[Dashboards](Dashboards)).

## Rinominare un'entità mantenendo lo storico

1. Apri l'entità → ⚙️ **Impostazioni**.
2. Cambia **Nome** e/o **ID entità** → **Aggiorna**.

Home Assistant sposta storico e statistiche sul nuovo ID. Ricordati di aggiornare automazioni, script e
dashboard che usano il vecchio ID (Home Assistant non lo fa da solo nelle configurazioni YAML).

> Se hai già configurato la [Dashboard Energia](Dashboard-Energia), dopo aver rinominato un contatore di energia
> controlla che nella dashboard compaia ancora l'entità giusta.

## Tradurre i nomi in italiano

I nomi vengono dal profilo e oggi sono solo in inglese. Puoi dare a ogni entità il nome che vuoi da
**⚙️ Impostazioni → Nome**: è una personalizzazione locale, resta anche dopo gli aggiornamenti.

## Elenco delle chiavi

Le chiavi servono per lo [strumento da riga di comando](Strumento-da-riga-di-comando) (`write <key> <valore>`) e
per riconoscere l'ID univoco. Unità e registri sono in [Entità](Entita).

| Chiave (`key`) | Nome entità | Dominio |
|---|---|---|
| `pv_power` | PV power | `sensor` |
| `pv1_voltage` | PV1 voltage | `sensor` |
| `pv1_current` | PV1 current | `sensor` |
| `pv1_power` | PV1 power | `sensor` |
| `pv2_voltage` | PV2 voltage | `sensor` |
| `pv2_current` | PV2 current | `sensor` |
| `pv2_power` | PV2 power | `sensor` |
| `bus_voltage` | Bus voltage | `sensor` |
| `insulation_resistance` | Insulation resistance | `sensor` |
| `leakage_current` | Leakage current | `sensor` |
| `grid_voltage` | Grid voltage | `sensor` |
| `inverter_current` | Inverter current | `sensor` |
| `grid_frequency` | Grid frequency | `sensor` |
| `inverter_power` | Inverter power | `sensor` |
| `inverter_reactive_power` | Inverter reactive power | `sensor` |
| `inverter_power_factor` | Inverter power factor | `sensor` |
| `inverter_apparent_power` | Inverter apparent power | `sensor` |
| `grid_power` | Grid power | `sensor` |
| `grid_reactive_power` | Grid reactive power | `sensor` |
| `load_power` | Load power | `sensor` |
| `eps_voltage` | Backup voltage | `sensor` |
| `eps_current` | Backup current | `sensor` |
| `eps_frequency` | Backup frequency | `sensor` |
| `eps_power` | Backup power | `sensor` |
| `eps_apparent_power` | Backup apparent power | `sensor` |
| `gen_voltage` | Generator voltage | `sensor` |
| `gen_power` | Generator power | `sensor` |
| `battery_state` | Battery state | `sensor` |
| `battery_temperature` | Battery temperature | `sensor` |
| `battery_soc` | Battery SOC | `sensor` |
| `battery_soh` | Battery SOH | `sensor` |
| `battery_voltage` | Battery voltage | `sensor` |
| `battery_current` | Battery current | `sensor` |
| `battery_power` | Battery power | `sensor` |
| `running_state` | Running state | `sensor` |
| `power_limit_mode` | Power limit reason | `sensor` |
| `inverter_temperature` | Inverter temperature | `sensor` |
| `transformer_temperature` | Transformer temperature | `sensor` |
| `temperature_1` | Temperature 1 | `sensor` |
| `temperature_2` | Temperature 2 | `sensor` |
| `faults` | Faults and alarms | `sensor` |
| `today_export` | Today energy export | `sensor` |
| `today_import` | Today energy import | `sensor` |
| `today_load` | Today load consumption | `sensor` |
| `today_production` | Today PV production | `sensor` |
| `today_pv1_production` | Today PV1 production | `sensor` |
| `today_pv2_production` | Today PV2 production | `sensor` |
| `total_export` | Total energy export | `sensor` |
| `total_import` | Total energy import | `sensor` |
| `total_load` | Total load consumption | `sensor` |
| `total_production` | Total PV production | `sensor` |
| `today_eps_discharge` | Today backup energy | `sensor` |
| `total_eps_discharge` | Total backup energy | `sensor` |
| `today_battery_charge` | Today battery charge | `sensor` |
| `today_battery_discharge` | Today battery discharge | `sensor` |
| `total_battery_charge` | Total battery charge | `sensor` |
| `total_battery_discharge` | Total battery discharge | `sensor` |
| `grid_code` | Grid code | `sensor` |
| `battery_brand_reported` | Battery brand | `sensor` |
| `battery_type` | Battery type | `sensor` |
| `battery_capacity` | Battery capacity | `sensor` |
| `meter_type` | Meter type | `sensor` |
| `ems_mode` | EMS mode | `select` |
| `battery_charge_discharge` | Battery charge/discharge command | `switch` |
| `battery_power_command` | Battery power command | `number` |
| `eps_enable` | Backup (EPS) output | `switch` |
| `timed_ac_charge_enable` | Timed AC charging | `switch` |
| `timed_charge_enable` | Timed forced charging | `switch` |
| `timed_discharge_enable` | Timed forced discharging | `switch` |
| `timed_forbid_discharge_enable` | Timed discharge block | `switch` |
| `eco_enable` | ECO mode | `switch` |
| `ac_charge_power` | AC charge power | `number` |
| `ac_charge_max_soc` | AC charge max SOC | `number` |
| `forced_discharge_min_soc` | Forced discharge min SOC | `number` |
| `forced_charge_power` | Forced charge power | `number` |
| `forced_discharge_power` | Forced discharge power | `number` |
| `forced_charge_max_soc` | Forced charge max SOC | `number` |
| `battery_max_soc` | Battery max SOC | `number` |
| `battery_min_soc` | Battery min SOC | `number` |
| `ongrid_min_soc` | On-grid min SOC | `number` |
| `battery_max_charge_current` | Battery max charge current | `number` |
| `battery_max_discharge_current` | Battery max discharge current | `number` |
| `output_power_limit` | Active power limit | `number` |
| `feed_in_limit` | Grid export limit | `number` |
| `restart` | Restart inverter | `button` |
| `ac_charge_1_start` | AC charge 1 start | `time` |
| `ac_charge_1_end` | AC charge 1 end | `time` |
| `ac_charge_2_start` | AC charge 2 start | `time` |
| `ac_charge_2_end` | AC charge 2 end | `time` |
| `ac_charge_3_start` | AC charge 3 start | `time` |
| `ac_charge_3_end` | AC charge 3 end | `time` |
| `ac_charge_4_start` | AC charge 4 start | `time` |
| `ac_charge_4_end` | AC charge 4 end | `time` |
| `forced_charge_1_start` | Forced charge 1 start | `time` |
| `forced_charge_1_end` | Forced charge 1 end | `time` |
| `forced_charge_2_start` | Forced charge 2 start | `time` |
| `forced_charge_2_end` | Forced charge 2 end | `time` |
| `forced_charge_3_start` | Forced charge 3 start | `time` |
| `forced_charge_3_end` | Forced charge 3 end | `time` |
| `forced_charge_4_start` | Forced charge 4 start | `time` |
| `forced_charge_4_end` | Forced charge 4 end | `time` |
| `forced_discharge_1_start` | Forced discharge 1 start | `time` |
| `forced_discharge_1_end` | Forced discharge 1 end | `time` |
| `forced_discharge_2_start` | Forced discharge 2 start | `time` |
| `forced_discharge_2_end` | Forced discharge 2 end | `time` |
| `forced_discharge_3_start` | Forced discharge 3 start | `time` |
| `forced_discharge_3_end` | Forced discharge 3 end | `time` |
| `forced_discharge_4_start` | Forced discharge 4 start | `time` |
| `forced_discharge_4_end` | Forced discharge 4 end | `time` |
| `forbid_discharge_1_start` | Discharge block 1 start | `time` |
| `forbid_discharge_1_end` | Discharge block 1 end | `time` |
| `forbid_discharge_2_start` | Discharge block 2 start | `time` |
| `forbid_discharge_2_end` | Discharge block 2 end | `time` |
| `forbid_discharge_3_start` | Discharge block 3 start | `time` |
| `forbid_discharge_3_end` | Discharge block 3 end | `time` |
| `forbid_discharge_4_start` | Discharge block 4 start | `time` |
| `forbid_discharge_4_end` | Discharge block 4 end | `time` |
