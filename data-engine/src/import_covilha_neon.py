from __future__ import annotations

import argparse
import os
import re
import sys
from pathlib import Path

import psycopg
from dotenv import load_dotenv

ROOT = Path(__file__).resolve().parents[2]
SRC = Path(__file__).resolve().parent
sys.path.insert(0, str(SRC))

from sources import covilha_api
from sources.covilha_pdf_schedules import load_all_schedules


SOURCE = "covilha"


def time_to_minutes(value: str | None) -> int | None:
    if value is None or value == "":
        return None

    match = re.fullmatch(r"(\d{1,2}):(\d{2})", value.strip())
    if not match:
        raise ValueError(f"Horario invalido: {value!r}")

    hours, minutes = map(int, match.groups())
    if minutes > 59:
        raise ValueError(f"Minutos invalidos: {value!r}")

    return hours * 60 + minutes


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--apply",
        action="store_true",
        help="Grava efetivamente os dados no Neon.",
    )
    args = parser.parse_args()

    load_dotenv(ROOT / "backend" / ".env")
    database_url = os.getenv("DATABASE_URL")

    if not database_url:
        raise RuntimeError("DATABASE_URL nao encontrada.")

    print("A carregar dados da API da Covilha...")
    stops = covilha_api.get_stops()
    routes = covilha_api.get_routes()
    details = covilha_api.load_route_details()

    print("A carregar horarios em cache...")
    schedules_by_line = load_all_schedules()

    if not stops or not routes or not schedules_by_line:
        raise RuntimeError("Uma das fontes nao devolveu dados.")

    print("\nDados encontrados:")
    print(f"  Paragens API: {len(stops)}")
    print(f"  Linhas API: {len(routes)}")
    print(f"  Linhas com horarios: {len(schedules_by_line)}")
    print(f"  Quadros horarios: {sum(len(v) for v in schedules_by_line.values())}")

    # Validar as linhas e as paragens antes de alterar a base de dados.
    route_details = {}
    api_stop_ids = {str(stop.id) for stop in stops}

    for route in routes:
        short_name = route.name_short
        detail = details.get(short_name)

        if not detail:
            raise RuntimeError(
                f"Detalhes em falta para a linha {short_name}."
            )

        route_details[short_name] = detail

        for item in detail["stops"]:
            stage_id = str(item["stage"]["id"])
            if stage_id not in api_stop_ids:
                raise RuntimeError(
                    f"A paragem {stage_id} da linha {short_name} "
                    "nao existe na lista de paragens da API."
                )

    for line, line_schedules in schedules_by_line.items():
        if line not in route_details:
            raise RuntimeError(
                f"Os horarios da linha {line} nao correspondem "
                "a nenhuma linha da API."
            )

        for schedule in line_schedules:
            if schedule.source not in ("texto", "ocr"):
                raise RuntimeError(
                    f"Tipo de origem invalido na linha {line}: "
                    f"{schedule.source}"
                )

            if len(schedule.stops) != len(schedule.times):
                raise RuntimeError(
                    f"Numero de paragens e linhas de horarios "
                    f"diferente na linha {line}."
                )

            for row in schedule.times:
                if len(row) > len(schedule.day_type_headers):
                    raise RuntimeError(
                        f"Existem mais horarios do que colunas "
                        f"na linha {line}."
                    )

    counts = {
        "stops": len(stops),
        "routes": len(routes),
        "route_stops": sum(
            len(detail["stops"])
            for detail in route_details.values()
        ),
        "urban_schedules": sum(
            len(items) for items in schedules_by_line.values()
        ),
        "urban_schedule_columns": 0,
        "urban_schedule_stops": 0,
        "urban_schedule_times": 0,
    }

    with psycopg.connect(database_url) as conn:
        with conn.cursor() as cur:
            cur.execute(
                "SELECT id FROM operators WHERE code = 'COVILHA'"
            )
            result = cur.fetchone()

            if result is None:
                raise RuntimeError("Operador COVILHA nao encontrado.")

            operator_id = result[0]

            print("\nA substituir apenas os dados anteriores da Covilha...")

            # Apagar primeiro os horarios, devido a relacoes com routes.
            cur.execute("""
                DELETE FROM urban_schedules
                WHERE route_id IN (
                    SELECT id FROM routes WHERE source = %s
                )
            """, (SOURCE,))

            cur.execute(
                "DELETE FROM routes WHERE source = %s",
                (SOURCE,),
            )
            cur.execute(
                "DELETE FROM stops WHERE source = %s",
                (SOURCE,),
            )

            print("A importar paragens...")

            cur.executemany("""
                INSERT INTO stops (
                    source, source_stop_id, operator_id,
                    name, short_name, latitude, longitude
                )
                VALUES (%s, %s, %s, %s, %s, %s, %s)
            """, [
                (
                    SOURCE,
                    str(stop.id),
                    operator_id,
                    stop.name,
                    stop.name_short,
                    stop.lat,
                    stop.lon,
                )
                for stop in stops
            ])

            cur.execute("""
                SELECT source_stop_id, id
                FROM stops
                WHERE source = %s
            """, (SOURCE,))
            stop_ids = dict(cur.fetchall())

            print("A importar linhas...")

            cur.executemany("""
                INSERT INTO routes (
                    source, source_route_id, operator_id,
                    name, short_name, color, is_active, shape_encoded
                )
                VALUES (%s, %s, %s, %s, %s, %s, %s, %s)
            """, [
                (
                    SOURCE,
                    str(route.id),
                    operator_id,
                    route.name,
                    route.name_short,
                    route.color,
                    route.is_active,
                    route_details[route.name_short].get("shape"),
                )
                for route in routes
            ])

            cur.execute("""
                SELECT source_route_id, id, short_name
                FROM routes
                WHERE source = %s
            """, (SOURCE,))

            route_ids = {
                short_name: route_id
                for _, route_id, short_name in cur.fetchall()
            }

            print("A associar paragens as linhas...")

            route_stop_rows = []

            for line, detail in route_details.items():
                route_id = route_ids[line]

                for sequence, item in enumerate(detail["stops"]):
                    stage_id = str(item["stage"]["id"])
                    route_stop_rows.append((
                        route_id,
                        stop_ids[stage_id],
                        sequence,
                    ))

            cur.executemany("""
                INSERT INTO route_stops (
                    route_id, stop_id, stop_sequence
                )
                VALUES (%s, %s, %s)
            """, route_stop_rows)

            print("A importar quadros horarios...")

            for line, line_schedules in schedules_by_line.items():
                route_id = route_ids[line]

                for index, schedule in enumerate(line_schedules):
                    schedule_source_id = f"{line}:{index + 1}"

                    cur.execute("""
                        INSERT INTO urban_schedules (
                            route_id, source_schedule_id,
                            direction, source_type, document_name
                        )
                        VALUES (%s, %s, %s, %s, %s)
                        RETURNING id
                    """, (
                        route_id,
                        schedule_source_id,
                        schedule.direction or None,
                        schedule.source,
                        f"{line}.pdf",
                    ))

                    schedule_id = cur.fetchone()[0]

                    columns = [
                        (
                            schedule_id,
                            column_index,
                            header,
                        )
                        for column_index, header
                        in enumerate(schedule.day_type_headers)
                    ]

                    cur.executemany("""
                        INSERT INTO urban_schedule_columns (
                            schedule_id, column_index, day_type_header
                        )
                        VALUES (%s, %s, %s)
                    """, columns)

                    cur.execute("""
                        SELECT id, column_index
                        FROM urban_schedule_columns
                        WHERE schedule_id = %s
                        ORDER BY column_index
                    """, (schedule_id,))

                    column_ids = {
                        index: column_id
                        for column_id, index in cur.fetchall()
                    }

                    schedule_stops = [
                        (schedule_id, sequence, name)
                        for sequence, name in enumerate(schedule.stops)
                    ]

                    cur.executemany("""
                        INSERT INTO urban_schedule_stops (
                            schedule_id, stop_sequence, stop_name
                        )
                        VALUES (%s, %s, %s)
                    """, schedule_stops)

                    cur.execute("""
                        SELECT id, stop_sequence
                        FROM urban_schedule_stops
                        WHERE schedule_id = %s
                        ORDER BY stop_sequence
                    """, (schedule_id,))

                    schedule_stop_ids = {
                        sequence: stop_id
                        for stop_id, sequence in cur.fetchall()
                    }

                    time_rows = []

                    for stop_index, row in enumerate(schedule.times):
                        for column_index, column_id in column_ids.items():
                            value = (
                                row[column_index]
                                if column_index < len(row)
                                else None
                            )

                            time_rows.append((
                                schedule_stop_ids[stop_index],
                                column_id,
                                time_to_minutes(value),
                            ))

                    cur.executemany("""
                        INSERT INTO urban_schedule_times (
                            schedule_stop_id, schedule_column_id,
                            time_minutes
                        )
                        VALUES (%s, %s, %s)
                    """, time_rows)

                    counts["urban_schedule_columns"] += len(columns)
                    counts["urban_schedule_stops"] += len(schedule_stops)
                    counts["urban_schedule_times"] += len(time_rows)

            total = sum(counts.values())

            cur.execute("""
                INSERT INTO data_imports (
                    source, status, records_imported,
                    source_version, details
                )
                VALUES (%s, %s, %s, %s, %s)
            """, (
                SOURCE,
                "success",
                total,
                "Covilha API + PDFs",
                "Importacao de paragens, linhas e horarios urbanos.",
            ))

        if args.apply:
            conn.commit()
            print("\nImportacao gravada no Neon.")
        else:
            conn.rollback()
            print("\nSIMULACAO: nenhuma alteracao foi guardada.")

    print("\nResumo:")
    for name, count in counts.items():
        print(f"  {name}: {count}")
    print(f"  Total: {sum(counts.values())}")


if __name__ == "__main__":
    main()
