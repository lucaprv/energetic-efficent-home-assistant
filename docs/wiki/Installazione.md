# Installazione

## Con HACS (consigliato)

1. Apri **HACS → Integrazioni**.
2. Menu **⋮** in alto a destra → **Repository personalizzati**.
3. Inserisci `https://github.com/lucaprv/energetic-efficent-home-assistant`, categoria **Integrazione**, poi **Aggiungi**.
4. Cerca **Fortis / Afore Inverter** e premi **Scarica**.
5. **Riavvia Home Assistant.**

Gli aggiornamenti compaiono in HACS come per ogni altra integrazione.

## Manuale

1. Scarica il repository (pulsante *Code → Download ZIP* oppure l'ultima release).
2. Copia la cartella `custom_components/fortis` dentro `config/custom_components/` di Home Assistant,
   in modo da avere `config/custom_components/fortis/manifest.json`.
3. Riavvia Home Assistant.

## Dopo il riavvio

Vai su **Impostazioni → Dispositivi e servizi → Aggiungi integrazione** e cerca **Fortis / Afore Inverter**.
Il resto è spiegato in [Configurazione](Configurazione).

> Se l'integrazione non compare nella ricerca, svuota la cache del browser (o ricarica la pagina con Ctrl+F5)
> e controlla nel log di Home Assistant che non ci siano errori di caricamento di `custom_components.fortis`.

## Dipendenze

L'integrazione usa solo `pyserial-asyncio-fast` (per il cavo RS485), che Home Assistant installa da solo.
Il protocollo Solarman V5 e il Modbus sono implementati nella libreria interna `pyfortis`, senza altre dipendenze.

## Disinstallazione

1. **Impostazioni → Dispositivi e servizi → Fortis / Afore Inverter → ⋮ → Elimina**.
2. Rimuovi l'integrazione da HACS (oppure cancella `config/custom_components/fortis`).
3. Riavvia Home Assistant.
