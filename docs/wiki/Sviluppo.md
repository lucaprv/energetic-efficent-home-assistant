# Sviluppo

## Struttura del codice

```
custom_components/fortis/
  __init__.py, coordinator.py, config_flow.py, entity.py   integrazione Home Assistant
  sensor.py select.py number.py switch.py time.py button.py
  diagnostics.py                                            download diagnostica (dati sensibili oscurati)
  brand/                                                    icona e logo mostrati da Home Assistant (2026.3+)
  profiles/afore_hybrid_1p.yaml                             mappa registri
  pyfortis/                                                 libreria indipendente da Home Assistant
    modbus.py      PDU, CRC, frame RTU e TCP
    solarman.py    frame Solarman V5
    transport.py   Solarman V5, Modbus TCP, RTU su TCP, RTU seriale
    discovery.py   ricerca dei logger Solarman (UDP 48899)
    profile.py     parsing YAML, decodifica/codifica, raggruppamento letture
    client.py      identificazione, polling, scritture
    faults.py      tabella guasti (generata da tools/extract_faults.py)
tools/
  fortis_cli.py      strumento da riga di comando
  extract_faults.py  rigenera pyfortis/faults.py dalla tabella Afore
tests/             test con un inverter simulato (tutti i trasporti TCP + integrazione HA)
```

## Come funziona

1. **Transport** (`transport.py`): apre la connessione e scambia PDU Modbus. Ogni collegamento impacchetta il PDU
   a modo suo: Solarman V5 lo avvolge in un frame RTU dentro un pacchetto V5 con il seriale del logger, Modbus TCP
   usa l'intestazione MBAP, RTU su TCP e seriale mandano il frame RTU con CRC. Timeout 5 s, fino a 2 nuovi tentativi, e la
   connessione viene riaperta dopo un errore.
2. **Profile** (`profile.py`): carica il YAML, raggruppa gli item in blocchi di lettura e decodifica/codifica i valori.
3. **Client** (`client.py`): `identify()` all'avvio, `poll()` a ogni ciclo legge solo i blocchi il cui intervallo
   è scaduto, `write()` controlla i limiti, scrive e rilegge.
4. **Coordinator** (`coordinator.py`): un `DataUpdateCoordinator` di Home Assistant che chiama `poll()` ogni
   *Intervallo di lettura* secondi. Le entità sono generate dal profilo, una per item.

`pyfortis` non importa nulla da Home Assistant, quindi si può usare e testare da sola (come fa `tools/fortis_cli.py`).

## Ambiente di sviluppo

```bash
git clone https://github.com/lucaprv/energetic-efficent-home-assistant.git
cd energetic-efficent-home-assistant
python3.13 -m venv .venv && . .venv/bin/activate
pip install -r requirements_test.txt
```

## Test e lint

```bash
ruff check custom_components tools tests
pytest
```

I test usano un inverter simulato (`tests/fake_inverter.py`) che risponde su Solarman V5, Modbus TCP e RTU su TCP,
più i test dell'integrazione con `pytest-homeassistant-custom-component`.

La GitHub Action **Validate** lancia ruff e pytest, la validazione **hassfest** di Home Assistant e, dopo il merge
su `main`, la validazione **HACS**.

## Rigenerare la tabella guasti

```bash
python -I tools/extract_faults.py "Register parameter table of Afore inverter (external) v1.4_20231205_Classification of hybrid Inverter.xlsx" \
    > custom_components/fortis/pyfortis/faults.py
```

## Wiki

Le pagine di questa wiki sono nel repository, in `docs/wiki/`. Una GitHub Action le pubblica nella wiki a ogni
push su `main` che le modifica: per correggere la wiki apri una pull request su quei file (le modifiche fatte
direttamente dall'interfaccia della wiki vengono sovrascritte alla pubblicazione successiva).

## Contribuire

1. Fai un fork e crea un branch.
2. Fai le modifiche, aggiungi o aggiorna i test.
3. `ruff check` e `pytest` devono passare.
4. Apri una pull request descrivendo modello d'inverter e firmware su cui hai provato.

## Licenza

MIT. Parti derivate da [ha-solarman](https://github.com/davidrapan/ha-solarman) (MIT, © 2024 David Rapan and
Contributors): vedi
[THIRD_PARTY_NOTICES.md](https://github.com/lucaprv/energetic-efficent-home-assistant/blob/main/THIRD_PARTY_NOTICES.md).
