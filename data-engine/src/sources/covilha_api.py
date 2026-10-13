"""Cliente para a API pública (não documentada) da Covilhã Mobilidade / Transdev.

A Covilhã Mobilidade não publica um feed GTFS oficial (confirmado: nao consta em
dados.gov.pt nem em mobilitydatabase.org). A app oficial ("Covilhã Mobilidade",
Google Play/App Store) e o site covilhamobilidade.pt consomem uma API JSON da
Eleven Systems (fornecedor da plataforma, usado por vários operadores em PT).

Endpoints identificados a partir do bundle JS do site (site.min.js / schedule.min.js
carregam `apiurlCMS = "https://cov.elevensystems.pt/api/cms/"` e fazem `$.ajax`
para lá; testando o host base encontraram-se também endpoints fora do prefixo cms):

- GET /api/Stops
    -> [{"id", "name", "nameShort", "position": {"lat", "lon"}}, ...]
    Todas as paragens da rede urbana (equivalente a stops.txt do GTFS).

- GET /api/Routes
    -> [{"id", "name", "nameShort", "color", "isActive"}, ...]
    As 16 linhas atuais (8 municipais, linhas N/urbanas novas, UNI, SERRA...).
    Equivalente a routes.txt.

- GET /api/Routes/{id}
    -> {"shape": "<polyline codificada estilo Google>",
        "stops": [{"sequence", "stage": {id, name, nameShort, position},
                    "departureTime", "arrivalTime"}, ...]}
    Traçado da linha (para desenhar no mapa) + sequência de paragens.
    NOTA: departureTime/arrivalTime vêm a 0 — esta API não expõe os horários
    reais por paragem, só a topologia da linha. Os horários reais só existem
    nos PDFs (ver `covilha_pdf_schedules.py`).

- GET /api/cms/Schedules/Career
    -> [{"id", "name", "nameShort", "type": "career", "fileName": "<url do PDF>",
         "description"}, ...]
    Lista de linhas com o link direto para o horário em PDF de cada uma.

Esta API é pública (sem autenticação) mas não é oficial/documentada — pode mudar
sem aviso. Ser bom cidadão: cachear localmente (ver `main()`), não fazer polling
frequente, e ter um plano B caso deixe de responder (contactar a Covilhã
Mobilidade a pedir um feed GTFS, tal como outras autarquias já disponibilizam).
"""

from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path
import json

import requests

BASE_URL = "https://cov.elevensystems.pt/api/"
DATA_DIR = Path(__file__).parent.parent.parent / "data" / "covilha"

REQUEST_TIMEOUT = 15

# O servidor responde 403 ao User-Agent por omissão do `requests`
# ("python-requests/x.y") — um UA de browser resolve.
HEADERS = {"User-Agent": "Mozilla/5.0 (compatible; ProjetoPDM-data-engine/0.1)"}


def _get(path: str) -> requests.Response:
    response = requests.get(f"{BASE_URL}{path}", headers=HEADERS, timeout=REQUEST_TIMEOUT)
    response.raise_for_status()
    return response


@dataclass
class CovilhaStop:
    id: str
    name: str
    name_short: str
    lat: float
    lon: float


@dataclass
class CovilhaRoute:
    id: str
    name: str
    name_short: str
    color: str
    is_active: bool


def get_stops() -> list[CovilhaStop]:
    """Todas as paragens da rede urbana da Covilhã."""
    response = _get("Stops")
    return [
        CovilhaStop(
            id=item["id"],
            name=item["name"],
            name_short=item["nameShort"],
            lat=item["position"]["lat"],
            lon=item["position"]["lon"],
        )
        for item in response.json()
    ]


def get_routes() -> list[CovilhaRoute]:
    """Todas as linhas ativas e inativas da rede urbana."""
    response = _get("Routes")
    return [
        CovilhaRoute(
            id=item["id"],
            name=item["name"],
            name_short=item["nameShort"],
            color=item["color"],
            is_active=item["isActive"],
        )
        for item in response.json()
    ]


def get_route_detail(route_id: str) -> dict:
    """Traçado (polyline) + sequência ordenada de paragens de uma linha.

    Devolve o JSON tal como a API o dá (shape ainda codificada) — usar
    `decode_polyline` para obter a lista de coordenadas do traçado.
    """
    response = _get(f"Routes/{route_id}")
    return response.json()


def get_schedule_pdfs(schedule_type: str = "Career") -> list[dict]:
    """Lista de linhas com o link para o horário oficial em PDF de cada uma.

    schedule_type: "Career" (carreiras urbanas) é o único tipo confirmado;
    o botão "Expresso" existe na UI mas ainda não tem handler (ver
    schedule.min.js: `$("#btnExpresso").on("click", function(){})` está vazio).
    """
    response = _get(f"cms/Schedules/{schedule_type}")
    return response.json()


def load_route_details(force_refresh: bool = False) -> dict[str, dict]:
    """Detalhe (traçado + paragens por ordem) de todas as linhas, {nameShort: detalhe}.
    Fica em cache em data/covilha/route_details.json — a rede muda raramente."""
    path = DATA_DIR / "route_details.json"
    if path.exists() and not force_refresh:
        return json.loads(path.read_text(encoding="utf-8"))
    details = {route.name_short: get_route_detail(route.id) for route in get_routes()}
    _save_json(details, "route_details.json")
    return details


def decode_polyline(encoded: str) -> list[tuple[float, float]]:
    """Descodifica uma polyline no formato Google (mesmo usado pelo Google Maps).

    Implementação própria para não trazer uma dependência extra só para isto.
    Devolve lista de (lat, lon).
    """
    coordinates: list[tuple[float, float]] = []
    index = lat = lon = 0

    while index < len(encoded):
        for is_lat in (True, False):
            shift = result = 0
            while True:
                byte = ord(encoded[index]) - 63
                index += 1
                result |= (byte & 0x1F) << shift
                shift += 5
                if byte < 0x20:
                    break
            delta = ~(result >> 1) if result & 1 else result >> 1
            if is_lat:
                lat += delta
            else:
                lon += delta
        coordinates.append((lat / 1e5, lon / 1e5))

    return coordinates


def _save_json(data: object, filename: str) -> Path:
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    path = DATA_DIR / filename
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
    return path


if __name__ == "__main__":
    stops = get_stops()
    routes = get_routes()
    schedules = get_schedule_pdfs()

    stops_path = _save_json([s.__dict__ for s in stops], "stops.json")
    routes_path = _save_json([r.__dict__ for r in routes], "routes.json")
    schedules_path = _save_json(schedules, "schedule_pdfs.json")

    print(f"{len(stops)} paragens -> {stops_path}")
    print(f"{len(routes)} linhas -> {routes_path}")
    print(f"{len(schedules)} horários (PDF) -> {schedules_path}")
