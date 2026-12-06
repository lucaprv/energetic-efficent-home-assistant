"""Find Solarman loggers on the LAN (UDP 48899) to learn their serial number."""

from __future__ import annotations

import asyncio
import socket
from dataclasses import dataclass

DISCOVERY_PORT = 48899
DISCOVERY_MESSAGES = (b"WIFIKIT-214028-READ", b"HF-A11ASSISTHREAD")


@dataclass(frozen=True)
class Logger:
    ip: str
    mac: str
    serial: int


class _Protocol(asyncio.DatagramProtocol):
    def __init__(self, targets: list[str]) -> None:
        self.targets = targets
        self.found: dict[str, Logger] = {}

    def connection_made(self, transport: asyncio.DatagramTransport) -> None:  # type: ignore[override]
        for target in self.targets:
            for message in DISCOVERY_MESSAGES:
                transport.sendto(message, (target, DISCOVERY_PORT))

    def datagram_received(self, data: bytes, addr: tuple[str, int]) -> None:
        parts = data.decode(errors="ignore").strip().split(",")
        if len(parts) == 3 and parts[2].isdigit():
            self.found[parts[0]] = Logger(parts[0], parts[1], int(parts[2]))


async def discover(targets: list[str] | str = "255.255.255.255", timeout: float = 1.5) -> list[Logger]:
    """Broadcast (or unicast to `targets`) the discovery probe and collect replies."""
    targets = [targets] if isinstance(targets, str) else targets
    loop = asyncio.get_running_loop()
    transport, protocol = await loop.create_datagram_endpoint(
        lambda: _Protocol(targets), family=socket.AF_INET, allow_broadcast=True
    )
    try:
        await asyncio.sleep(timeout)
    finally:
        transport.close()
    return list(protocol.found.values())
