"""Rede de transportes normalizada, pronta para o motor de rotas.

Junta as três fontes (rede urbana, CP, autocarros interurbanos) num único
conjunto de paragens + viagens com horas em minutos desde a meia-noite do dia
de serviço. `build_network(on_date)` carrega também o dia anterior e o seguinte
(com offset de ±1440 min) para que viagens depois da meia-noite funcionem.
"""

from __future__ import annotations

import math
from dataclasses import dataclass, field
from datetime import date, timedelta

# Tipos de serviço — usados para filtrar cenários e para calcular preços.
URBAN_BUS = "urban_bus"
TRAIN = "train"
INTERCITY_BUS = "intercity_bus"
ALL_KINDS = (URBAN_BUS, TRAIN, INTERCITY_BUS)

MODE_BY_KIND = {URBAN_BUS: "BUS", TRAIN: "TRAIN", INTERCITY_BUS: "BUS"}


@dataclass
class NetStop:
    id: str
    name: str
    lat: float
    lon: float


@dataclass
class Trip:
    id: str
    kind: str
    line: str  # "12", "IC", "FlixBus"...
    operator: str
    stop_ids: list[str]
    arrivals: list[int]  # minutos desde a meia-noite do dia pedido
    departures: list[int]


@dataclass
class Network:
    stops: dict[str, NetStop] = field(default_factory=dict)
    trips: list[Trip] = field(default_factory=list)

    def add_stop(self, stop: NetStop) -> None:
        self.stops.setdefault(stop.id, stop)


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6371.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dphi = p2 - p1
    dlmb = math.radians(lon2 - lon1)
    a = math.sin(dphi / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dlmb / 2) ** 2
    return 2 * r * math.asin(math.sqrt(a))


def parse_hhmm(text: str) -> int:
    """"HH:MM" ou "HH:MM:SS" (GTFS permite HH >= 24) -> minutos."""
    parts = text.split(":")
    return int(parts[0]) * 60 + int(parts[1])


def build_network(on_date: date | None = None, kinds: tuple[str, ...] = ALL_KINDS) -> Network:
    """Carrega os horários de `on_date` (e do dia antes/depois) das fontes pedidas."""
    from sources import covilha_timetable, cp_gtfs, intercity_scraper

    on_date = on_date or date.today()
    network = Network()
    cp_tables = cp_gtfs.load_cached_feed() if TRAIN in kinds else None

    for offset in (-1, 0, 1):
        day = on_date + timedelta(days=offset)
        shift = offset * 1440
        if URBAN_BUS in kinds:
            covilha_timetable.add_urban_trips(network, day, shift)
        if TRAIN in kinds:
            cp_gtfs.add_train_trips(network, cp_tables, day, shift)
        if INTERCITY_BUS in kinds:
            intercity_scraper.add_intercity_trips(network, day, shift)
    return network
