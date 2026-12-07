# Supported Devices

## Inverter

| Marca | Modelli | Profilo | Stato |
|---|---|---|---|
| **Fortis** | FRT-6M-SLP | `afore_hybrid_1p.yaml` | ✅ supportato |
| **Afore** | AF3K-SLP, AF5K-SLP, AF6K-SLP (ibridi monofase, batteria bassa tensione) | `afore_hybrid_1p.yaml` | ✅ supportato |
| Altri rebrand Afore | ibridi monofase con *Inverter Type* 200-299 | `afore_hybrid_1p.yaml` | 🟡 dovrebbe funzionare, da confermare |
| Afore | ibridi trifase (*Inverter Type* 300-399) | – | ❌ serve un profilo dedicato |
| Afore | inverter di stringa, solo rete (*Inverter Type* 0-199) | – | ❌ serve un profilo dedicato |

### Come capire se il tuo inverter è compatibile

Il registro input 6 (*Inverter Type*) dice di che famiglia è l'inverter. Lo leggi in due modi:

- in Home Assistant: aggiungi l'integrazione, poi guarda l'**ID modello** nella pagina del dispositivo (o la
  diagnostica). Se è fuori da 200-299 nel log compare l'avviso `Inverter type … is outside the range`;
- dal PC: `python tools/fortis_cli.py … identify` (vedi [Strumento da riga di comando](Strumento-da-riga-di-comando)),
  campo `inverter_type` e `kind`.

| Inverter Type | Famiglia |
|---|---|
| 0-99 | monofase di rete |
| 100-199 | trifase di rete |
| **200-299** | **ibrido monofase** (supportato) |
| 300-399 | ibrido trifase |

Hai provato l'integrazione su un modello che non è in tabella? Apri una
[issue](https://github.com/lucaprv/energetic-efficent-home-assistant/issues) con modello, *Inverter Type* e la
diagnostica: funziona o no, aggiorniamo questa pagina.

## Batterie

L'integrazione legge la batteria attraverso l'inverter (SOC, SOH, tensione, corrente, potenza, temperatura), quindi
funziona con qualsiasi batteria che l'inverter supporta. Il sensore diagnostico **Battery brand** mostra la marca
impostata nell'inverter: la tabella Afore ne elenca una cinquantina (Pylontech, Dyness, Pytes, SunWoda, Afore e altre).

## Dispositivi di collegamento

| Dispositivo | Collegamento in Home Assistant | Note |
|---|---|---|
| Datalogger **Solarman** Wi-Fi/LAN con protocollo V5 (seriale a 10 cifre sull'etichetta) | *Datalogger Solarman* | porta TCP 8899 |
| Adattatore **USB-RS485** (CH340, FTDI, CP2102…) | *Cavo RS485* | 9600 8N1 |
| **Elfin EW11 / EW11A**, **USR-TCP232** e simili in modalità trasparente | *RTU su TCP* | di solito porta 8899 |
| Adattatore RS485 in modalità **Modbus TCP gateway** | *Gateway Modbus TCP* | porta 502 |

Dettagli e cablaggio in [Collegamento all'inverter](Collegamento-all-inverter).

## Home Assistant

- Versione minima **2025.2**.
- Logo e icona dell'integrazione compaiono da **2026.3** (prima l'integrazione funziona uguale, solo senza logo).
