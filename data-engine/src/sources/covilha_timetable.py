"""Converte os horários extraídos dos PDFs da Covilhã Mobilidade em viagens
(`network.Trip`) que o motor de rotas consegue usar.

Cada PDF dá, por linha e sentido, uma tabela paragem x viagem só com os
"pontos de controlo" oficiais. Para transformar isso em viagens completas:

1. Cada paragem da tabela é associada a uma paragem física da API
   (`covilha_api.load_route_details`) por nome — percorrendo a sequência da
   linha por ordem, o que distingue o lado de ida do de volta quando o nome é
   igual (ex: "Hospital" aparece nos dois sentidos).
2. Cada coluna da tabela é uma viagem; as horas lidas dão os pontos
   cronometrados dessa viagem.
3. As paragens físicas entre dois pontos cronometrados (sem hora própria no
   PDF) recebem uma hora interpolada proporcionalmente à distância. É uma
   aproximação — o PDF não diz a que horas o autocarro lá passa.
4. Só circulam as colunas cujo cabeçalho (A/E/FE + U/S/DF) corresponde ao dia
   pedido — ver `calendar_pt.column_runs_on`.
"""

from __future__ import annotations

import difflib
import unicodedata
from datetime import date

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from calendar_pt import column_runs_on
from network import URBAN_BUS, NetStop, Network, Trip, haversine_km
from sources import covilha_api
from sources.covilha_pdf_schedules import LineSchedule, load_all_schedules

OPERATOR = "Covilhã Mobilidade"
MIN_NAME_SIMILARITY = 0.78
DAY_MINUTES = 1440


def _norm(text: str) -> str:
    decomposed = unicodedata.normalize("NFD", text.lower())
    return "".join(c for c in decomposed if c.isalnum())


def _parse_time(text: str | None) -> int | None:
    if not text:
        return None
    try:
        hours, minutes = text.split(":")[:2]
        return int(hours) * 60 + int(minutes)
    except ValueError:
        return None


def match_schedule_rows(schedule: LineSchedule, route_stops: list[dict], start: int = 0) -> tuple[list[int | None], int]:
    """Para cada linha da tabela, o índice da paragem correspondente na
    sequência da linha (ou None). `start` permite continuar de onde o sentido
    anterior acabou (a sequência da API é o circuito completo, ida + volta).
    Devolve (índices, posição final)."""
    names = [_norm(s["stage"]["name"]) for s in route_stops]
    matches: list[int | None] = []
    pos = start
    for row_name in schedule.stops:
        target = _norm(row_name)
        best_idx, best_score = None, 0.0
        # primeiro à frente da posição atual, depois em toda a linha
        for candidates in (range(pos, len(names)), range(0, pos)):
            for idx in candidates:
                score = 1.0 if names[idx] == target else difflib.SequenceMatcher(None, names[idx], target).ratio()
                if score > best_score:
                    best_idx, best_score = idx, score
                    if score == 1.0:
                        break
            if best_score >= MIN_NAME_SIMILARITY:
                break
        if best_idx is not None and best_score >= MIN_NAME_SIMILARITY:
            matches.append(best_idx)
            pos = best_idx + 1
        else:
            matches.append(None)
    return matches, pos


def _monotonic(points: list[tuple[int, int]]) -> list[tuple[int, int]]:
    """Garante índices e horas crescentes (descarta leituras de OCR fora de
    ordem) e trata a passagem da meia-noite nas linhas noturnas."""
    result: list[tuple[int, int]] = []
    day_offset = 0
    for idx, minutes in points:
        minutes += day_offset
        if result and minutes < result[-1][1]:
            if result[-1][1] - minutes > 12 * 60:  # 23:50 -> 00:10
                day_offset += DAY_MINUTES
                minutes += DAY_MINUTES
            else:
                continue
        if result and idx <= result[-1][0]:
            continue
        result.append((idx, minutes))
    return result


MAX_BUS_SPEED_KMH = 60.0
MAX_DISTANCE_SAME_MINUTE_KM = 0.5


def _plausible(points: list[tuple[int, int]], route_stops: list[dict]) -> list[tuple[int, int]]:
    """Descarta pontos cronometrados fisicamente impossíveis (paragem mal
    associada ou hora mal lida pelo OCR): velocidade > 60 km/h desde o ponto
    anterior, ou centenas de metros percorridos no mesmo minuto."""
    coords = [(s["stage"]["position"]["lat"], s["stage"]["position"]["lon"]) for s in route_stops]
    along = [0.0]  # distância acumulada ao longo da linha (os circuitos voltam ao mesmo sítio)
    for a, b in zip(coords, coords[1:]):
        along.append(along[-1] + haversine_km(*a, *b))
    kept: list[tuple[int, int]] = []
    for idx, minutes in points:
        if kept:
            km = along[idx] - along[kept[-1][0]]
            dt = minutes - kept[-1][1]
            if (dt <= 0 and km > MAX_DISTANCE_SAME_MINUTE_KM) or (dt > 0 and km / dt * 60 > MAX_BUS_SPEED_KMH):
                continue
        kept.append((idx, minutes))
    return kept


def _interpolate(points: list[tuple[int, int]], route_stops: list[dict], timed_indices: set[int]) -> list[tuple[int, int]]:
    """Acrescenta as paragens intermédias sem hora própria no PDF, com hora
    proporcional à distância entre os dois pontos cronometrados vizinhos."""
    coords = [(s["stage"]["position"]["lat"], s["stage"]["position"]["lon"]) for s in route_stops]
    full: list[tuple[int, int]] = []
    for (i0, t0), (i1, t1) in zip(points, points[1:]):
        full.append((i0, t0))
        between = [k for k in range(i0 + 1, i1) if k not in timed_indices]
        if not between:
            continue
        cumulative = [0.0]
        for k in range(i0, i1):
            cumulative.append(cumulative[-1] + haversine_km(*coords[k], *coords[k + 1]))
        total = cumulative[-1] or 1.0
        for k in between:
            full.append((k, round(t0 + (t1 - t0) * cumulative[k - i0] / total)))
    full.append(points[-1])
    return full


def build_line_trips(
    line: str, schedules: list[LineSchedule], route_stops: list[dict], on_date: date
) -> list[tuple[list[int], list[int]]]:
    """Viagens de uma linha nesse dia: lista de (índices de paragem na linha, horas)."""
    trips: list[tuple[list[int], list[int]]] = []
    # A sequência da API é o circuito completo (ida + volta). Se só o sentido
    # "Volta" foi lido do PDF, começa a procurar a meio do circuito.
    pos = len(route_stops) // 2 - 3 if schedules and schedules[0].direction.lower() == "volta" else 0
    for schedule in schedules:
        row_matches, pos = match_schedule_rows(schedule, route_stops, start=max(pos, 0))
        timed_indices = {m for m in row_matches if m is not None}
        for col, header in enumerate(schedule.day_type_headers):
            if not column_runs_on(header, on_date):
                continue
            raw = []
            for row, match in enumerate(row_matches):
                if match is None or col >= len(schedule.times[row]):
                    continue
                minutes = _parse_time(schedule.times[row][col])
                if minutes is not None:
                    raw.append((match, minutes))
            points = _plausible(_monotonic(raw), route_stops)
            if len(points) < 2:
                continue
            full = _interpolate(points, route_stops, timed_indices)
            trips.append(([i for i, _ in full], [t for _, t in full]))
    return trips


def add_urban_trips(network: Network, on_date: date, shift: int = 0) -> None:
    schedules = load_all_schedules()
    details = covilha_api.load_route_details()
    for line, line_schedules in schedules.items():
        detail = details.get(line)
        if not detail or not line_schedules:
            continue
        route_stops = detail["stops"]
        for stop in route_stops:
            stage = stop["stage"]
            network.add_stop(
                NetStop(f"cov:{stage['id']}", stage["name"].title(), stage["position"]["lat"], stage["position"]["lon"])
            )
        for n, (indices, times) in enumerate(build_line_trips(line, line_schedules, route_stops, on_date)):
            network.trips.append(
                Trip(
                    id=f"cov:{line}:{on_date.isoformat()}:{n}",
                    kind=URBAN_BUS,
                    line=line,
                    operator=OPERATOR,
                    stop_ids=[f"cov:{route_stops[i]['stage']['id']}" for i in indices],
                    arrivals=[t + shift for t in times],
                    departures=[t + shift for t in times],
                )
            )
