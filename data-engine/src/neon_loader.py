"""Carregamento da rede de transportes diretamente do Neon PostgreSQL."""

from __future__ import annotations

import os
from collections import defaultdict
from datetime import date, timedelta
from pathlib import Path

import psycopg
from dotenv import load_dotenv


ROOT = Path(__file__).resolve().parents[2]


def _database_url() -> str:
    load_dotenv(ROOT / "backend" / ".env")
    url = os.getenv("DATABASE_URL")
    if not url:
        raise RuntimeError("DATABASE_URL nao encontrada.")
    return url


def _minutes_to_time(value: int | None) -> str | None:
    if value is None:
        return None
    return f"{value // 60:02d}:{value % 60:02d}"


def _load_urban_data(cur):
    """Reconstrói os horários urbanos e as sequências de paragens."""

    from sources.covilha_pdf_schedules import LineSchedule

    cur.execute("""
        SELECT r.id, r.short_name
        FROM routes r
        WHERE r.source = 'covilha'
          AND r.is_active IS NOT FALSE
        ORDER BY r.short_name
    """)
    routes = cur.fetchall()

    schedules_by_line = defaultdict(list)
    route_stops_by_line = {}

    for route_id, line in routes:
        cur.execute("""
            SELECT s.source_stop_id, s.name,
                   s.latitude, s.longitude
            FROM route_stops rs
            JOIN stops s ON s.id = rs.stop_id
            WHERE rs.route_id = %s
            ORDER BY rs.stop_sequence
        """, (route_id,))

        route_stops_by_line[line] = [
            {
                "stage": {
                    "id": source_stop_id,
                    "name": name,
                    "position": {"lat": lat, "lon": lon},
                }
            }
            for source_stop_id, name, lat, lon in cur.fetchall()
            if lat is not None and lon is not None
        ]

        cur.execute("""
            SELECT id, direction, source_type
            FROM urban_schedules
            WHERE route_id = %s
            ORDER BY id
        """, (route_id,))
        schedules = cur.fetchall()

        for schedule_id, direction, source_type in schedules:
            cur.execute("""
                SELECT id, column_index, day_type_header
                FROM urban_schedule_columns
                WHERE schedule_id = %s
                ORDER BY column_index
            """, (schedule_id,))
            columns = cur.fetchall()

            cur.execute("""
                SELECT id, stop_sequence, stop_name
                FROM urban_schedule_stops
                WHERE schedule_id = %s
                ORDER BY stop_sequence
            """, (schedule_id,))
            stops = cur.fetchall()

            column_positions = {
                column_id: index
                for index, (column_id, _, _) in enumerate(columns)
            }

            times = [
                [None] * len(columns)
                for _ in stops
            ]

            cur.execute("""
                SELECT ust.stop_sequence,
                       usc.id,
                       ustt.time_minutes
                FROM urban_schedule_times ustt
                JOIN urban_schedule_stops ust
                  ON ust.id = ustt.schedule_stop_id
                JOIN urban_schedule_columns usc
                  ON usc.id = ustt.schedule_column_id
                WHERE ust.schedule_id = %s
                ORDER BY ust.stop_sequence, usc.column_index
            """, (schedule_id,))

            for stop_sequence, column_id, minutes in cur.fetchall():
                if stop_sequence < len(times):
                    column_index = column_positions.get(column_id)
                    if column_index is not None:
                        times[stop_sequence][column_index] = (
                            _minutes_to_time(minutes)
                        )

            schedules_by_line[line].append(
                LineSchedule(
                    line_id=f"{line}:{schedule_id}",
                    line_name_short=line,
                    direction=direction or "",
                    day_type_headers=[
                        header for _, _, header in columns
                    ],
                    stops=[
                        name for _, _, name in stops
                    ],
                    times=times,
                    source=source_type or "texto",
                )
            )

    return schedules_by_line, route_stops_by_line


def _load_cp_trips(cur, network, on_date: date, shift: int) -> None:
    """Carrega comboios ativos na data, incluindo exceções do calendário."""

    from network import TRAIN, NetStop, Trip

    weekday_columns = (
        "monday", "tuesday", "wednesday", "thursday",
        "friday", "saturday", "sunday",
    )
    weekday = weekday_columns[on_date.weekday()]

    cur.execute(f"""
        SELECT id
        FROM services
        WHERE source = 'cp'
          AND start_date <= %s
          AND end_date >= %s
          AND {weekday} = TRUE
    """, (on_date, on_date))

    active_services = {row[0] for row in cur.fetchall()}

    cur.execute("""
        SELECT se.service_id, se.exception_type
        FROM service_exceptions se
        JOIN services s ON s.id = se.service_id
        WHERE s.source = 'cp'
          AND se.exception_date = %s
    """, (on_date,))

    for service_id, exception_type in cur.fetchall():
        if exception_type == 1:
            active_services.add(service_id)
        elif exception_type == 2:
            active_services.discard(service_id)

    if not active_services:
        return

    cur.execute("""
        SELECT
            t.source_trip_id,
            r.short_name,
            o.name,
            st.source_stop_id,
            st.name,
            st.latitude,
            st.longitude,
            stt.stop_sequence,
            stt.arrival_minutes,
            stt.departure_minutes
        FROM trips t
        JOIN routes r ON r.id = t.route_id
        JOIN operators o ON o.id = r.operator_id
        JOIN stop_times stt ON stt.trip_id = t.id
        JOIN stops st ON st.id = stt.stop_id
        WHERE t.source = 'cp'
          AND t.service_id = ANY(%s)
          AND EXISTS (
              SELECT 1
              FROM stop_times cov_time
              JOIN stops cov_stop ON cov_stop.id = cov_time.stop_id
              WHERE cov_time.trip_id = t.id
                AND cov_stop.source = 'cp'
                AND cov_stop.name ILIKE '%%Covilh%%'
          )
        ORDER BY t.source_trip_id, stt.stop_sequence
    """, (list(active_services),))

    grouped = defaultdict(list)

    for row in cur.fetchall():
        grouped[row[0]].append(row)

    for trip_id, rows in grouped.items():
        stop_ids = []

        arrivals = []
        departures = []

        for row in rows:
            (
                _, _, _, source_stop_id, name, lat, lon,
                _, arrival, departure,
            ) = row

            stop_id = f"cp:{source_stop_id}"
            stop_ids.append(stop_id)

            if lat is not None and lon is not None:
                network.add_stop(
                    NetStop(stop_id, name, float(lat), float(lon))
                )

            arrivals.append((arrival or 0) + shift)
            departures.append((departure or arrival or 0) + shift)

        first = rows[0]

        network.trips.append(
            Trip(
                id=f"cp:{trip_id}:{on_date.isoformat()}",
                kind=TRAIN,
                line=str(first[1] or "CP"),
                operator=first[2] or "CP",
                stop_ids=stop_ids,
                arrivals=arrivals,
                departures=departures,
            )
        )


def _load_intercity_trips(cur, network, on_date: date, shift: int) -> None:
    """Carrega apenas partidas interurbanas com horários exatos."""

    from network import INTERCITY_BUS, NetStop, Trip

    cur.execute("""
        SELECT
            d.id,
            d.source_departure_id,
            d.departure_minutes,
            d.duration_minutes,
            d.operator_id,
            o.name,
            origin.id,
            origin.name,
            origin.latitude,
            origin.longitude,
            destination.id,
            destination.name,
            destination.latitude,
            destination.longitude
        FROM intercity_departures d
        JOIN operators o ON o.id = d.operator_id
        JOIN stops origin ON origin.id = d.origin_stop_id
        JOIN stops destination ON destination.id = d.destination_stop_id
        WHERE d.approximate = FALSE
          AND d.departure_minutes IS NOT NULL
        ORDER BY d.id
    """)

    for row in cur.fetchall():
        (
            departure_id, source_id, departure, duration,
            _, operator, origin_id, origin_name, origin_lat, origin_lon,
            destination_id, destination_name, destination_lat, destination_lon,
        ) = row

        origin_net_id = f"icstop:{origin_id}"
        destination_net_id = f"icstop:{destination_id}"

        network.add_stop(
            NetStop(
                origin_net_id, origin_name,
                float(origin_lat), float(origin_lon),
            )
        )
        network.add_stop(
            NetStop(
                destination_net_id, destination_name,
                float(destination_lat), float(destination_lon),
            )
        )

        start = departure + shift
        end = start + duration

        network.trips.append(
            Trip(
                id=f"ic:{source_id}:{on_date.isoformat()}",
                kind=INTERCITY_BUS,
                line=operator,
                operator=operator,
                stop_ids=[origin_net_id, destination_net_id],
                arrivals=[start, end],
                departures=[start, end],
            )
        )


def build_network_from_neon(
    on_date: date | None = None,
    kinds: tuple[str, ...] | None = None,
):
    """Constrói a rede de transportes usando exclusivamente o Neon."""

    from network import (
        ALL_KINDS,
        URBAN_BUS,
        TRAIN,
        INTERCITY_BUS,
        NetStop,
        Trip,
        Network,
    )
    from sources.covilha_timetable import build_line_trips, OPERATOR

    on_date = on_date or date.today()
    kinds = kinds or ALL_KINDS

    network = Network()

    with psycopg.connect(_database_url()) as conn:
        with conn.cursor() as cur:

            urban_data = None
            if URBAN_BUS in kinds:
                urban_data = _load_urban_data(cur)

            for offset in (-1, 0, 1):
                day = on_date + timedelta(days=offset)
                shift = offset * 1440

                if URBAN_BUS in kinds:
                    schedules_by_line, route_stops_by_line = urban_data

                    for line, schedules in schedules_by_line.items():
                        route_stops = route_stops_by_line.get(line, [])

                        if not schedules or len(route_stops) < 2:
                            continue

                        for stop in route_stops:
                            stage = stop["stage"]
                            network.add_stop(
                                NetStop(
                                    f"cov:{stage['id']}",
                                    stage["name"].title(),
                                    float(stage["position"]["lat"]),
                                    float(stage["position"]["lon"]),
                                )
                            )

                        for n, (indices, times) in enumerate(
                            build_line_trips(
                                line, schedules, route_stops, day
                            )
                        ):
                            network.trips.append(
                                Trip(
                                    id=f"cov:{line}:{day.isoformat()}:{n}",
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

                if TRAIN in kinds:
                    _load_cp_trips(cur, network, day, shift)

                if INTERCITY_BUS in kinds:
                    _load_intercity_trips(cur, network, day, shift)

    return network
