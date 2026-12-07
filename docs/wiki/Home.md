<p align="center"><img src="https://raw.githubusercontent.com/lucaprv/energetic-efficent-home-assistant/main/docs/logo.png" alt="Energetic Efficiency" width="128"></p>

# Fortis / Afore Inverter per Home Assistant

Benvenuto nella wiki dell'integrazione **Fortis / Afore Inverter**: un'integrazione custom per Home Assistant
(installabile da HACS) che legge e comanda **in locale**, senza cloud, gli inverter ibridi monofase
**Fortis FRT-6M-SLP** e gli altri ibridi monofase Afore (AF3K/AF5K/AF6K-SLP e rebrand).

## Cosa fa

- Legge ogni 10 secondi potenze, tensioni e correnti di fotovoltaico, rete, carichi, backup (EPS) e batteria.
- Legge ogni 60 secondi i contatori di energia, pronti per la **dashboard Energia** di Home Assistant.
- Decodifica guasti e allarmi attivi (codici A01…, B01…, C01… della tabella Afore).
- Se lo abiliti, comanda l'inverter: modalità EMS, fasce orarie di carica/scarica, SOC minimo/massimo,
  carica da rete, comando di potenza della batteria.
- Funziona con il datalogger **Solarman** già montato sull'inverter oppure con un **cavo RS485**.

## Da dove partire

| Voglio… | Pagina |
|---|---|
| Sapere se il mio inverter è supportato | [Supported Devices](Supported-Devices) |
| Capire quale collegamento usare e come cablarlo | [Collegamento all'inverter](Collegamento-all-inverter) |
| Installare l'integrazione | [Installazione](Installazione) |
| Aggiungere l'inverter in Home Assistant | [Configurazione](Configurazione) |
| Sapere quali sensori e controlli vengono creati | [Entità](Entita) |
| Capire come sono chiamate le entità e accorciarne gli ID | [Naming Scheme](Naming-Scheme) |
| Configurare la dashboard Energia | [Dashboard Energia](Dashboard-Energia) |
| Copiare card pronte per una dashboard | [Dashboards](Dashboards) |
| Creare sensori calcolati (autoconsumo, autonomia batteria, fasce F1/F23…) | [Custom Sensors](Custom-Sensors) |
| Usare i controlli dell'inverter | [Controlli e automazioni](Controlli-e-automazioni) |
| Copiare automazioni pronte | [Automations](Automations) |
| Risolvere un problema di connessione o di valori strani | [Risoluzione dei problemi](Risoluzione-dei-problemi) |
| Leggere le risposte alle domande più comuni | [FAQ](FAQ) |
| Provare il collegamento dal PC, senza Home Assistant | [Strumento da riga di comando](Strumento-da-riga-di-comando) |
| Consultare i protocolli Modbus Afore | [Documentation](Documentation) |
| Aggiungere registri o un altro modello | [Profili dei registri](Profili-dei-registri) |
| Contribuire al codice | [Sviluppo](Sviluppo) |

## Inverter supportati

Fortis FRT-6M-SLP e ibridi monofase Afore (AF3K/AF5K/AF6K-SLP e rebrand con *Inverter Type* 200-299).
Elenco completo e come verificare il tuo modello in [Supported Devices](Supported-Devices).

## Requisiti

- Home Assistant **2025.2** o successivo (logo e icona compaiono da 2026.3).
- Un datalogger Solarman raggiungibile in rete **oppure** un adattatore RS485 (USB, Ethernet o Wi-Fi).

## Link utili

- [Repository](https://github.com/lucaprv/energetic-efficent-home-assistant)
- [Segnala un problema](https://github.com/lucaprv/energetic-efficent-home-assistant/issues)
