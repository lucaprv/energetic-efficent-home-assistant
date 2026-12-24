"""Tiny stand-in for the Open-Meteo forecast and geocoding APIs, for the emulator test in CI.
With the base address .../night it is night now.

  python -I girasole/tools/fake_weather.py --port 8124
"""

import argparse
import datetime as dt
import json
import math
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

CODES = [1, 2, 3, 61, 0, 95, 45]


def forecast(night: bool) -> dict:
    start = dt.datetime.combine(dt.date.today(), dt.time())
    days = [start + dt.timedelta(days=i) for i in range(7)]
    hours = [start + dt.timedelta(hours=i) for i in range(24 * 7)]
    return {
        "current": {"temperature_2m": 13.4, "weather_code": 1, "is_day": int(not night), "cloud_cover": 20},
        "hourly": {
            "time": [h.strftime("%Y-%m-%dT%H:%M") for h in hours],
            "temperature_2m": [10 + 5 * math.sin((h.hour - 8) / 24 * 2 * math.pi) for h in hours],
            "weather_code": [CODES[i // 24] for i in range(len(hours))],
            "is_day": [int(7 < h.hour < 17) for h in hours],
            "shortwave_radiation": [max(0.0, 420 * math.sin((h.hour - 7) / 10 * math.pi)) if 7 < h.hour < 17 else 0.0 for h in hours],
        },
        "daily": {
            "time": [d.strftime("%Y-%m-%d") for d in days],
            "weather_code": CODES,
            "temperature_2m_max": [14, 13, 12, 10, 15, 11, 9],
            "temperature_2m_min": [5, 6, 7, 6, 4, 6, 3],
            "sunrise": [d.strftime("%Y-%m-%dT07:35") for d in days],
            "sunset": [d.strftime("%Y-%m-%dT16:43") for d in days],
            "shortwave_radiation_sum": [9.0, 8.1, 5.4, 3.2, 9.6, 2.9, 4.0],
        },
    }


class Handler(BaseHTTPRequestHandler):
    def do_GET(self) -> None:
        if self.path.startswith("/v1/search"):
            body = {"results": [{"name": "Roma", "admin1": "Lazio", "country": "Italia", "latitude": 41.89, "longitude": 12.51}]}
        else:
            body = forecast(night=self.path.startswith("/night"))
        data = json.dumps(body).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--port", type=int, default=8124)
    ThreadingHTTPServer(("0.0.0.0", parser.parse_args().port), Handler).serve_forever()
