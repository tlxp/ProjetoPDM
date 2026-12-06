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
    """Carrega a rede de transportes a partir da base de dados Neon."""
    from neon_loader import build_network_from_neon

    return build_network_from_neon(on_date=on_date, kinds=kinds)
