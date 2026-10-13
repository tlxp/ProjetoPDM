"""Modelos de dados. As classes RouteLeg/RouteOption espelham o contrato
partilhado com o backend (backend/src/types/route.ts) — os nomes dos campos
em to_dict() têm de corresponder exatamente ao JSON esperado pelo mobile.
"""

from dataclasses import dataclass, field


@dataclass
class Stop:
    id: str
    name: str
    lat: float
    lon: float


@dataclass
class Coordinates:
    lat: float
    lng: float

    def to_dict(self) -> dict:
        return {"lat": self.lat, "lng": self.lng}


@dataclass
class RouteLeg:
    mode: str  # "WALK" | "BUS" | "METRO" | "TRAIN"
    from_stop: str
    to_stop: str
    departure_time: str
    arrival_time: str
    path: list[Coordinates] = field(default_factory=list)
    line: str | None = None
    # Só usados internamente (preço) — não fazem parte do contrato com o backend.
    operator: str | None = None
    distance_km: float = 0.0

    def to_dict(self) -> dict:
        return {
            "mode": self.mode,
            "line": self.line,
            "fromStop": self.from_stop,
            "toStop": self.to_stop,
            "departureTime": self.departure_time,
            "arrivalTime": self.arrival_time,
            "path": [p.to_dict() for p in self.path],
        }


@dataclass
class RouteOption:
    id: str
    price_euros: float
    duration_minutes: int
    arrival_time: str
    transfers: int
    legs: list[RouteLeg] = field(default_factory=list)

    def to_dict(self) -> dict:
        return {
            "id": self.id,
            "priceEuros": self.price_euros,
            "durationMinutes": self.duration_minutes,
            "arrivalTime": self.arrival_time,
            "transfers": self.transfers,
            "legs": [leg.to_dict() for leg in self.legs],
        }
