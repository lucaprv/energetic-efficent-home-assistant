#!/usr/bin/env python3
"""Command line test tool for the pyfortis client (no Home Assistant needed).

Examples
  # Solarman Wi-Fi logger (serial number printed on the logger label)
  python tools/fortis_cli.py --solarman 192.168.1.50 --logger-serial 2712345678 identify
  python tools/fortis_cli.py --solarman 192.168.1.50 --logger-serial 2712345678 read

  # USB-RS485 adapter wired to the inverter
  python tools/fortis_cli.py --serial /dev/ttyUSB0 --baudrate 9600 read

  # RS485-to-Ethernet adapter (transparent / RTU over TCP)
  python tools/fortis_cli.py --rtu-over-tcp 192.168.1.60 --port 8899 raw 4 0 54

  # Find loggers on the LAN
  python tools/fortis_cli.py discover
"""

from __future__ import annotations

import argparse
import asyncio
import json
import logging
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import _load_pyfortis  # noqa: E402

_load_pyfortis.load()

from pyfortis import FortisClient, create_transport, load_profile  # noqa: E402
from pyfortis.discovery import discover  # noqa: E402


def build_parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    conn = p.add_mutually_exclusive_group()
    conn.add_argument("--solarman", metavar="HOST", help="Solarman V5 logger IP")
    conn.add_argument("--modbus-tcp", metavar="HOST", help="Modbus TCP gateway IP")
    conn.add_argument("--rtu-over-tcp", metavar="HOST", help="Transparent RS485-to-TCP adapter IP")
    conn.add_argument("--serial", metavar="DEVICE", help="Serial port, e.g. /dev/ttyUSB0 or COM3")
    p.add_argument("--port", type=int)
    p.add_argument("--logger-serial", type=int, help="Solarman logger serial number")
    p.add_argument("--slave", type=int, default=1, help="Modbus slave id (default 1)")
    p.add_argument("--baudrate", type=int, default=9600)
    p.add_argument("--parity", default="N", choices="NEO")
    p.add_argument("--stopbits", type=int, default=1)
    p.add_argument("--timeout", type=float, default=5)
    p.add_argument("--profile", default="afore_hybrid_1p.yaml")
    p.add_argument("-v", "--verbose", action="store_true", help="Log every frame")
    sub = p.add_subparsers(dest="command", required=True)
    sub.add_parser("discover", help="Find Solarman loggers via UDP broadcast")
    sub.add_parser("identify", help="Read model, type, serial, firmware")
    sub.add_parser("read", help="Read every profile item once")
    raw = sub.add_parser("raw", help="Read raw registers")
    raw.add_argument("code", type=lambda v: int(v, 0), help="3 = holding, 4 = input")
    raw.add_argument("address", type=lambda v: int(v, 0))
    raw.add_argument("count", type=int)
    write = sub.add_parser("write", help="Write a profile setting, e.g. write ems_mode 'Self use'")
    write.add_argument("key")
    write.add_argument("value")
    return p


def make_transport(args: argparse.Namespace):
    common = {"slave": args.slave, "timeout": args.timeout}
    if args.solarman:
        if not args.logger_serial:
            sys.exit("--logger-serial is required with --solarman (run 'discover' to find it)")
        return create_transport(
            "solarman", host=args.solarman, port=args.port, logger_serial=args.logger_serial, **common
        )
    if args.modbus_tcp:
        return create_transport("modbus_tcp", host=args.modbus_tcp, port=args.port, **common)
    if args.rtu_over_tcp:
        return create_transport("rtu_over_tcp", host=args.rtu_over_tcp, port=args.port, **common)
    if args.serial:
        return create_transport(
            "serial", device=args.serial, baudrate=args.baudrate, parity=args.parity, stopbits=args.stopbits, **common
        )
    sys.exit("Choose a connection: --solarman, --modbus-tcp, --rtu-over-tcp or --serial")


def _value(value):
    if isinstance(value, list):
        return value
    return value if isinstance(value, (int, float, bool, type(None))) else str(value)


async def run(args: argparse.Namespace) -> None:
    if args.command == "discover":
        for logger in await discover():
            print(f"{logger.ip}  mac={logger.mac}  serial={logger.serial}")
        return
    client = FortisClient(make_transport(args), load_profile(args.profile))
    try:
        if args.command == "identify":
            ident = await client.identify()
            print(
                json.dumps(
                    {
                        **{k: _value(v) for k, v in ident.raw.items()},
                        "kind": ident.kind,
                        "protocol": ident.protocol_version,
                        "firmware": ident.firmware,
                    },
                    indent=2,
                )
            )
        elif args.command == "read":
            await client.identify()
            data = await client.poll(force=True)
            for item in client.items:
                if item.key in data:
                    print(f"{item.key:34} {_value(data[item.key])!s:>24} {item.unit or ''}")
        elif args.command == "raw":
            regs = await client.read_registers(args.code, args.address, args.count)
            for i, r in enumerate(regs):
                print(f"{args.address + i:5}  0x{r:04X}  {r}")
        elif args.command == "write":
            await client.identify()
            value: object = args.value
            item = client.profile.by_key[args.key]
            if item.platform in ("number",):
                value = float(args.value)
            elif item.platform == "switch":
                value = args.value.lower() in ("1", "on", "true", "yes")
            print(f"{args.key} = {_value(await client.write(args.key, value))}")
    finally:
        await client.close()


def main() -> None:
    args = build_parser().parse_args()
    logging.basicConfig(
        level=logging.DEBUG if args.verbose else logging.WARNING, format="%(levelname)s %(name)s: %(message)s"
    )
    asyncio.run(run(args))


if __name__ == "__main__":
    main()
