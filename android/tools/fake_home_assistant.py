"""Tiny stand-in for the Home Assistant REST API, for the Android CI smoke test.

Answers GET /api/, POST /api/template (as if the Fortis integration were installed) and GET /api/states.
Token: "test-token-1234567890abcdef".
  python -I android/tools/fake_home_assistant.py --port 8123
"""

import argparse
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

TOKEN = "test-token-1234567890abcdef"

ENTITIES = [
    ("sensor.fortis_pv_power", "3120", "Fortis PV power", "W"),
    ("sensor.fortis_grid_power", "870", "Fortis Grid power", "W"),
    ("sensor.fortis_load_power", "640", "Fortis Load power", "W"),
    ("sensor.fortis_battery_power", "-1610", "Fortis Battery power", "W"),
    ("sensor.fortis_battery_soc", "82", "Fortis Battery SOC", "%"),
    ("sensor.fortis_battery_state", "Charging", "Fortis Battery state", ""),
    ("sensor.fortis_running_state", "On grid", "Fortis Running state", ""),
    ("sensor.fortis_today_pv_production", "9.4", "Fortis Today PV production", "kWh"),
    ("sensor.fortis_today_load_consumption", "6.1", "Fortis Today load consumption", "kWh"),
    ("sensor.fortis_today_energy_import", "0.8", "Fortis Today energy import", "kWh"),
    ("sensor.fortis_today_energy_export", "2.2", "Fortis Today energy export", "kWh"),
    ("sensor.fortis_battery_capacity", "200.0", "Fortis Battery capacity", "Ah"),
    ("sensor.fortis_faults_and_alarms", "OK", "Fortis Faults and alarms", ""),
]


class Handler(BaseHTTPRequestHandler):
    def _send(self, code: int, body: str) -> None:
        data = body.encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def _authorized(self) -> bool:
        if self.headers.get("Authorization") != f"Bearer {TOKEN}":
            self._send(401, '{"message": "401: Unauthorized"}')
            return False
        return True

    def do_GET(self) -> None:  # noqa: N802
        if not self._authorized():
            return
        if self.path == "/api/":
            self._send(200, '{"message": "API running."}')
        elif self.path == "/api/states":
            self._send(200, json.dumps([
                {"entity_id": e, "state": s, "attributes": {"friendly_name": f, "unit_of_measurement": u}}
                for e, s, f, u in ENTITIES
            ]))
        else:
            self._send(404, "{}")

    def do_POST(self) -> None:  # noqa: N802
        if not self._authorized():
            return
        length = int(self.headers.get("Content-Length") or 0)
        body = json.loads(self.rfile.read(length) or b"{}")
        if self.path == "/api/template" and "integration_entities('fortis')" in body.get("template", ""):
            rendered = {
                "device": {"name": "Fortis", "model": "FRT-6M-SLP", "serial": "HA0000000000001", "model_id": "201",
                           "sw": "102.03", "hw": "1.00"},
                "entities": [[e, s, f, u, [] if e.endswith("faults_and_alarms") else None] for e, s, f, u in ENTITIES],
            }
            self._send(200, json.dumps(rendered))
        else:
            self._send(400, "{}")

    def log_message(self, *args) -> None:
        pass


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=8123)
    args = parser.parse_args()
    server = ThreadingHTTPServer((args.host, args.port), Handler)
    print("PORT", server.server_address[1], flush=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
