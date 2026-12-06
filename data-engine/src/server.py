"""Serviço HTTP interno que expõe o motor de rotas ao backend (Diogo).

Só usa a biblioteca standard — o backend Node chama-o por HTTP em vez de
reimplementar o motor. O contrato é o mesmo de `POST /rotas` do backend
(backend/src/types/route.ts), por isso o controller só tem de reencaminhar o body:

    POST /rotas
    {"origin": {"lat": 40.28, "lng": -7.50}, "destination": {...},
     "departureTime": "08:30",          # opcional: "now" | "HH:MM" | "YYYY-MM-DDTHH:MM"
     "sortBy": "DURATION"}              # PRICE | DURATION | ARRIVAL
    -> {"options": [ RouteOption, ... ]}

    GET /health -> {"status": "ok"}

Uso:
    python src/server.py [--host 127.0.0.1] [--port 8001]
"""

from __future__ import annotations

import argparse
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlparse, parse_qs
from models import Coordinates, RouteOption
from routing_engine import find_routes, get_router, parse_departure

SORT_KEYS = {
    "PRICE": lambda o: (o.price_euros, o.duration_minutes),
    "DURATION": lambda o: (o.duration_minutes, o.price_euros),
    "ARRIVAL": lambda o: (_absolute_arrival(o), o.duration_minutes),
}


def _absolute_arrival(option: RouteOption) -> int:
    """Chegada em minutos desde a meia-noite do dia da pesquisa (a string
    "HH:MM" sozinha ordena mal as chegadas depois da meia-noite)."""
    first = option.legs[0].departure_time
    return int(first[:2]) * 60 + int(first[3:]) + option.duration_minutes


class BadRequest(Exception):
    pass


def _coordinates(body: dict, field: str) -> Coordinates:
    value = body.get(field)
    try:
        lat, lng = float(value["lat"]), float(value["lng"])
    except (TypeError, KeyError, ValueError):
        raise BadRequest(f"{field} tem de ser {{lat, lng}} numéricos") from None
    if not (-90 <= lat <= 90 and -180 <= lng <= 180):
        raise BadRequest(f"{field} fora do intervalo válido")
    return Coordinates(lat, lng)


def handle_rotas(body: dict) -> dict:
    origin = _coordinates(body, "origin")
    destination = _coordinates(body, "destination")
    sort_by = body.get("sortBy", "DURATION")
    if sort_by not in SORT_KEYS:
        raise BadRequest("sortBy tem de ser PRICE, DURATION ou ARRIVAL")
    departure = body.get("departureTime") or "now"
    try:
        parse_departure(departure)
    except ValueError:
        raise BadRequest('departureTime tem de ser "now", "HH:MM" ou "YYYY-MM-DDTHH:MM"') from None

    options = sorted(find_routes(origin, destination, departure), key=SORT_KEYS[sort_by])
    return {"options": [o.to_dict() for o in options]}



def handle_autocomplete(query: str) -> dict:
    """Pesquisa paragens reais da Covilhã a partir dos detalhes das linhas."""
    data_file = Path(__file__).resolve().parent.parent / "data" / "covilha" / "route_details.json"

    with data_file.open(encoding="utf-8") as file:
        routes = json.load(file)

    stops = {}

    for line, route in routes.items():
        for item in route.get("stops", []):
            stage = item.get("stage", {})
            position = stage.get("position", {})

            stop_id = stage.get("id")
            name = stage.get("name")
            lat = position.get("lat")
            lng = position.get("lon")

            if not stop_id or not name or lat is None or lng is None:
                continue

            if stop_id not in stops:
                stops[stop_id] = {
                    "id": stop_id,
                    "name": name,
                    "lat": lat,
                    "lng": lng,
                    "lines": []
                }

            if line not in stops[stop_id]["lines"]:
                stops[stop_id]["lines"].append(line)

    normalized_query = query.strip().casefold()

    results = [
        stop for stop in stops.values()
        if normalized_query in stop["name"].casefold()
    ]

    results.sort(key=lambda stop: stop["name"].casefold())

    return {"results": results[:20]}


class Handler(BaseHTTPRequestHandler):
    def _send(self, status: int, payload: dict) -> None:
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self) -> None:
        parsed = urlparse(self.path)

        if parsed.path == "/health":
            self._send(200, {"status": "ok"})

        elif parsed.path == "/autocomplete":
            query = parse_qs(parsed.query).get("q", [""])[0]

            try:
                self._send(200, handle_autocomplete(query))
            except Exception as exc:
                self._send(500, {"error": f"erro no autocomplete: {exc}"})

        else:
            self._send(404, {"error": "não encontrado"})

    def do_POST(self) -> None:
        if self.path != "/rotas":
            return self._send(404, {"error": "não encontrado"})

        try:
            length = int(self.headers.get("Content-Length", 0))
            body = json.loads(self.rfile.read(length) or b"{}")

            if not isinstance(body, dict):
                raise BadRequest("o corpo tem de ser um objeto JSON")

            self._send(200, handle_rotas(body))

        except (BadRequest, json.JSONDecodeError) as exc:
            self._send(400, {"error": str(exc)})

        except Exception as exc:
            self._send(500, {
                "error": f"erro interno no motor de rotas: {exc}"
            })

    def log_message(self, format: str, *args) -> None:
        print(f"{self.address_string()} {format % args}")

def main() -> None:
    parser = argparse.ArgumentParser(description="Serviço HTTP do motor de rotas.")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=8001)
    args = parser.parse_args()

    print("A carregar horários...")
    from datetime import date

    get_router(date.today())  # pré-carrega para a 1ª pesquisa não demorar
    print(f"Motor de rotas a ouvir em http://{args.host}:{args.port}")
    ThreadingHTTPServer((args.host, args.port), Handler).serve_forever()


if __name__ == "__main__":
    main()
