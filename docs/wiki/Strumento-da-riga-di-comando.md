# Strumento da riga di comando

`tools/fortis_cli.py` usa la stessa libreria dell'integrazione (`pyfortis`) e serve per provare il
collegamento dal PC, senza Home Assistant. È il modo più veloce per capire se il problema è di rete/cablaggio o
dell'integrazione.

## Preparazione

Serve Python 3.12 o successivo.

```bash
git clone https://github.com/lucaprv/energetic-efficent-home-assistant.git
cd energetic-efficent-home-assistant
pip install pyyaml pyserial-asyncio-fast
```

## Comandi

| Comando | Cosa fa |
|---|---|
| `discover` | cerca i logger Solarman nella rete locale (UDP 48899) e ne mostra IP, MAC e numero di serie |
| `identify` | legge modello, Inverter Type, potenza nominale, seriale, firmware e versione protocollo |
| `read` | legge una volta tutte le voci del profilo e le stampa con l'unità |
| `raw <funzione> <indirizzo> <quantità>` | legge registri grezzi (funzione 3 = holding, 4 = input) |
| `write <chiave> <valore>` | scrive un'impostazione del profilo e stampa il valore riletto |

## Collegamento

Scegli **uno** fra:

| Opzione | Collegamento |
|---|---|
| `--solarman <IP> --logger-serial <seriale>` | datalogger Solarman (porta 8899) |
| `--serial <porta>` | adattatore USB-RS485, es. `/dev/ttyUSB0` o `COM3` |
| `--rtu-over-tcp <IP>` | adattatore RS485 trasparente (porta 8899) |
| `--modbus-tcp <IP>` | gateway Modbus TCP (porta 502) |

Altre opzioni: `--port`, `--slave` (default 1), `--baudrate` (9600), `--parity` (N/E/O), `--stopbits` (1),
`--timeout` (5 s), `--profile` (`afore_hybrid_1p.yaml`), `-v` per stampare ogni frame.

## Esempi

```bash
# trova i logger Solarman
python tools/fortis_cli.py discover

# identità e lettura completa via logger
python tools/fortis_cli.py --solarman 192.168.1.50 --logger-serial 2712345678 identify
python tools/fortis_cli.py --solarman 192.168.1.50 --logger-serial 2712345678 read

# cavo RS485
python tools/fortis_cli.py --serial /dev/ttyUSB0 read

# primi 54 registri input (identità) in esadecimale
python tools/fortis_cli.py --serial /dev/ttyUSB0 raw 4 0 54

# adattatore Elfin EW11 in modalità trasparente
python tools/fortis_cli.py --rtu-over-tcp 192.168.1.60 --port 8899 identify

# scritture
python tools/fortis_cli.py --serial /dev/ttyUSB0 write ems_mode "Self use"
python tools/fortis_cli.py --serial /dev/ttyUSB0 write timed_ac_charge_enable on
python tools/fortis_cli.py --serial /dev/ttyUSB0 write ac_charge_max_soc 80
python tools/fortis_cli.py --serial /dev/ttyUSB0 write ac_charge_1_end 05:30

# debug: mostra ogni frame inviato e ricevuto
python tools/fortis_cli.py -v --solarman 192.168.1.50 --logger-serial 2712345678 identify
```

Le chiavi per `write` sono le `key` del profilo (vedi
[`afore_hybrid_1p.yaml`](https://github.com/lucaprv/energetic-efficent-home-assistant/blob/main/custom_components/fortis/profiles/afore_hybrid_1p.yaml)).
Per le selezioni usa il testo dell'opzione (es. `"Self use"`), per gli interruttori `on`/`off`, per gli orari `HH:MM`.

> Chiudi Home Assistant o disattiva l'integrazione mentre usi lo strumento con il logger Solarman: il logger
> gestisce male più connessioni contemporanee. Con il cavo RS485 la porta seriale può essere aperta da un solo
> programma alla volta.
