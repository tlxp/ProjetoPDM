"""Motor de cálculo de rotas multimodal (rede urbana + comboio + autocarro interurbano).

Algoritmo: RAPTOR (Delling et al.) sobre os horários reais carregados em
`network.build_network` — cada ronda k calcula a chegada mais cedo a cada
paragem usando no máximo k viagens, o que dá "de borla" o compromisso
chegada-mais-cedo vs. número de transbordos. A pé liga paragens próximas
(transbordos) e a origem/destino às paragens à volta.

`find_routes()` é o ponto de entrada usado pela API do Diogo (via
backend/src/controllers/rotasController.ts). Para variar as opções devolvidas
(mais rápida / mais barata / chegada mais cedo) corre-se o RAPTOR para vários
subconjuntos de tipos de serviço (ex: sem comboio) e várias horas de partida,
e escolhe-se entre os candidatos obtidos.
"""

from __future__ import annotations

import bisect
import itertools
import math
from dataclasses import dataclass, field
from datetime import date, datetime
from functools import lru_cache

from models import Coordinates, RouteLeg, RouteOption
from network import ALL_KINDS, MODE_BY_KIND, Network, NetStop, Trip, build_network, haversine_km
from pricing import URBAN_OPERATOR, estimate_price

INF = 10**9
WALK_SPEED_M_PER_MIN = 75.0  # 4,5 km/h
WALK_DETOUR = 1.3  # percurso a pé real vs. linha reta
MAX_ACCESS_WALK_M = 1200
MAX_ACCESS_STOPS_PER_KIND = 12  # por tipo de serviço, para os terminais não ficarem atrás das paragens urbanas
TRANSFER_WALK_M = 400
WALK_ONLY_MAX_M = 2500
TRANSFER_BUFFER_MIN = 2
MAX_ROUNDS = 4  # até 4 viagens = 3 transbordos
RANGE_HORIZON_MIN = 180  # procura partidas até 3h depois da hora pedida
MAX_RANGE_STEPS = 60
FALLBACK_ACCESS_WALK_M = 2000  # se não houver paragens a ≤1,2 km
MAX_OPTIONS = 3
MAX_JOURNEY_MIN = 14 * 60


def walk_minutes(meters: float) -> int:
    return max(1, math.ceil(meters * WALK_DETOUR / WALK_SPEED_M_PER_MIN))


@dataclass
class Pattern:
    """Conjunto de viagens com a mesma sequência de paragens."""

    kind: str
    stop_ids: list[str]
    trips: list[Trip] = field(default_factory=list)
    departures_at: list[list[int]] = field(default_factory=list)  # [índice][viagem]

    def finalize(self) -> None:
        self.trips.sort(key=lambda t: t.departures[0])
        self.departures_at = [[t.departures[i] for t in self.trips] for i in range(len(self.stop_ids))]

    def earliest_trip(self, index: int, not_before: int) -> int | None:
        pos = bisect.bisect_left(self.departures_at[index], not_before)
        return pos if pos < len(self.trips) else None


@dataclass
class Ride:
    trip: Trip
    board: int
    alight: int


@dataclass
class Journey:
    """Resultado do RAPTOR: a pé até ao 1º ponto de embarque, viagens ligadas
    por transbordos a pé, a pé até ao destino."""

    steps: list  # ("walk", from_id, to_id, minutes) | ("ride", Ride)
    access_minutes: int
    egress_minutes: int
    arrival: int

    def start(self) -> int:
        """Hora a que se sai da origem (o mais tarde possível para apanhar a 1ª viagem)."""
        ride = next(s[1] for s in self.steps if s[0] == "ride")
        return ride.trip.departures[ride.board] - self.access_minutes

    def signature(self) -> tuple:
        return tuple((s[1].trip.id, s[1].board, s[1].alight) for s in self.steps if s[0] == "ride")


class Router:
    def __init__(self, network: Network):
        self.network = network
        self.patterns = self._build_patterns()
        self.stop_patterns: dict[str, list[tuple[int, int]]] = {}
        for p_idx, pattern in enumerate(self.patterns):
            for i, stop_id in enumerate(pattern.stop_ids):
                self.stop_patterns.setdefault(stop_id, []).append((p_idx, i))
        self.stop_kinds: dict[str, set[str]] = {
            stop_id: {self.patterns[p_idx].kind for p_idx, _ in entries} for stop_id, entries in self.stop_patterns.items()
        }
        self.footpaths = self._build_footpaths()

    def _build_patterns(self) -> list[Pattern]:
        by_key: dict[tuple, Pattern] = {}
        for trip in self.network.trips:
            key = (trip.kind, trip.line, tuple(trip.stop_ids))
            pattern = by_key.setdefault(key, Pattern(kind=trip.kind, stop_ids=list(trip.stop_ids)))
            pattern.trips.append(trip)
        patterns = list(by_key.values())
        for pattern in patterns:
            pattern.finalize()
        return patterns

    def _build_footpaths(self) -> dict[str, list[tuple[str, int]]]:
        """Transbordos a pé entre paragens a menos de TRANSFER_WALK_M."""
        stops = [s for s in self.network.stops.values() if s.id in self.stop_patterns]
        footpaths: dict[str, list[tuple[str, int]]] = {s.id: [] for s in stops}
        for a, b in itertools.combinations(stops, 2):
            if abs(a.lat - b.lat) > 0.005 or abs(a.lon - b.lon) > 0.007:  # ~500 m, evita haversine
                continue
            meters = haversine_km(a.lat, a.lon, b.lat, b.lon) * 1000
            if meters <= TRANSFER_WALK_M:
                minutes = walk_minutes(meters)
                footpaths[a.id].append((b.id, minutes))
                footpaths[b.id].append((a.id, minutes))
        return footpaths

    def nearby_stops(self, point: Coordinates, max_meters: float = MAX_ACCESS_WALK_M) -> list[tuple[str, int]]:
        found = self._stops_within(point, max_meters)
        if not found and max_meters < FALLBACK_ACCESS_WALK_M:
            found = self._stops_within(point, FALLBACK_ACCESS_WALK_M)
        # As N mais próximas de *cada tipo* (urbano, comboio, interurbano): só as N mais próximas no total
        # deixavam de fora o terminal/estação quando há muitas paragens urbanas à volta (ex: UBI).
        per_kind: dict[str, int] = {}
        picked = []
        for m, stop_id in found:
            kinds = self.stop_kinds[stop_id]
            if any(per_kind.get(k, 0) < MAX_ACCESS_STOPS_PER_KIND for k in kinds):
                picked.append((stop_id, walk_minutes(m)))
                for k in kinds:
                    per_kind[k] = per_kind.get(k, 0) + 1
        return picked

    def _stops_within(self, point: Coordinates, max_meters: float) -> list[tuple[float, str]]:
        found = []
        for stop in self.network.stops.values():
            if stop.id not in self.stop_patterns:
                continue
            meters = haversine_km(point.lat, point.lng, stop.lat, stop.lon) * 1000
            if meters <= max_meters:
                found.append((meters, stop.id))
        found.sort()
        return found

    def search(
        self,
        access: list[tuple[str, int]],
        egress: list[tuple[str, int]],
        depart: int,
        kinds: frozenset[str] = frozenset(ALL_KINDS),
    ) -> list[Journey]:
        """RAPTOR. Devolve, por ronda onde a chegada ao destino melhora, uma Journey."""
        allowed = [i for i, p in enumerate(self.patterns) if p.kind in kinds]
        allowed_set = set(allowed)

        best: dict[str, int] = {}
        access_labels: set[str] = set()
        parents: list[dict[str, tuple]] = [{}]
        for stop_id, minutes in access:
            best[stop_id] = depart + minutes
            parents[0][stop_id] = ("access", minutes)
            access_labels.add(stop_id)
        marked = set(best)

        egress_by_stop = dict(egress)
        journeys: list[Journey] = []
        best_arrival = INF

        for k in range(1, MAX_ROUNDS + 1):
            queue: dict[int, int] = {}
            for stop_id in marked:
                for p_idx, i in self.stop_patterns.get(stop_id, ()):
                    if p_idx in allowed_set and (p_idx not in queue or i < queue[p_idx]):
                        queue[p_idx] = i

            prev_best = dict(best)
            prev_access = set(access_labels)
            parents.append({})
            ride_marked: set[str] = set()

            for p_idx, start in queue.items():
                pattern = self.patterns[p_idx]
                current = None  # índice da viagem em pattern.trips
                board_i = 0
                for i in range(start, len(pattern.stop_ids)):
                    stop_id = pattern.stop_ids[i]
                    if current is not None:
                        arrival = pattern.trips[current].arrivals[i]
                        if arrival < best.get(stop_id, INF):
                            best[stop_id] = arrival
                            parents[k][stop_id] = ("ride", Ride(pattern.trips[current], board_i, i))
                            access_labels.discard(stop_id)
                            ride_marked.add(stop_id)
                    ready = prev_best.get(stop_id)
                    if ready is not None:
                        buffer = 0 if stop_id in prev_access else TRANSFER_BUFFER_MIN
                        candidate = pattern.earliest_trip(i, ready + buffer)
                        if candidate is not None and (current is None or candidate < current):
                            current, board_i = candidate, i

            marked = set(ride_marked)
            for stop_id in ride_marked:
                for other, minutes in self.footpaths.get(stop_id, ()):
                    arrival = best[stop_id] + minutes
                    if arrival < best.get(other, INF):
                        best[other] = arrival
                        parents[k][other] = ("walk", stop_id, minutes)
                        access_labels.discard(other)
                        marked.add(other)

            # chegada ao destino com ≤ k viagens
            round_best, round_stop = INF, None
            for stop_id, minutes in egress_by_stop.items():
                # paragens só alcançadas a pé desde a origem não são viagens
                if stop_id in best and stop_id not in access_labels and best[stop_id] + minutes < round_best:
                    round_best, round_stop = best[stop_id] + minutes, stop_id
            if round_stop is not None and round_best < best_arrival:
                best_arrival = round_best
                journey = self._reconstruct(parents, round_stop, k, egress_by_stop[round_stop], round_best)
                if journey:
                    journeys.append(journey)
            if not marked:
                break
        return journeys

    def search_range(self, access, egress, depart: int, kinds: frozenset[str]) -> list[Journey]:
        """Corre o RAPTOR para várias horas de partida (cada vez logo depois da
        saída da 1ª viagem anterior), para apanhar as partidas seguintes e a que
        sai o mais tarde possível para a mesma chegada."""
        results: list[Journey] = []
        current = depart
        last_arrival = None
        for _ in range(MAX_RANGE_STEPS):
            journeys = self.search(access, egress, current, kinds)
            if not journeys:
                break
            results += journeys
            arrival = min(j.arrival for j in journeys)
            # passado o horizonte, só continua enquanto ainda estiver a adiar a
            # saída para a mesma chegada (evita esperas inúteis na origem)
            if current > depart + RANGE_HORIZON_MIN and arrival != last_arrival:
                break
            last_arrival = arrival
            current = min(j.start() for j in journeys) + 1
        return results

    @staticmethod
    def _reconstruct(parents, stop_id: str, k: int, egress_minutes: int, arrival: int) -> Journey | None:
        steps: list = []
        access_minutes = 0
        current, round_k = stop_id, k
        while True:
            round_found = next((j for j in range(round_k, -1, -1) if current in parents[j]), None)
            if round_found is None:
                return None
            label = parents[round_found][current]
            if label[0] == "access":
                access_minutes = label[1]
                steps.append(("access", current, current, label[1]))
                break
            if label[0] == "walk":
                _, from_stop, minutes = label
                steps.append(("walk", from_stop, current, minutes))
                current, round_k = from_stop, round_found
                continue
            ride: Ride = label[1]
            steps.append(("ride", ride))
            current, round_k = ride.trip.stop_ids[ride.board], round_found - 1
        steps.reverse()
        steps = [s for s in steps if s[0] != "access"]
        return Journey(steps=steps, access_minutes=access_minutes, egress_minutes=egress_minutes, arrival=arrival)


# --------------------------------------------------------------------------
# Conversão Journey -> RouteOption
# --------------------------------------------------------------------------


def format_time(minutes: int) -> str:
    return f"{(minutes // 60) % 24:02d}:{minutes % 60:02d}"


def _leg_path(network: Network, trip: Trip, board: int, alight: int) -> list[Coordinates]:
    path = []
    for stop_id in trip.stop_ids[board : alight + 1]:
        stop = network.stops[stop_id]
        path.append(Coordinates(stop.lat, stop.lon))
    return path


def _merge_walks(legs: list[RouteLeg]) -> list[RouteLeg]:
    """Junta troços a pé consecutivos (ex: transbordo + caminho até ao destino)."""
    merged: list[RouteLeg] = []
    for leg in legs:
        if merged and leg.mode == "WALK" and merged[-1].mode == "WALK":
            prev = merged[-1]
            prev.to_stop = leg.to_stop
            prev.arrival_time = leg.arrival_time
            prev.path = prev.path + leg.path[1:]
            prev.distance_km += leg.distance_km
        else:
            merged.append(leg)
    return merged


def journey_to_option(
    router: Router, journey: Journey, origin: Coordinates, destination: Coordinates, option_id: str
) -> RouteOption:
    network = router.network
    stops = network.stops
    legs: list[RouteLeg] = []

    first_ride = next(s[1] for s in journey.steps if s[0] == "ride")
    first_stop = stops[first_ride.trip.stop_ids[first_ride.board]]
    board_time = first_ride.trip.departures[first_ride.board]
    start = board_time - journey.access_minutes

    if journey.access_minutes:
        legs.append(
            RouteLeg(
                mode="WALK", from_stop="Origem", to_stop=first_stop.name,
                departure_time=format_time(start), arrival_time=format_time(board_time),
                path=[origin, Coordinates(first_stop.lat, first_stop.lon)],
                distance_km=haversine_km(origin.lat, origin.lng, first_stop.lat, first_stop.lon),
            )
        )

    clock = board_time
    last_stop: NetStop = first_stop
    rides = 0
    for step in journey.steps:
        if step[0] == "walk":
            _, from_id, to_id, minutes = step
            a, b = stops[from_id], stops[to_id]
            legs.append(
                RouteLeg(
                    mode="WALK", from_stop=a.name, to_stop=b.name,
                    departure_time=format_time(clock), arrival_time=format_time(clock + minutes),
                    path=[Coordinates(a.lat, a.lon), Coordinates(b.lat, b.lon)],
                    distance_km=haversine_km(a.lat, a.lon, b.lat, b.lon),
                )
            )
            clock += minutes
            last_stop = b
        else:
            ride: Ride = step[1]
            trip = ride.trip
            a, b = stops[trip.stop_ids[ride.board]], stops[trip.stop_ids[ride.alight]]
            depart, arrive = trip.departures[ride.board], trip.arrivals[ride.alight]
            legs.append(
                RouteLeg(
                    mode=MODE_BY_KIND[trip.kind], line=trip.line, operator=trip.operator,
                    from_stop=a.name, to_stop=b.name,
                    departure_time=format_time(depart), arrival_time=format_time(arrive),
                    path=_leg_path(network, trip, ride.board, ride.alight),
                    distance_km=haversine_km(a.lat, a.lon, b.lat, b.lon),
                )
            )
            clock, last_stop = arrive, b
            rides += 1

    if journey.egress_minutes:
        legs.append(
            RouteLeg(
                mode="WALK", from_stop=last_stop.name, to_stop="Destino",
                departure_time=format_time(clock), arrival_time=format_time(clock + journey.egress_minutes),
                path=[Coordinates(last_stop.lat, last_stop.lon), destination],
                distance_km=haversine_km(last_stop.lat, last_stop.lon, destination.lat, destination.lng),
            )
        )

    legs = _merge_walks(legs)
    return RouteOption(
        id=option_id,
        price_euros=estimate_price(legs),
        duration_minutes=journey.arrival - start,
        arrival_time=format_time(journey.arrival),
        transfers=max(rides - 1, 0),
        legs=legs,
    )


def walking_option(origin: Coordinates, destination: Coordinates, depart: int) -> RouteOption | None:
    meters = haversine_km(origin.lat, origin.lng, destination.lat, destination.lng) * 1000
    if meters > WALK_ONLY_MAX_M:
        return None
    minutes = walk_minutes(meters)
    leg = RouteLeg(
        mode="WALK", from_stop="Origem", to_stop="Destino",
        departure_time=format_time(depart), arrival_time=format_time(depart + minutes),
        path=[origin, destination], distance_km=meters / 1000,
    )
    return RouteOption(
        id="walk", price_euros=0.0, duration_minutes=minutes,
        arrival_time=format_time(depart + minutes), transfers=0, legs=[leg],
    )


# --------------------------------------------------------------------------
# Ponto de entrada
# --------------------------------------------------------------------------


@lru_cache(maxsize=4)
def get_router(on_date: date) -> Router:
    return Router(build_network(on_date))


def parse_departure(departure_time: str, now: datetime | None = None) -> tuple[date, int]:
    """"now", "HH:MM" (hoje) ou ISO "YYYY-MM-DDTHH:MM" -> (dia, minutos desde a meia-noite)."""
    now = now or datetime.now()
    text = (departure_time or "now").strip()
    if text.lower() == "now":
        return now.date(), now.hour * 60 + now.minute
    if "T" in text or " " in text:
        parsed = datetime.fromisoformat(text.replace("Z", ""))
        return parsed.date(), parsed.hour * 60 + parsed.minute
    hours, minutes = text.split(":")[:2]
    return now.date(), int(hours) * 60 + int(minutes)


def _kind_subsets() -> list[frozenset[str]]:
    subsets = []
    for size in range(len(ALL_KINDS), 0, -1):
        subsets += [frozenset(c) for c in itertools.combinations(ALL_KINDS, size)]
    return subsets


def _core(option: RouteOption) -> tuple:
    """O que distingue uma opção de outra para o utilizador: as viagens de
    longa distância (comboio/interurbano) ou, se só houver urbano, as linhas
    usadas — duas opções que só diferem em apanhar outro urbano até ao mesmo
    comboio contam como a mesma."""
    rides = [l for l in option.legs if l.mode != "WALK"]
    long_distance = [l for l in rides if l.operator != URBAN_OPERATOR]
    chosen = long_distance or rides
    return tuple((l.mode, l.line, l.departure_time, l.from_stop) for l in chosen)


def _drop_dominated(candidates: list[RouteOption]) -> list[RouteOption]:
    """Tira as opções piores noutro em tudo (preço, duração, chegada e transbordos), ex: 2 autocarros
    a 3,70 € que demoram mais do que ir a pé. Em empate total fica só a primeira."""
    keys = [(o.price_euros, o.duration_minutes, _arrival_minutes(o), o.transfers) for o in candidates]

    def dominated(i: int) -> bool:
        return any(
            all(a <= b for a, b in zip(k, keys[i])) and (k != keys[i] or j < i)
            for j, k in enumerate(keys) if j != i
        )

    return [o for i, o in enumerate(candidates) if not dominated(i)]


def _pick_options(candidates: list[RouteOption]) -> list[RouteOption]:
    """Mais rápida, mais barata e chegada mais cedo, sem repetir o mesmo
    percurso; se houver menos de MAX_OPTIONS distintas, completa com menos
    transbordos e as restantes."""
    criteria = [
        lambda o: (o.duration_minutes, o.price_euros, _arrival_minutes(o)),
        lambda o: (o.price_euros, o.duration_minutes, _arrival_minutes(o)),
        lambda o: (_arrival_minutes(o), o.duration_minutes, o.price_euros),
        lambda o: (o.transfers, o.duration_minutes, o.price_euros),
        lambda o: (_arrival_minutes(o), o.price_euros),
    ]
    candidates = _drop_dominated(candidates)
    chosen: list[RouteOption] = []
    cores: set[tuple] = set()
    for key in criteria:
        for option in sorted(candidates, key=key):
            if _core(option) not in cores:
                chosen.append(option)
                cores.add(_core(option))
                break
        if len(chosen) == MAX_OPTIONS:
            break
    return chosen


def _arrival_minutes(option: RouteOption) -> int:
    # `arrival_time` é "HH:MM" (sem dia) — para ordenar usa-se início + duração
    first = option.legs[0].departure_time
    start = int(first[:2]) * 60 + int(first[3:])
    return start + option.duration_minutes


def find_routes(
    origin: Coordinates,
    destination: Coordinates,
    departure_time: str = "now",
    on_date: date | None = None,
    router: Router | None = None,
) -> list[RouteOption]:
    """Dado (origem, destino, hora), devolve até 3 opções de rota com preço
    estimado: mais rápida, mais barata e de chegada mais cedo. Lista vazia se
    não houver ligação (ex: origem a mais de 1,2 km de qualquer paragem)."""
    day, depart = parse_departure(departure_time)
    router = router or get_router(on_date or day)

    access = router.nearby_stops(origin)
    egress = router.nearby_stops(destination)

    candidates: list[RouteOption] = []
    next_day: set[str] = set()  # ids das opções que só saem no dia seguinte
    seen: set[tuple] = set()
    walk = walking_option(origin, destination, depart)
    if walk:
        candidates.append(walk)

    if access and egress:
        for kinds in _kind_subsets():
            for journey in router.search_range(access, egress, depart, kinds):
                signature = journey.signature()
                if signature in seen or not signature:
                    continue
                seen.add(signature)
                option = journey_to_option(router, journey, origin, destination, f"opt-{len(seen)}")
                if option.duration_minutes <= MAX_JOURNEY_MIN:
                    candidates.append(option)
                    if journey.start() >= 1440:
                        next_day.add(option.id)

    # A rede inclui os horários do dia seguinte (para viagens depois da meia-noite), mas as horas são "HH:MM"
    # sem dia: "partir às 11:00" mostraria as saídas das 08:00 de amanhã. Só ficam se não houver nada hoje.
    same_day = [o for o in candidates if o.id not in next_day]
    chosen = _pick_options(same_day or candidates) if candidates else []
    for n, option in enumerate(chosen, start=1):
        option.id = f"opt-{n}"
    return chosen
