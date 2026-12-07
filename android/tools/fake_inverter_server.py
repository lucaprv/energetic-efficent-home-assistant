"""Serve the integration's in-memory Afore inverter (tests/fake_inverter.py) on localhost.

Used by the Kotlin end-to-end tests and handy to try the Android app from an emulator:
  python -I android/tools/fake_inverter_server.py solarman [--host 0.0.0.0] [--port 8899]
Prints "PORT <n>" once listening. Kinds: solarman, modbus_tcp, rtu_over_tcp.
Solarman logger serial: 2712345678, Modbus slave 1.
"""

import argparse
import asyncio
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
sys.path.insert(0, str(ROOT / "tests"))
import _load_pyfortis  # noqa: E402

_load_pyfortis.load()
import fake_inverter  # noqa: E402


async def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("kind", choices=["solarman", "modbus_tcp", "rtu_over_tcp"])
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=0)
    parser.add_argument("--heartbeat", action="store_true", help="send a logger heartbeat before each answer")
    args = parser.parse_args()
    inv = fake_inverter.afore_6k()
    inv.send_heartbeat_first = args.heartbeat
    handler = {"solarman": inv._solarman, "modbus_tcp": inv._modbus_tcp, "rtu_over_tcp": inv._rtu_over_tcp}[args.kind]
    server = await asyncio.start_server(handler, args.host, args.port)
    print("PORT", server.sockets[0].getsockname()[1], flush=True)
    async with server:
        await server.serve_forever()


asyncio.run(main())
