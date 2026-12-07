<p align="center"><img src="docs/logo.png" alt="Energetic Efficiency" width="128"></p>

# Fortis / Afore Inverter per Home Assistant

Integrazione custom (installabile da HACS) per leggere e comandare in locale gli inverter ibridi
**Fortis FRT-6M-SLP** e gli altri ibridi monofase Afore (AFxK-SLP e rebrand), senza cloud.

📖 Guida completa (collegamento, configurazione, entità, automazioni, risoluzione dei problemi) nella
**[wiki](https://github.com/lucaprv/energetic-efficent-home-assistant/wiki)**.

📱 C'è anche un'**app Android** che legge l'inverter direttamente, senza Home Assistant: vedi [android/README.md](android/README.md).

Sono supportati due modi di collegamento, più due varianti su rete:

| Collegamento | Cosa serve | Porta |
|---|---|---|
| **Datalogger Solarman** (Wi-Fi/LAN, protocollo V5) | IP del logger + numero di serie del logger (10 cifre, sull'etichetta) | TCP 8899 |
| **RS485 via cavo** (Modbus RTU) | adattatore USB-RS485 collegato ai morsetti RS485/COM (A/B) dell'inverter | 9600 8N1, indirizzo 1 |
| RS485-Ethernet/Wi-Fi trasparente (RTU su TCP) | es. Elfin EW11, USR-TCP232 | di solito 8899 |
| Gateway Modbus TCP | adattatore RS485 in modalità Modbus TCP | 502 |

> Il datalogger Solarman accetta poche connessioni contemporanee: se usi anche l'app o un'altra
> integrazione possono comparire timeout. Con il cavo RS485 non c'è questo limite.

## Installazione

1. HACS → Integrazioni → menu ⋮ → *Repository personalizzati* → aggiungi
   `https://github.com/lucaprv/energetic-efficent-home-assistant` (categoria *Integrazione*).
   In alternativa copia `custom_components/fortis` nella cartella `config/custom_components/`.
2. Riavvia Home Assistant.
3. *Impostazioni → Dispositivi e servizi → Aggiungi integrazione → Fortis / Afore Inverter*, scegli il tipo di collegamento.
   - Solarman: prima inserisci IP e porta del logger, poi il numero di serie del logger (cifre sull'etichetta del
     logger, non il seriale dell'inverter). Se il logger risponde alla ricerca automatica (UDP 48899) il campo è già
     compilato.
   - *Abilita controlli* è spento di default: l'integrazione resta in sola lettura finché non lo attivi
     (anche dopo, da *Configura*).

Durante la configurazione viene letto il registro *Inverter Type* (input 6): per questo profilo deve valere
**200-299** (ibrido monofase). Se il valore è diverso nel log compare un avviso.

## Entità

**Sensori** (ogni 10 s): potenza e tensione/corrente PV1/PV2, rete (tensione, frequenza, potenza scambiata),
carico, backup/EPS, batteria (stato, SOC, SOH, tensione, corrente, potenza, temperatura), stato di
funzionamento, temperature, guasti e allarmi attivi (codici A01…, B01…, C01… decodificati dalla tabella Afore).

**Energia** (ogni 60 s, `total_increasing`, pronti per la dashboard Energia): produzione PV, import/export
rete, consumo carichi, carica/scarica batteria (giornalieri e totali).

Convenzioni di segno (dalla tabella registri Afore):
- `Grid power` > 0 = immissione in rete, < 0 = prelievo
- `Battery power` / `Battery current` > 0 = scarica, < 0 = carica

**Controlli** (solo con *Abilita controlli*, letti ogni 5 minuti e dopo ogni scrittura):
modalità EMS (autoconsumo, priorità carica, priorità vendita…), abilitazioni carica AC/forzata/scarica
programmata/blocco scarica/EPS, fasce orarie (4 per tipo), percentuali e SOC di carica/scarica, SOC
minimo/massimo, comando potenza batteria (modalità *Command*). Alcuni controlli avanzati (limite di
immissione, corrente massima, riavvio) sono creati disattivati: abilitali solo se sai cosa fanno.

> ⚠️ Il limite di immissione (holding 2039-2040) è in **W** nel protocollo v1.4 ma era una **percentuale** nel
> vecchio protocollo T6: prima di abilitarlo controlla la versione di protocollo nella pagina del dispositivo.

## Test senza Home Assistant

`tools/fortis_cli.py` usa la stessa libreria dell'integrazione (`pyfortis`) e serve per verificare il
collegamento dal PC:

```bash
pip install pyyaml pyserial-asyncio-fast
python tools/fortis_cli.py discover                                       # trova i logger Solarman
python tools/fortis_cli.py --solarman 192.168.1.50 --logger-serial 2712345678 identify
python tools/fortis_cli.py --solarman 192.168.1.50 --logger-serial 2712345678 read
python tools/fortis_cli.py --serial /dev/ttyUSB0 read                     # cavo RS485
python tools/fortis_cli.py --serial /dev/ttyUSB0 raw 4 0 54               # registri grezzi
python tools/fortis_cli.py -v ...                                         # mostra ogni frame
```

## Struttura

```
custom_components/fortis/
  __init__.py, coordinator.py, config_flow.py, entity.py   integrazione Home Assistant
  sensor.py select.py number.py switch.py time.py button.py
  brand/                                                    icona e logo mostrati da Home Assistant (2026.3+)
  profiles/afore_hybrid_1p.yaml                             mappa registri (vedi profiles/README.md)
  pyfortis/                                                 libreria indipendente da HA
    modbus.py      PDU, CRC, frame RTU e TCP
    solarman.py    frame Solarman V5
    transport.py   Solarman V5, Modbus TCP, RTU su TCP, RTU seriale
    profile.py     parsing YAML, decodifica/codifica, raggruppamento letture
    client.py      identificazione, polling, scritture
    faults.py      tabella guasti (generata da tools/extract_faults.py)
tests/             test con un inverter simulato (tutti i trasporti TCP + integrazione HA)
```

Fonti dei registri: *Register parameter table of Afore inverter (external) v1.4_20231205 – Classification of
hybrid Inverter* (indirizzi decimali, base 0; input = funzione 0x04, holding = 0x03/0x06/0x10).

Sviluppo: `pip install -r requirements_test.txt && pytest`.

## Licenza

MIT. Parti derivate da [ha-solarman](https://github.com/davidrapan/ha-solarman) (MIT, © 2024 David Rapan
and Contributors): vedi [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
