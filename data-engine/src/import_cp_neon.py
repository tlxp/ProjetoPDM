import argparse
from datetime import datetime
from pathlib import Path
import os
import sys

import psycopg
from dotenv import load_dotenv

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).resolve().parent))

from network import parse_hhmm
from sources.cp_gtfs import load_cached_feed


def clean(value):
    """Converte valores pandas para tipos nativos do Python."""
    import pandas as pd

    if pd.isna(value):
        return None

    return value.item() if hasattr(value, "item") else value


def to_date(value):
    return datetime.strptime(str(value), "%Y%m%d").date()


def main():
    parser = argparse.ArgumentParser(
        description="Importa os dados GTFS da CP para o Neon."
    )
    parser.add_argument(
        "--apply",
        action="store_true",
        help="Grava as alteracoes na base de dados. Sem esta opcao, apenas simula."
    )
    args = parser.parse_args()

    load_dotenv(ROOT / "backend" / ".env")

    database_url = os.getenv("DATABASE_URL")
    if not database_url:
        raise RuntimeError("DATABASE_URL nao encontrada.")

    print("A carregar GTFS da CP...")
    tables = load_cached_feed()

    stops = tables["stops"]
    routes = tables["routes"]
    trips = tables["trips"]
    stop_times = tables["stop_times"]
    calendar = tables["calendar"]
    calendar_dates = tables["calendar_dates"]

    counts = {
        "stops": len(stops),
        "routes": len(routes),
        "services": len(calendar),
        "service_exceptions": len(calendar_dates),
        "trips": len(trips),
        "stop_times": len(stop_times),
    }

    print("Dados carregados:")
    for name, count in counts.items():
        print(f"  {name}: {count}")

    with psycopg.connect(database_url) as conn:
        with conn.cursor() as cur:
            cur.execute("SELECT id FROM operators WHERE code = 'CP'")
            result = cur.fetchone()

            if result is None:
                raise RuntimeError("Operador CP nao encontrado no Neon.")

            operator_id = result[0]

            print("\nA substituir os dados anteriores da CP...")

            # Remover apenas os registos pertencentes a CP.
            cur.execute("""
                DELETE FROM stop_times
                WHERE trip_id IN (
                    SELECT id FROM trips WHERE source = 'cp'
                )
            """)

            cur.execute("DELETE FROM trips WHERE source = 'cp'")

            cur.execute("""
                DELETE FROM service_exceptions
                WHERE service_id IN (
                    SELECT id FROM services WHERE source = 'cp'
                )
            """)

            cur.execute("DELETE FROM services WHERE source = 'cp'")

            cur.execute("""
                DELETE FROM route_stops
                WHERE route_id IN (
                    SELECT id FROM routes WHERE source = 'cp'
                )
            """)

            cur.execute("DELETE FROM routes WHERE source = 'cp'")
            cur.execute("DELETE FROM stops WHERE source = 'cp'")

            print("A importar paragens...")

            cur.executemany("""
                INSERT INTO stops (
                    source, source_stop_id, operator_id,
                    name, short_name, latitude, longitude
                )
                VALUES (%s, %s, %s, %s, %s, %s, %s)
            """, [
                (
                    "cp",
                    str(row.stop_id),
                    operator_id,
                    str(row.stop_name),
                    clean(row.stop_code),
                    clean(row.stop_lat),
                    clean(row.stop_lon),
                )
                for row in stops.itertuples(index=False)
            ])

            cur.execute("""
                SELECT source_stop_id, id
                FROM stops WHERE source = 'cp'
            """)
            stop_ids = dict(cur.fetchall())

            print("A importar linhas...")

            cur.executemany("""
                INSERT INTO routes (
                    source, source_route_id, operator_id,
                    name, short_name, color
                )
                VALUES (%s, %s, %s, %s, %s, %s)
            """, [
                (
                    "cp",
                    str(row.route_id),
                    operator_id,
                    str(clean(row.route_long_name) or row.route_short_name),
                    clean(row.route_short_name),
                    clean(row.route_color),
                )
                for row in routes.itertuples(index=False)
            ])

            cur.execute("""
                SELECT source_route_id, id
                FROM routes WHERE source = 'cp'
            """)
            route_ids = dict(cur.fetchall())

            print("A importar calendarios...")

            cur.executemany("""
                INSERT INTO services (
                    source, source_service_id,
                    monday, tuesday, wednesday, thursday,
                    friday, saturday, sunday,
                    start_date, end_date
                )
                VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
            """, [
                (
                    "cp",
                    str(row.service_id),
                    bool(row.monday),
                    bool(row.tuesday),
                    bool(row.wednesday),
                    bool(row.thursday),
                    bool(row.friday),
                    bool(row.saturday),
                    bool(row.sunday),
                    to_date(row.start_date),
                    to_date(row.end_date),
                )
                for row in calendar.itertuples(index=False)
            ])

            cur.execute("""
                SELECT source_service_id, id
                FROM services WHERE source = 'cp'
            """)
            service_ids = dict(cur.fetchall())

            print("A importar viagens...")

            cur.executemany("""
                INSERT INTO trips (
                    source, source_trip_id,
                    route_id, service_id, headsign
                )
                VALUES (%s, %s, %s, %s, %s)
            """, [
                (
                    "cp",
                    str(row.trip_id),
                    route_ids[str(row.route_id)],
                    service_ids[str(row.service_id)],
                    clean(row.trip_headsign),
                )
                for row in trips.itertuples(index=False)
            ])

            cur.execute("""
                SELECT source_trip_id, id
                FROM trips WHERE source = 'cp'
            """)
            trip_ids = dict(cur.fetchall())

            print("A importar excecoes de calendario...")

            cur.executemany("""
                INSERT INTO service_exceptions (
                    service_id, exception_date, exception_type
                )
                VALUES (%s, %s, %s)
            """, [
                (
                    service_ids[str(row.service_id)],
                    to_date(row.date),
                    int(row.exception_type),
                )
                for row in calendar_dates.itertuples(index=False)
            ])

            print("A importar horarios das viagens...")

            cur.executemany("""
                INSERT INTO stop_times (
                    trip_id, stop_id, stop_sequence,
                    arrival_minutes, departure_minutes
                )
                VALUES (%s, %s, %s, %s, %s)
            """, [
                (
                    trip_ids[str(row.trip_id)],
                    stop_ids[str(row.stop_id)],
                    int(row.stop_sequence),
                    parse_hhmm(row.arrival_time),
                    parse_hhmm(row.departure_time),
                )
                for row in stop_times.itertuples(index=False)
            ])

            total = sum(counts.values())

            cur.execute("""
                INSERT INTO data_imports (
                    source, status, records_imported,
                    source_version, details
                )
                VALUES (%s, %s, %s, %s, %s)
            """, (
                "cp",
                "success",
                total,
                "CP GTFS",
                "Importacao completa do GTFS da CP."
            ))

        if args.apply:
            conn.commit()
            print("\nImportacao da CP gravada no Neon.")
        else:
            conn.rollback()
            print("\nSIMULACAO: nenhuma alteracao foi guardada.")

    print("\nResumo da importacao:")
    for name, count in counts.items():
        print(f"  {name}: {count}")
    print(f"  Total: {sum(counts.values())}")


if __name__ == "__main__":
    main()
