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
    """Normaliza nomes, corrigindo ruído OCR e texto dos cabeçalhos."""
    text = text.strip()

    # Remove informação dos dias de funcionamento acrescentada ao nome.
    text = __import__("re").sub(
        r"\s+(?:A|E|FE)-(?:U|S|DF)\b.*$",
        "",
        text,
        flags=__import__("re").IGNORECASE,
    )

    # Corrige o OCR que confunde II com ll.
    text = __import__("re").sub(
        r"\s+ll$", " II", text, flags=__import__("re").IGNORECASE
    )

    # Remove sequências numéricas residuais no fim do nome.
    text = __import__("re").sub(r"(?:\s+\d{3,})+$", "", text)

    # Remove números de referência reconhecidos pelo OCR no final.
    text = __import__("re").sub(
        r"\s+\d+(?:[ºª]|\.\d+|/\d+)?\.?$",
        "",
        text,
    )

    # Remove pontuação residual no final.
    text = __import__("re").sub(r"[\s\-ºª.,;:]+$", "", text)

    decomposed = unicodedata.normalize("NFD", text.lower())
    return "".join(c for c in decomposed if c.isalnum())


def _is_schedule_note(text: str) -> bool:
    """Identifica notas de calendário que foram extraídas como paragens."""
    import re
    return bool(re.match(r"^\s*(?:E-U|FE-U)\b", text, flags=re.IGNORECASE))


def _parse_time(text: str | None) -> int | None:
    if not text:
        return None
    try:
        hours, minutes = text.split(":")[:2]
        return int(hours) * 60 + int(minutes)
    except ValueError:
        return None


def match_schedule_rows(
    schedule: LineSchedule,
    route_stops: list[dict],
    start: int = 0,
    allow_wrap: bool = True,
) -> tuple[list[int | None], int]:
    """Associa as linhas do horário às paragens da sequência da linha."""
    names = [_norm(s["stage"]["name"]) for s in route_stops]
    matches: list[int | None] = []
    pos = start

    for row_name in schedule.stops:
        if _is_schedule_note(row_name):
            matches.append(None)
            continue

        target = _norm(row_name)
        if not target:
            matches.append(None)
            continue

        candidate_indices = list(range(pos, len(names)))
        if allow_wrap:
            candidate_indices.extend(range(0, pos))

        best_idx = None
        best_score = 0.0

        # Procurar pela ordem da rota: igualdade ou inclusao.
        for idx in candidate_indices:
            candidate = names[idx]

            if candidate == target:
                best_idx = idx
                best_score = 1.0
                break

        # Se nao existir correspondencia direta, usar semelhanca.
        if best_idx is None:
            for idx in candidate_indices:
                candidate = names[idx]

                # Evitar confundir nomes que apenas contem o outro.
                if target in candidate or candidate in target:
                    continue

                score = difflib.SequenceMatcher(
                    None, candidate, target
                ).ratio()

                if score > best_score:
                    best_idx = idx
                    best_score = score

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


def _plausible(
    points: list[tuple[int, int]],
    route_stops: list[dict]
) -> list[tuple[int, int]]:
    """Descarta pontos cronometrados fisicamente impossíveis."""
    coords = [
        (
            s["stage"]["position"]["lat"],
            s["stage"]["position"]["lon"]
        )
        for s in route_stops
    ]

    kept: list[tuple[int, int]] = []

    for idx, minutes in points:
        if kept:
            prev_idx, prev_minutes = kept[-1]

            # Distância direta entre as duas paragens.
            km = haversine_km(
                *coords[prev_idx],
                *coords[idx]
            )
            dt = minutes - prev_minutes

            if (
                (dt <= 0 and km > MAX_DISTANCE_SAME_MINUTE_KM)
                or
                (dt > 0 and km / dt * 60 > MAX_BUS_SPEED_KMH)
            ):
                continue

        kept.append((idx, minutes))

    return kept
def _interpolate(
    points: list[tuple[int, int]],
    route_stops: list[dict],
    timed_indices: set[int],
) -> list[tuple[int, int]]:
    """Interpola paragens respeitando o limite de velocidade e os horarios originais."""
    coords = [
        (
            s["stage"]["position"]["lat"],
            s["stage"]["position"]["lon"],
        )
        for s in route_stops
    ]

    def minimum_minutes(distance: float) -> int:
        """Minutos inteiros necessarios para percorrer uma distancia a 60 km/h."""
        if distance <= 0:
            return 0
        whole = int(distance)
        return whole if distance == whole else whole + 1

    full: list[tuple[int, int]] = []

    for (i0, t0), (i1, t1) in zip(points, points[1:]):
        full.append((i0, t0))

        if i1 <= i0 or i1 >= len(coords) or i0 >= len(coords):
            continue

        between = [
            k for k in range(i0 + 1, i1)
            if k not in timed_indices
        ]
        if not between or t1 <= t0:
            continue

        cumulative = [0.0]
        for k in range(i0, i1):
            distance = haversine_km(*coords[k], *coords[k + 1])
            cumulative.append(cumulative[-1] + distance)

        path_distance = cumulative[-1]
        direct_distance = haversine_km(*coords[i0], *coords[i1])
        elapsed = t1 - t0

        if (
            path_distance <= 0
            or path_distance > max(direct_distance * 3, direct_distance + 1.5)
            or path_distance / elapsed * 60 > MAX_BUS_SPEED_KMH
        ):
            continue

        previous_idx = i0
        previous_time = t0

        for k in between:
            distance_from_previous = (
                cumulative[k - i0] - cumulative[previous_idx - i0]
            )
            distance_to_end = path_distance - cumulative[k - i0]

            min_before = minimum_minutes(distance_from_previous)
            min_after = minimum_minutes(distance_to_end)

            proportional_time = round(
                t0 + elapsed * cumulative[k - i0] / path_distance
            )

            candidate = max(
                proportional_time,
                previous_time + min_before,
            )

            # So inclui a paragem se os dois segmentos forem plausiveis.
            if candidate <= t1 - min_after:
                full.append((k, candidate))
                previous_idx = k
                previous_time = candidate

    full.append(points[-1])
    return full


def _schedule_start(
    schedule: LineSchedule,
    route_stops: list[dict],
) -> int:
    """Encontra a primeira ocorrencia da primeira paragem do horario."""
    names = [_norm(s["stage"]["name"]) for s in route_stops]

    for row_name in schedule.stops:
        if _is_schedule_note(row_name):
            continue

        target = _norm(row_name)
        if not target:
            continue

        for idx, name in enumerate(names):
            if name == target:
                return idx

        best_idx = 0
        best_score = 0.0

        for idx, name in enumerate(names):
            score = difflib.SequenceMatcher(
                None, name, target
            ).ratio()

            if score > best_score:
                best_idx = idx
                best_score = score

        if best_score >= MIN_NAME_SIMILARITY:
            return best_idx

    return 0


def build_line_trips(
    line: str,
    schedules: list[LineSchedule],
    route_stops: list[dict],
    on_date: date,
) -> list[tuple[list[int], list[int]]]:
    """Constroi viagens completas a partir dos horarios da linha."""
    if not route_stops:
        return []

    trips: list[tuple[list[int], list[int]]] = []
    working_route = route_stops * 6

    for schedule in schedules:
        start = _schedule_start(schedule, route_stops)

        row_matches, _ = match_schedule_rows(
            schedule,
            working_route,
            start=start,
            allow_wrap=False,
        )

        for col_idx, header in enumerate(schedule.day_type_headers):
            if not column_runs_on(header, on_date):
                continue

            raw: list[tuple[int, int]] = []

            for row_idx, route_idx in enumerate(row_matches):
                if route_idx is None or row_idx >= len(schedule.times):
                    continue

                row_times = schedule.times[row_idx]
                if col_idx >= len(row_times):
                    continue

                minutes = _parse_time(row_times[col_idx])
                if minutes is not None:
                    raw.append((route_idx, minutes))

            points = _plausible(
                _monotonic(raw),
                working_route,
            )

            if len(points) < 2:
                continue

            timed_indices = {idx for idx, _ in points}
            full_points = _interpolate(
                points,
                working_route,
                timed_indices,
            )

            if len(full_points) >= 2:
                trips.append((
                    [idx for idx, _ in full_points],
                    [minutes for _, minutes in full_points],
                ))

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
                    stop_ids=[
                        f"cov:{route_stops[i % len(route_stops)]['stage']['id']}"
                        for i in indices
                    ],
                    arrivals=[t + shift for t in times],
                    departures=[t + shift for t in times],
                )
            )
