from __future__ import annotations

import argparse
import os
import re
import sys
from pathlib import Path

import psycopg
from dotenv import load_dotenv

sys.path.insert(0, str(Path(__file__).resolve().parent))

from sources.intercity_scraper import KNOWN_DEPARTURES, TERMINALS


SOURCE = "intercity"


def time_to_minutes(value: str | None) -> int | None:
    if value is None:
        return None

    match = re.fullmatch(r"(\d{1,2}):(\d{2})", value)
    if not match:
        raise ValueError(f"Hora invalida: {value}")

    hours, minutes = map(int, match.groups())

    if minutes > 59:
        raise ValueError(f"Minutos invalidos: {value}")

    return hours * 60 + minutes


def get_operator_id(cur, code: str) -> int:
    cur.execute("SELECT id FROM operators WHERE code = %s", (code,))
    row = cur.fetchone()

    if row is None:
        raise ValueError(f"Operador nao encontrado: {code}")

    return row[0]


def get_existing_stop(cur, source: str, identifier: str) -> int:
    cur.execute(
        """
        SELECT id FROM stops
        WHERE source = %s AND source_stop_id = %s
        """,
        (source, identifier),
    )
    row = cur.fetchone()

    if row is None:
        raise ValueError(
            f"Paragem nao encontrada: source={source}, id={identifier}"
        )

    return row[0]


def get_cp_stop(cur, name: str) -> int:
    cur.execute(
        """
        SELECT id FROM stops
        WHERE source = 'cp' AND name = %s
        """,
        (name,),
    )
    rows = cur.fetchall()

    if len(rows) != 1:
        raise ValueError(
            f"Esperava encontrar uma paragem CP chamada '{name}', "
            f"mas encontrei {len(rows)}."
        )

    return rows[0][0]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--apply",
        action="store_true",
        help="Grava efetivamente os dados no Neon.",
    )
    args = parser.parse_args()

    project_root = Path(__file__).resolve().parents[2]
    load_dotenv(project_root / "backend" / ".env")

    database_url = os.getenv("DATABASE_URL")
    if not database_url:
        raise RuntimeError("DATABASE_URL nao encontrada no backend/.env")

    print("A carregar partidas interurbanas...")
    print(f"Partidas encontradas: {len(KNOWN_DEPARTURES)}")

    with psycopg.connect(database_url) as conn:
        with conn.cursor() as cur:
            print("\nA identificar operadores...")
            operators = {
                "Rede Expressos": get_operator_id(cur, "REDE_EXPRESSOS"),
                "FlixBus": get_operator_id(cur, "FLIXBUS"),
            }

            print("A identificar terminais existentes...")
            stop_ids = {
                "covilha": get_existing_stop(cur, "covilha", "12"),
                "porto-campanha": get_cp_stop(cur, "Porto Campanha"),
                "lisboa-sete-rios": get_cp_stop(cur, "Sete Rios"),
            }

            # Criar ou reutilizar o terminal do Aeroporto do Porto.
            airport_name, airport_lat, airport_lon = TERMINALS["porto-aeroporto"]

            cur.execute(
                """
                INSERT INTO stops (
                    source, source_stop_id, operator_id,
                    name, latitude, longitude
                )
                VALUES (%s, %s, NULL, %s, %s, %s)
                ON CONFLICT (source, source_stop_id)
                DO UPDATE SET
                    name = EXCLUDED.name,
                    latitude = EXCLUDED.latitude,
                    longitude = EXCLUDED.longitude
                RETURNING id
                """,
                (
                    SOURCE,
                    "porto-aeroporto",
                    airport_name,
                    airport_lat,
                    airport_lon,
                ),
            )
            stop_ids["porto-aeroporto"] = cur.fetchone()[0]

            print("\nTerminais identificados:")
            for key, stop_id in stop_ids.items():
                print(f"  {key}: ID {stop_id}")

            print("\nA importar partidas...")
            imported = 0

            for index, departure in enumerate(KNOWN_DEPARTURES, start=1):
                operator_id = operators.get(departure.operator)
                if operator_id is None:
                    raise ValueError(
                        f"Operador desconhecido: {departure.operator}"
                    )

                origin_id = stop_ids[departure.origin]
                destination_id = stop_ids[departure.destination]

                if origin_id == destination_id:
                    raise ValueError(
                        f"Origem e destino iguais na partida {index}"
                    )

                departure_minutes = time_to_minutes(
                    departure.departure_time
                )

                source_id = (
                    f"known:{index}:{departure.operator}:"
                    f"{departure.origin}:{departure.destination}:"
                    f"{departure.departure_time or 'approx'}"
                )

                cur.execute(
                    """
                    INSERT INTO intercity_departures (
                        source_departure_id,
                        operator_id,
                        origin_stop_id,
                        destination_stop_id,
                        departure_minutes,
                        duration_minutes,
                        price_euros,
                        approximate,
                        note
                    )
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s)
                    ON CONFLICT (source_departure_id)
                    DO UPDATE SET
                        operator_id = EXCLUDED.operator_id,
                        origin_stop_id = EXCLUDED.origin_stop_id,
                        destination_stop_id = EXCLUDED.destination_stop_id,
                        departure_minutes = EXCLUDED.departure_minutes,
                        duration_minutes = EXCLUDED.duration_minutes,
                        price_euros = EXCLUDED.price_euros,
                        approximate = EXCLUDED.approximate,
                        note = EXCLUDED.note
                    """,
                    (
                        source_id,
                        operator_id,
                        origin_id,
                        destination_id,
                        departure_minutes,
                        departure.duration_minutes,
                        departure.price_euros,
                        departure.approximate,
                        departure.note,
                    ),
                )

                status = (
                    "aproximada"
                    if departure.approximate
                    else departure.departure_time
                )
                print(
                    f"  {departure.operator}: "
                    f"{departure.origin} -> {departure.destination} "
                    f"({status})"
                )
                imported += 1

            cur.execute(
                """
                INSERT INTO data_imports (
                    source, status, records_imported,
                    source_version, details
                )
                VALUES (%s, %s, %s, %s, %s)
                """,
                (
                    SOURCE,
                    "success",
                    imported,
                    "KNOWN_DEPARTURES",
                    "Partidas interurbanas curadas manualmente.",
                ),
            )

            print("\nResumo:")
            print(f"  Partidas: {imported}")
            print("  Terminais novos: no maximo 1")

            if args.apply:
                conn.commit()
                print("\nImportacao gravada no Neon.")
            else:
                conn.rollback()
                print("\nSIMULACAO: nenhuma alteracao foi guardada.")


if __name__ == "__main__":
    main()
