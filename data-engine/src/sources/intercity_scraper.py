"""Autocarros interurbanos que chegam à Covilhã: Rede Expressos.

Os horários vêm de `data/horarios/rede_expressos_covilha.json` (gerado por
`export_horarios.py` a partir do Excel recolhido no site da Rede Expressos):
viagens diretas origem -> Covilhã, por tipo de dia (segunda a quinta, sexta,
sábado, domingo). `dias_uteis` são os dados de uma terça-feira, assumidos para
segunda a quinta. Feriados não estão tratados (usam o tipo de dia da semana).

Origens sem autocarro direto (só com ligação) não têm horas por viagem, só um
resumo — ver `describe_connection_only_origin`.

Coordenadas das origens (`rede_expressos_paragens.json`): centro da localidade
(OpenStreetMap), aproximadas; Sete Rios, Campanhã e Aeroporto do Porto à mão.
FlixBus não está incluído.
"""

from __future__ import annotations

import json
from dataclasses import dataclass
from datetime import date
from pathlib import Path

from network import INTERCITY_BUS, NetStop, Network, Trip, parse_hhmm

HORARIOS_DIR = Path(__file__).resolve().parent.parent.parent / "data" / "horarios"
SCHEDULE_PATH = HORARIOS_DIR / "rede_expressos_covilha.json"
STOPS_PATH = HORARIOS_DIR / "rede_expressos_paragens.json"

OPERATOR = "Rede Expressos"
COVILHA_STOP = ("Covilhã (Terminal Rodoviário)", 40.27383, -7.49839)
DAY_TYPE_BY_WEEKDAY = ["dias_uteis", "dias_uteis", "dias_uteis", "dias_uteis", "sexta", "sabado", "domingo"]


@dataclass
class IntercityDeparture:
    operator: str
    origin: str  # nome da origem, como no JSON
    destination: str
    departure_time: str  # "HH:MM"
    arrival_time: str  # "HH:MM" (depois da meia-noite = dia seguinte)
    duration_minutes: int


def day_type(on_date: date) -> str:
    return DAY_TYPE_BY_WEEKDAY[on_date.weekday()]


def _load() -> dict:
    return json.loads(SCHEDULE_PATH.read_text(encoding="utf-8"))


def load_stops() -> dict[str, dict]:
    return json.loads(STOPS_PATH.read_text(encoding="utf-8"))


def load_intercity_routes(on_date: date | None = None) -> list[IntercityDeparture]:
    """Viagens diretas para a Covilhã que circulam em `on_date` (hoje, por omissão)."""
    wanted = day_type(on_date or date.today())
    result = []
    for origin, trips in _load()["viagens_diretas_por_origem"].items():
        for t in trips:
            if wanted not in t["dias"]:
                continue
            dep, arr = parse_hhmm(t["partida"]), parse_hhmm(t["chegada"])
            if arr < dep:  # chegada depois da meia-noite
                arr += 1440
            result.append(IntercityDeparture(OPERATOR, origin, "Covilhã", t["partida"], t["chegada"], arr - dep))
    result.sort(key=lambda d: d.departure_time)
    return result


def describe_connection_only_origin(origin: str) -> str | None:
    """Mensagem para origens sem autocarro direto (só há resumo de terça-feira,
    não horas exatas). None se a origem não existir nos dados."""
    for item in _load()["so_com_ligacao"]:
        if item["origem"] == origin:
            n = item["viagens_dias_uteis"]
            return (
                f"Sem horário exato: {n} viagem(ns) em dias úteis entre {item['primeira_partida']} e "
                f"{item['ultima_partida']}, com {item['ligacoes_por_viagem']} ligação(ões). "
                "Confirmar na Rede Expressos."
            )
    return None


def add_intercity_trips(network: Network, on_date: date, shift: int = 0) -> None:
    """Acrescenta à rede as viagens diretas Rede Expressos de `on_date`."""
    stops = load_stops()
    name, lat, lon = COVILHA_STOP
    network.add_stop(NetStop("ic:covilha", name, lat, lon))
    for n, dep in enumerate(load_intercity_routes(on_date)):
        if dep.origin not in stops:
            continue
        origin_id = f"ic:{dep.origin}"
        network.add_stop(NetStop(origin_id, f"{dep.origin} (Rede Expressos)", stops[dep.origin]["lat"], stops[dep.origin]["lon"]))
        start = parse_hhmm(dep.departure_time) + shift
        network.trips.append(
            Trip(
                id=f"ic:{n}:{on_date.isoformat()}",
                kind=INTERCITY_BUS,
                line=OPERATOR,
                operator=OPERATOR,
                stop_ids=[origin_id, "ic:covilha"],
                arrivals=[start, start + dep.duration_minutes],
                departures=[start, start + dep.duration_minutes],
            )
        )
