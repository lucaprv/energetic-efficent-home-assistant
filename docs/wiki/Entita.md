# Entità

Ogni voce del profilo registri diventa un'entità del dispositivo. I nomi delle entità sono in inglese
(vengono dal profilo), l'ID univoco è `<seriale inverter>_<chiave>`, quindi resta stabile anche se rinomini le entità.

Le entità segnate **"Attiva di default: no"** esistono ma sono disattivate: le attivi da
*Impostazioni → Dispositivi e servizi → Entità* (filtro "disattivate") → apri l'entità → ⚙️ → **Abilitato**.

Le entità di tipo *selezione*, *numero*, *interruttore*, *orario* e *pulsante* (dalla sezione
[Impostazioni](#impostazioni-solo-con-abilita-controlli) in giù) compaiono **solo con "Abilita controlli" attivo**.

## Convenzioni di segno

Prese dalla tabella registri Afore:

| Entità | Positivo | Negativo |
|---|---|---|
| `Grid power` | immissione in rete (export) | prelievo dalla rete (import) |
| `Battery power`, `Battery current` | scarica | carica |

Se nella dashboard o nelle automazioni ti serve il segno opposto, crea un sensore template
(esempio in [Dashboard Energia](Dashboard-Energia#potenze-con-segno-separato)).

## Guasti e allarmi

Il sensore **Faults and alarms** legge i registri input 3000-3027 (14 parole a 32 bit) e decodifica ogni bit
attivo con la tabella guasti Afore:

- stato `OK` = nessun guasto né allarme;
- altrimenti l'elenco dei codici, es. `A02 IsoFault, C01 GridLossFault`;
- l'attributo `active` contiene la lista completa (lo stato viene troncato a 255 caratteri).

La lettera iniziale indica la famiglia:

| Codici | Famiglia | Registri |
|---|---|---|
| A… | fotovoltaico | 3000-3003 |
| B… | batteria | 3004-3007 |
| C… | rete | 3008-3009 |
| D… | off-grid (backup) | 3010-3011 |
| E… | lato DC | 3012-3015 |
| F… | lato AC | 3016-3017 |
| G… | sistema | 3018-3021 |
| H… | guasti permanenti | 3022-3023 |
| I… | allarmi interni | 3024-3025 |
| J… | allarmi esterni | 3026-3027 |

Un bit non presente nella tabella compare come `R<registro>.<bit> Unknown`: segnalacelo aprendo una issue.

## Stato batteria e stato di funzionamento

`Battery state` (input 2000): *No battery, Fault, Sleep, Start, Charging, Discharging, Off, Wake up*.

`Running state` (input 2500): *Initialising, Standby, Starting, On grid, Off grid, Generator, Grid to off-grid,
Off-grid to grid, Power failure handling, Shutdown, Fault, Upgrading, Aging, Open loop, Sampling calibration*.

Se l'inverter restituisce un valore non previsto lo stato è vuoto e il numero grezzo finisce nell'attributo `raw`.

## Registri non supportati

Se un registro restituisce un'eccezione Modbus (il firmware non lo implementa) l'integrazione lo segna come non
supportato, smette di leggerlo e l'entità resta *non disponibile*. Nel log compare una riga
`Register … not supported by this inverter`.

## Sensori

### Fotovoltaico

Lettura ogni 10 s.

| Entità | Tipo | Unità | Registro | Attiva di default |
|---|---|---|---|---|
| PV power | sensore | W | input 553-554 | sì |
| PV1 voltage | sensore | V | input 555 | sì |
| PV1 current | sensore | A | input 556 | sì |
| PV1 power | sensore | W | input 557 | sì |
| PV2 voltage | sensore | V | input 558 | sì |
| PV2 current | sensore | A | input 559 | sì |
| PV2 power | sensore | W | input 560 | sì |

### Rete e inverter

Lettura ogni 10 s.

| Entità | Tipo | Unità | Registro | Attiva di default |
|---|---|---|---|---|
| Bus voltage | sensore | V | input 500 | no |
| Insulation resistance | sensore | kΩ | input 502 | no |
| Leakage current | sensore | mA | input 503 | no |
| Grid voltage | sensore | V | input 507 | sì |
| Inverter current | sensore | A | input 510 | sì |
| Grid frequency | sensore | Hz | input 513 | sì |
| Inverter power | sensore | W | input 522-523 | sì |
| Inverter reactive power | sensore | var | input 524-525 | no |
| Inverter power factor | sensore |  | input 526 | no |
| Inverter apparent power | sensore | VA | input 527-528 | no |
| Grid power | sensore | W | input 535-536 | sì |
| Grid reactive power | sensore | var | input 537-538 | no |
| Load power | sensore | W | input 547-548 | sì |

### Backup (EPS) e generatore

Lettura ogni 10 s.

| Entità | Tipo | Unità | Registro | Attiva di default |
|---|---|---|---|---|
| Backup voltage | sensore | V | input 1503 | sì |
| Backup current | sensore | A | input 1506 | sì |
| Backup frequency | sensore | Hz | input 1509 | no |
| Backup power | sensore | W | input 1513-1514 | sì |
| Backup apparent power | sensore | VA | input 1517-1518 | no |
| Generator voltage | sensore | V | input 1521 | no |
| Generator power | sensore | W | input 1530-1531 | no |

### Batteria

Lettura ogni 10 s.

| Entità | Tipo | Unità | Registro | Attiva di default |
|---|---|---|---|---|
| Battery state | sensore | stato | input 2000 | sì |
| Battery temperature | sensore | °C | input 2001 | sì |
| Battery SOC | sensore | % | input 2002 | sì |
| Battery SOH | sensore | % | input 2003 | sì |
| Battery voltage | sensore | V | input 2004 | sì |
| Battery current | sensore | A | input 2005 | sì |
| Battery power | sensore | W | input 2007-2008 | sì |

### Stato e temperature

Lettura ogni 10 s.

| Entità | Tipo | Unità | Registro | Attiva di default |
|---|---|---|---|---|
| Running state | sensore | stato | input 2500 | sì |
| Power limit reason | sensore |  | input 2501-2502 | no |
| Inverter temperature | sensore | °C | input 2514 | sì |
| Transformer temperature | sensore | °C | input 2515 | no |
| Temperature 1 | sensore | °C | input 2516 | no |
| Temperature 2 | sensore | °C | input 2517 | no |
| Faults and alarms | sensore |  | input 3000-3027 | sì |

### Energia

Lettura ogni 60 s.

| Entità | Tipo | Unità | Registro | Attiva di default |
|---|---|---|---|---|
| Today energy export | sensore | kWh | input 1002 | sì |
| Today energy import | sensore | kWh | input 1003 | sì |
| Today load consumption | sensore | kWh | input 1004 | sì |
| Today PV production | sensore | kWh | input 1006-1007 | sì |
| Today PV1 production | sensore | kWh | input 1008 | no |
| Today PV2 production | sensore | kWh | input 1009 | no |
| Total energy export | sensore | kWh | input 1018-1019 | sì |
| Total energy import | sensore | kWh | input 1020-1021 | sì |
| Total load consumption | sensore | kWh | input 1022-1023 | sì |
| Total PV production | sensore | kWh | input 1026-1027 | sì |
| Today backup energy | sensore | kWh | input 1519 | no |
| Total backup energy | sensore | kWh | input 1537-1538 | no |
| Today battery charge | sensore | kWh | input 2009 | sì |
| Today battery discharge | sensore | kWh | input 2010 | sì |
| Total battery charge | sensore | kWh | input 2011-2012 | sì |
| Total battery discharge | sensore | kWh | input 2013-2014 | sì |

### Informazioni dispositivo (diagnostica)

Lettura ogni ora.

| Entità | Tipo | Unità | Registro | Attiva di default |
|---|---|---|---|---|
| Grid code | sensore | stato | input 49 | sì |
| Battery brand | sensore | stato | holding 3001 | sì |
| Battery type | sensore | stato | holding 3000 | sì |
| Battery capacity | sensore | Ah | holding 3003 | sì |
| Meter type | sensore | stato | holding 211 | sì |

## Impostazioni (solo con "Abilita controlli")

Registri holding, letti ogni 5 minuti e subito dopo ogni scrittura. Dopo ogni scrittura l'integrazione rilegge il
valore, così vedi subito quello effettivamente accettato dall'inverter. Come si usano è spiegato in
[Controlli e automazioni](Controlli-e-automazioni).

### Modalità di lavoro

Lettura ogni 300 s.

| Entità | Tipo | Unità | Registro | Attiva di default |
|---|---|---|---|---|
| EMS mode | selezione |  | holding 2500 | sì |
| Battery charge/discharge command | interruttore |  | holding 2501 | sì |
| Battery power command | numero | W | holding 2502-2503 | sì |
| Backup (EPS) output | interruttore |  | holding 206-207 bit 3 | sì |
| Timed AC charging | interruttore |  | holding 206-207 bit 4 | sì |
| Timed forced charging | interruttore |  | holding 206-207 bit 5 | sì |
| Timed forced discharging | interruttore |  | holding 206-207 bit 6 | sì |
| Timed discharge block | interruttore |  | holding 206-207 bit 16 | sì |
| ECO mode | interruttore |  | holding 206-207 bit 23 | no |

### Impostazioni batteria

Lettura ogni 300 s.

| Entità | Tipo | Unità | Registro | Attiva di default |
|---|---|---|---|---|
| AC charge power | numero | % | holding 2504 | sì |
| AC charge max SOC | numero | % | holding 2505 | sì |
| Forced discharge min SOC | numero | % | holding 2506 | sì |
| Forced charge power | numero | % | holding 2507 | sì |
| Forced discharge power | numero | % | holding 2508 | sì |
| Forced charge max SOC | numero | % | holding 2548 | sì |
| Battery max SOC | numero | % | holding 3005 | sì |
| Battery min SOC | numero | % | holding 3006 | sì |
| On-grid min SOC | numero | % | holding 3036 | sì |
| Battery max charge current | numero | A | holding 3009 | no |
| Battery max discharge current | numero | A | holding 3010 | no |

### Impostazioni rete

Lettura ogni 300 s.

| Entità | Tipo | Unità | Registro | Attiva di default |
|---|---|---|---|---|
| Active power limit | numero | % | holding 1502 | no |
| Grid export limit | numero | W | holding 2039-2040 | no |
| Restart inverter | pulsante |  | holding 527-528 | no |

### Fasce orarie

Lettura ogni 300 s.

| Entità | Tipo | Unità | Registro | Attiva di default |
|---|---|---|---|---|
| AC charge 1 start | orario |  | holding 2509 | sì |
| AC charge 1 end | orario |  | holding 2510 | sì |
| AC charge 2 start | orario |  | holding 2511 | sì |
| AC charge 2 end | orario |  | holding 2512 | sì |
| AC charge 3 start | orario |  | holding 2513 | sì |
| AC charge 3 end | orario |  | holding 2514 | sì |
| AC charge 4 start | orario |  | holding 2515 | sì |
| AC charge 4 end | orario |  | holding 2516 | sì |
| Forced charge 1 start | orario |  | holding 2517 | sì |
| Forced charge 1 end | orario |  | holding 2518 | sì |
| Forced charge 2 start | orario |  | holding 2519 | no |
| Forced charge 2 end | orario |  | holding 2520 | no |
| Forced charge 3 start | orario |  | holding 2521 | no |
| Forced charge 3 end | orario |  | holding 2522 | no |
| Forced charge 4 start | orario |  | holding 2523 | no |
| Forced charge 4 end | orario |  | holding 2524 | no |
| Forced discharge 1 start | orario |  | holding 2525 | sì |
| Forced discharge 1 end | orario |  | holding 2526 | sì |
| Forced discharge 2 start | orario |  | holding 2527 | no |
| Forced discharge 2 end | orario |  | holding 2528 | no |
| Forced discharge 3 start | orario |  | holding 2529 | no |
| Forced discharge 3 end | orario |  | holding 2530 | no |
| Forced discharge 4 start | orario |  | holding 2531 | no |
| Forced discharge 4 end | orario |  | holding 2532 | no |
| Discharge block 1 start | orario |  | holding 2533 | sì |
| Discharge block 1 end | orario |  | holding 2534 | sì |
| Discharge block 2 start | orario |  | holding 2535 | no |
| Discharge block 2 end | orario |  | holding 2536 | no |
| Discharge block 3 start | orario |  | holding 2537 | no |
| Discharge block 3 end | orario |  | holding 2538 | no |
| Discharge block 4 start | orario |  | holding 2539 | no |
| Discharge block 4 end | orario |  | holding 2540 | no |

Gli orari sono salvati dall'inverter come `ora × 256 + minuti`; in Home Assistant compaiono come normali entità orario.
