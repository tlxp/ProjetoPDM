"""Exporta rotas calculadas pelo motor (RAPTOR + dados reais) para a app Android.

A app usa estes dados em vez de dados inventados: para cada par origem→destino do catálogo de locais
e para várias horas de partida, corre `find_routes` e guarda as opções devolvidas (com horas,
preços, linhas e traçados reais). O resultado vai para `android/app/src/main/assets/routes_mock.json`.

Uso (depois de `python src/bootstrap.py`):
    python src/export_mock.py
"""

from __future__ import annotations

import json
import sys
from datetime import date, timedelta
from pathlib import Path

from calendar_pt import national_holidays
from models import Coordinates
from routing_engine import find_routes, get_router

OUT = Path(__file__).resolve().parents[2] / "android" / "app" / "src" / "main" / "assets" / "routes_mock.json"

# Horas de partida pré-calculadas (a app escolhe a primeira >= à hora pedida).
SLOTS = ["06:00", "08:00", "10:00", "12:00", "14:00", "16:00", "18:00", "20:00"]

MAX_PATH_POINTS = 6
MAX_TINY_WALK_MIN = 2  # troços a pé de 2 min ou menos nas pontas são ruído

# (nome, subtítulo, lat, lng). Coordenadas = paragens reais da rede do motor.
CITIES = [
    ("Lisboa · Santa Apolónia", "Estação CP", 38.7158, -9.1207),
    ("Lisboa · Oriente", "Estação CP", 38.7678, -9.0991),
    ("Porto · Campanhã", "Estação CP · FlixBus", 41.1486, -8.5854),
    ("Porto · Aeroporto", "FlixBus", 41.2370, -8.6700),
    ("Guarda", "Estação CP", 40.5515, -7.2393),
    ("Castelo Branco", "Estação CP", 39.8181, -7.4907),
    ("Fundão", "Estação CP", 40.1414, -7.4964),
    ("Entroncamento", "Estação CP", 39.4617, -8.4739),
    ("Abrantes", "Estação CP", 39.4402, -8.1943),
    ("Belmonte · Manteigas", "Estação CP", 40.3333, -7.3363),
]
COVILHA = [
    ("Covilhã · Terminal Rodoviário", "FlixBus · Autocarros urbanos", 40.2738, -7.4984),
    ("Covilhã · Estação CP", "Linha da Beira Baixa", 40.2775, -7.4961),
    ("UBI", "Covilhã", 40.2779, -7.5086),
    ("UBI · Pólo IV", "Covilhã", 40.2888, -7.5151),
    ("UBI · Pólo III", "Covilhã", 40.2686, -7.4941),
    ("UBI · Ação Social", "Covilhã", 40.2737, -7.5074),
    ("Praça do Município", "Covilhã", 40.2805, -7.5042),
    ("Jardim Público", "Covilhã", 40.2841, -7.5051),
    ("Mercado Municipal", "Covilhã", 40.2790, -7.5046),
    ("Biblioteca Municipal", "Covilhã", 40.2756, -7.4988),
    ("Hospital", "Covilhã", 40.2652, -7.4922),
    ("Shopping Sporting", "Covilhã", 40.2803, -7.5026),
    ("Serra Shopping", "Covilhã", 40.2704, -7.5016),
    ("Estádio Municipal", "Covilhã", 40.2832, -7.5128),
    ("Parque Industrial Canhoso", "Covilhã", 40.2899, -7.4830),
    ("Tortosendo", "Junta de Freguesia", 40.2352, -7.5279),
    ("Boidobra", "Terminal", 40.2484, -7.4970),
    ("Pousada da Serra da Estrela", "Covilhã", 40.2924, -7.5329),
]


def decimate(points: list[tuple[float, float]], limit: int = MAX_PATH_POINTS) -> list[tuple[float, float]]:
    if len(points) <= limit:
        return points
    step = (len(points) - 1) / (limit - 1)
    return [points[round(i * step)] for i in range(limit)]


def minutes(hhmm: str) -> int:
    return int(hhmm[:2]) * 60 + int(hhmm[3:5])


# Paragens da Covilhã para o quadro "Próximas partidas" (id na rede do motor -> nome na app).
DEPARTURE_STOPS = {
    "cp:94_54007": "Estação CP",
    "ic:covilha": "Terminal Rodoviário",
    "cov:12": "Terminal Rodoviário",
    "cov:121": "Terminal Rodoviário",
    "cov:122": "Terminal Rodoviário",
    "cov:111": "Praça do Município",
    "cov:7204": "Praça do Município",
}
LAST_SLOTS = ["18:00", "19:00", "20:00", "21:00", "22:00", "23:00"]


def next_ordinary_weekday(start: date) -> date:
    """Dia útil normal (de segunda a sexta e fora de feriado) a partir de `start`."""
    day = start
    while day.weekday() >= 5 or day in national_holidays(day.year):
        day += timedelta(days=1)
    return day


def departures_board(router) -> list[list]:
    """[modo, linha, paragem, destino, minuto do dia] de todas as partidas das paragens principais."""
    stops = router.network.stops
    seen: set[tuple] = set()
    for trip in router.network.trips:
        for i, stop_id in enumerate(trip.stop_ids[:-1]):
            name = DEPARTURE_STOPS.get(stop_id)
            minute = trip.departures[i]
            if name is None or not 0 <= minute < 1440:
                continue
            destination = stops[trip.stop_ids[-1]].name
            if destination == stops[stop_id].name:
                continue
            mode = "TRAIN" if trip.kind == "train" else "BUS"
            seen.add((mode, trip.line, name, destination, minute))
    return [list(d) for d in sorted(seen, key=lambda d: d[4])]


def main() -> None:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    day = next_ordinary_weekday(date.today())
    router = get_router(day)

    places = [{"name": n, "subtitle": s, "lat": la, "lng": lo, "city": True} for n, s, la, lo in CITIES]
    places += [{"name": n, "subtitle": s, "lat": la, "lng": lo, "city": False} for n, s, la, lo in COVILHA]

    paths: list[list[float]] = []
    path_index: dict[tuple, int] = {}

    def path_id(leg) -> int:
        pts = decimate([(round(c.lat, 5), round(c.lng, 5)) for c in leg.path])
        key = tuple(pts)
        if key not in path_index:
            path_index[key] = len(paths)
            paths.append([v for p in pts for v in p])
        return path_index[key]

    pairs: dict[str, dict[str, list]] = {}
    last: dict[str, str] = {}
    sources = [(a, b) for a in CITIES for b in COVILHA] + [(b, a) for a in CITIES for b in COVILHA]
    sources += [(a, b) for a in COVILHA for b in COVILHA if a is not b]

    for origin, dest in sources:
        by_slot: dict[str, list] = {}
        for slot in SLOTS:
            options = find_routes(Coordinates(origin[2], origin[3]), Coordinates(dest[2], dest[3]), slot, on_date=day, router=router)
            encoded = []
            for o in options:
                legs = []
                for i, leg in enumerate(o.legs):
                    walk_min = (minutes(leg.arrival_time) - minutes(leg.departure_time)) % 1440
                    if leg.mode == "WALK" and walk_min <= MAX_TINY_WALK_MIN and (i == 0 or i == len(o.legs) - 1):
                        continue
                    frm = origin[0] if leg.from_stop == "Origem" else leg.from_stop
                    to = dest[0] if leg.to_stop == "Destino" else leg.to_stop
                    legs.append([leg.mode, leg.line, frm, to, leg.departure_time, leg.arrival_time, path_id(leg)])
                if legs:
                    encoded.append(
                        {"id": o.id, "price": o.price_euros, "dur": o.duration_minutes, "arr": o.arrival_time,
                         "tr": o.transfers, "legs": legs}
                    )
            if encoded:
                by_slot[slot] = encoded
        if by_slot:
            pairs[f"{origin[0]}>{dest[0]}"] = by_slot
            # Última partida do dia (hora do primeiro transporte, não do troço a pé).
            starts = []
            for slot in LAST_SLOTS:
                for o in find_routes(Coordinates(origin[2], origin[3]), Coordinates(dest[2], dest[3]), slot,
                                     on_date=day, router=router):
                    ride = next((leg for leg in o.legs if leg.mode != "WALK"), None)
                    if ride and minutes(ride.departure_time) >= minutes(slot):
                        starts.append(ride.departure_time)
            if starts:
                last[f"{origin[0]}>{dest[0]}"] = max(starts)

    data = {
        "generatedOn": date.today().isoformat(),
        "timetableDay": day.isoformat(),
        "note": "Gerado por data-engine/src/export_mock.py (motor RAPTOR + dados reais). Horários de dia útil.",
        "slots": SLOTS,
        "places": places,
        "paths": paths,
        "pairs": pairs,
        "last": last,
        "departures": departures_board(router),
    }
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    with_routes = len(pairs)
    print(f"{with_routes}/{len(sources)} pares com rotas, {len(paths)} traçados, {OUT.stat().st_size / 1024:.0f} KB -> {OUT}")


if __name__ == "__main__":
    main()
