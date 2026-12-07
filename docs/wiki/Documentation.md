# Documentation

Documenti tecnici su cui si basa l'integrazione: protocolli Modbus Afore, Solarman e documentazione di Home Assistant.

## Modbus

### Afore

| Documento | Famiglia | Uso nell'integrazione |
|---|---|---|
| *Register parameter table of Afore inverter (external) v1.4_20231205 – Classification of hybrid Inverter* (xlsx) | ibridi | **fonte principale** del profilo `afore_hybrid_1p.yaml` e della tabella guasti |
| [Afore communication protocol v1.4](https://github.com/user-attachments/files/17606882/Afore.communication.protocol.v1.4.xlsx) (xlsx) | T6 / ibridi | stesso protocollo v1.4 e stessi fogli, in una versione precedente: usato per i controlli incrociati |
| [Afore T6 communication protocol V1.0-211109](https://github.com/user-attachments/files/17139137/211208.-.Afore.T6.communication.protocol.V1.0-211109.xlsx) (xlsx) | T6 | protocollo precedente: utile per i firmware vecchi (es. limite di immissione in percentuale) |
| [MODBUS RTU for 3 phase inverters – AFORE T4 protocol](https://github.com/user-attachments/files/17586963/MODBUS.RTU.for.3.phase.inverters.AFORE.T4.protcol.pdf) (pdf) | trifase di rete T4 | non usato: riferimento per un futuro profilo trifase |

Fogli della tabella v1.4:

| Foglio | Contenuto |
|---|---|
| *Operation Information 04* | registri input (funzione 0x04): dati di funzionamento, energia, batteria, guasti |
| *Parameter Reading and Writing* | registri holding (0x03 / 0x06 / 0x10): impostazioni |
| *Run function enable* | bit di FuncEn (holding 206-207): EPS, carica AC programmata, carica/scarica forzata, blocco scarica, ECO… |
| *Protection function enabled* | bit delle protezioni |
| *Safty* | codici di rete (grid code, input 49) |
| *BatBrand* | marche di batteria (holding 3001) |
| *fault list* | bit di guasti e allarmi (input 3000-3027), da cui `tools/extract_faults.py` genera `pyfortis/faults.py` |
| *Agreement Change Description* | storico delle modifiche al protocollo |

Convenzioni comuni ai documenti Afore:

- indirizzi **decimali, base 0**;
- input = funzione **0x04**, holding = **0x03** in lettura, **0x06** (un registro) / **0x10** (più registri) in scrittura;
- valori a 32 bit con la **parola alta per prima**;
- seriale RS485 di default **9600 8N1**, indirizzo **1**.

### Solarman

| Documento | Uso |
|---|---|
| [Solarman DTSD422-D3 modbus](https://github.com/user-attachments/files/17587006/Solarman.DTSD422-D3_modbus_1730182189251_mwaox_CN.xlsx) (xlsx, in cinese) | registri del contatore Solarman DTSD422-D3. L'integrazione non lo legge direttamente: il contatore parla con l'inverter, che ne riporta i valori (es. `Grid power`) |

Il protocollo **Solarman V5** (il "guscio" con cui il datalogger trasporta i frame Modbus sulla porta 8899) non ha
una documentazione ufficiale pubblica. L'implementazione in `pyfortis/solarman.py` segue quella di
[ha-solarman](https://github.com/davidrapan/ha-solarman) e della libreria
[pysolarmanv5](https://github.com/jmccrohan/pysolarmanv5), che ne descrive il formato.

## Home Assistant

- [Dashboard Energia](https://www.home-assistant.io/docs/energy/)
- [Sensori template](https://www.home-assistant.io/integrations/template/)
- [Contatore di utenze (utility meter)](https://www.home-assistant.io/integrations/utility_meter/)
- [Automazioni](https://www.home-assistant.io/docs/automation/)
- [Log e debug](https://www.home-assistant.io/integrations/logger/)

## In questa wiki

- Mappa completa di entità e registri: [Entità](Entita)
- Formato dei profili YAML: [Profili dei registri](Profili-dei-registri)
- Struttura del codice: [Sviluppo](Sviluppo)
