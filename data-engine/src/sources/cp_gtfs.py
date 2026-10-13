"""Feed GTFS oficial da CP (Comboios de Portugal) — cobre a Linha da Beira
Baixa (Covilhã <-> Lisboa / Guarda / Vilar Formoso), que é o transporte
regional/interurbano por comboio que passa pela Covilhã.

Ao contrário da rede urbana (ver covilha_api.py), a CP publica um feed GTFS
real e público, atualizado diariamente:

    https://publico.cp.pt/gtfs/gtfs.zip   (confirmado: HTTP 200, ~300KB, zip)

Também indexado no Mobility Database: https://mobilitydatabase.org/feeds/gtfs/mdb-2057

Não precisa de scraping — só descarregar e filtrar para a Linha da Beira Baixa.
"""

from __future__ import annotations

import sys
from datetime import date
from pathlib import Path

import pandas as pd

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))  # para achar import_gtfs.py

from import_gtfs import GTFS_DIR, download_gtfs_feed

CP_GTFS_URL = "https://publico.cp.pt/gtfs/gtfs.zip"
CP_OPERATOR_NAME = "cp"

CACHED_ZIP_PATH = GTFS_DIR / CP_OPERATOR_NAME / f"{CP_OPERATOR_NAME}.zip"

WEEKDAY_COLUMNS = ["monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"]


def download_cp_feed() -> Path:
    return download_gtfs_feed(CP_GTFS_URL, CP_OPERATOR_NAME)


def load_cp_feed(zip_path: Path) -> dict[str, pd.DataFrame]:
    """Lê o feed completo da CP, incluindo calendar.txt (o loader genérico
    de import_gtfs.py só lê stops/routes/trips/stop_times)."""
    import zipfile

    tables: dict[str, pd.DataFrame] = {}
    files_to_read = [
        "stops.txt",
        "routes.txt",
        "trips.txt",
        "stop_times.txt",
        "calendar.txt",
        "calendar_dates.txt",
    ]
    with zipfile.ZipFile(zip_path) as archive:
        for filename in files_to_read:
            if filename in archive.namelist():
                with archive.open(filename) as f:
                    tables[filename.replace(".txt", "")] = pd.read_csv(f)
    return tables


def get_active_service_ids(tables: dict[str, pd.DataFrame], on_date: date | None = None) -> set[str]:
    """Quais service_id (de calendar.txt) estão ativos num dia específico.

    GTFS define o calendário em duas peças que têm de se combinar:
    - calendar.txt: regra semanal recorrente (ex: "todas as 2ªs feiras entre
      2025-12-14 e 2026-12-12") — dá a base.
    - calendar_dates.txt: exceções a essa regra num dia exato — aqui a CP só
      usa exception_type=2 (remover serviço, ex: feriados/Natal), não usámos
      nenhum exception_type=1 (adicionar) no feed atual, mas o código trata
      os dois por segurança/robustez a futuras alterações do feed.

    Sem isto, `list_covilha_departures` mostraria sempre os mesmos 15
    comboios independentemente do dia da semana ou de ser feriado.
    """
    on_date = on_date or date.today()
    date_int = int(on_date.strftime("%Y%m%d"))
    weekday_col = WEEKDAY_COLUMNS[on_date.weekday()]

    active: set[str] = set()
    calendar = tables.get("calendar")
    if calendar is not None and not calendar.empty:
        mask = (
            (calendar["start_date"] <= date_int)
            & (calendar["end_date"] >= date_int)
            & (calendar[weekday_col] == 1)
        )
        active = set(calendar.loc[mask, "service_id"])

    calendar_dates = tables.get("calendar_dates")
    if calendar_dates is not None and not calendar_dates.empty:
        exceptions = calendar_dates[calendar_dates["date"] == date_int]
        added = set(exceptions.loc[exceptions["exception_type"] == 1, "service_id"])
        removed = set(exceptions.loc[exceptions["exception_type"] == 2, "service_id"])
        active = (active | added) - removed

    return active


def filter_beira_baixa(tables: dict[str, pd.DataFrame], on_date: date | None = None) -> dict[str, pd.DataFrame]:
    """Reduz o feed nacional da CP às paragens/viagens que servem a Covilhã
    e que efetivamente circulam no dia `on_date` (hoje, por omissão).

    Validado com o feed real (2026-09-28): a paragem chama-se "Covilha" (sem
    cedilha/acento, stop_id "94_54007") e é servida por 15 viagens/dia,
    misturando Intercidades (IC) Lisboa-Guarda e Regionais (R) da Linha da
    Beira Baixa — route_long_name vem vazio no feed, por isso a identificação
    de cada comboio usa antes `route_short_name` + `trip_headsign`.
    """
    stops = tables["stops"]
    covilha_stop_ids = stops[stops["stop_name"].str.contains("Covilh", case=False, na=False)]["stop_id"]

    stop_times = tables["stop_times"]
    covilha_stop_times = stop_times[stop_times["stop_id"].isin(covilha_stop_ids)]
    trip_ids = covilha_stop_times["trip_id"].unique()

    trips = tables["trips"][tables["trips"]["trip_id"].isin(trip_ids)]

    active_service_ids = get_active_service_ids(tables, on_date)
    trips = trips[trips["service_id"].isin(active_service_ids)]
    trip_ids = trips["trip_id"]

    routes = tables["routes"][tables["routes"]["route_id"].isin(trips["route_id"])]

    return {
        "stops": stops[stops["stop_id"].isin(covilha_stop_ids)],
        "routes": routes,
        "trips": trips,
        "stop_times": stop_times[stop_times["trip_id"].isin(trip_ids)],
    }


def list_covilha_departures(tables: dict[str, pd.DataFrame], on_date: date | None = None) -> list[dict]:
    """Uma entrada por comboio que serve a Covilhã e circula em `on_date`
    (hoje, por omissão): hora, sentido, destino final.

    `direction` é "partida" (Covilhã é origem/intermédia, ainda vai continuar
    viagem) ou "chegada" (Covilhã é o último ponto da viagem).
    """
    filtered = filter_beira_baixa(tables, on_date)
    covilha_ids = set(filtered["stops"]["stop_id"])
    trips_by_id = filtered["trips"].set_index("trip_id")
    routes_by_id = filtered["routes"].set_index("route_id")

    departures = []
    for trip_id, group in filtered["stop_times"].groupby("trip_id"):
        group = group.sort_values("stop_sequence")
        covilha_row = group[group["stop_id"].isin(covilha_ids)].iloc[0]
        is_last_stop = covilha_row["stop_sequence"] == group["stop_sequence"].max()
        direction = "chegada" if is_last_stop else "partida"
        trip = trips_by_id.loc[trip_id]
        route = routes_by_id.loc[trip["route_id"]]
        origin_name = group.iloc[0]["stop_id"]
        departures.append(
            {
                "trip_id": trip_id,
                "route_short_name": route["route_short_name"],
                "headsign": trip["trip_headsign"],
                "direction": direction,
                "time": covilha_row["departure_time"] if direction == "partida" else covilha_row["arrival_time"],
            }
        )
    departures.sort(key=lambda d: d["time"])
    return departures


def get_trip_detail(tables: dict[str, pd.DataFrame], trip_id: str) -> pd.DataFrame:
    """Sequência completa de paragens (com horas) de uma viagem específica —
    para mostrar o itinerário todo do comboio, não só a passagem pela Covilhã.
    """
    stop_times = tables["stop_times"]
    stops = tables["stops"]
    trip_stop_times = stop_times[stop_times["trip_id"] == trip_id].sort_values("stop_sequence")
    return trip_stop_times.merge(stops[["stop_id", "stop_name"]], on="stop_id")[
        ["stop_sequence", "stop_name", "arrival_time", "departure_time"]
    ]


def load_regional_trains(
    force_refresh: bool = False, on_date: date | None = None
) -> tuple[list[dict], dict[str, pd.DataFrame]]:
    """Descarrega (ou reutiliza a cópia em cache) o feed da CP e devolve a
    lista de comboios que servem a Covilhã e circulam em `on_date` (hoje, por
    omissão) + as tabelas completas (para depois poder pedir o itinerário de
    uma viagem específica com `get_trip_detail`).
    """
    zip_path = download_cp_feed() if force_refresh or not CACHED_ZIP_PATH.exists() else CACHED_ZIP_PATH
    tables = load_cp_feed(zip_path)
    return list_covilha_departures(tables, on_date), tables


def load_cached_feed() -> dict[str, pd.DataFrame]:
    """Tabelas completas do feed da CP (descarrega se ainda não houver cópia)."""
    zip_path = CACHED_ZIP_PATH if CACHED_ZIP_PATH.exists() else download_cp_feed()
    return load_cp_feed(zip_path)


def add_train_trips(network, tables: dict[str, pd.DataFrame], on_date: date, shift: int = 0) -> None:
    """Acrescenta à rede os comboios que passam pela Covilhã e circulam em
    `on_date`, com o itinerário completo (todas as paragens da viagem)."""
    from network import TRAIN, NetStop, Trip, parse_hhmm

    stops = tables["stops"].set_index("stop_id")
    covilha_ids = set(stops[stops["stop_name"].str.contains("Covilh", case=False, na=False)].index)
    stop_times = tables["stop_times"]
    trip_ids = set(stop_times.loc[stop_times["stop_id"].isin(covilha_ids), "trip_id"])

    trips = tables["trips"]
    trips = trips[trips["trip_id"].isin(trip_ids) & trips["service_id"].isin(get_active_service_ids(tables, on_date))]
    short_name_by_route = tables["routes"].set_index("route_id")["route_short_name"].to_dict()
    route_by_trip = dict(zip(trips["trip_id"], trips["route_id"]))
    stop_info = stops[["stop_name", "stop_lat", "stop_lon"]].to_dict("index")
    times_by_trip = stop_times[stop_times["trip_id"].isin(route_by_trip)].sort_values(["trip_id", "stop_sequence"])

    for trip_id, group in times_by_trip.groupby("trip_id"):
        stop_ids = list(group["stop_id"])
        for stop_id in stop_ids:
            info = stop_info[stop_id]
            network.add_stop(NetStop(f"cp:{stop_id}", info["stop_name"], float(info["stop_lat"]), float(info["stop_lon"])))
        network.trips.append(
            Trip(
                id=f"cp:{trip_id}:{on_date.isoformat()}",
                kind=TRAIN,
                line=str(short_name_by_route[route_by_trip[trip_id]]),
                operator="CP",
                stop_ids=[f"cp:{s}" for s in stop_ids],
                arrivals=[parse_hhmm(t) + shift for t in group["arrival_time"]],
                departures=[parse_hhmm(t) + shift for t in group["departure_time"]],
            )
        )


if __name__ == "__main__":
    today = date.today()
    departures, tables = load_regional_trains(on_date=today)
    print(f"Comboios que servem a Covilhã em {today.isoformat()} ({WEEKDAY_COLUMNS[today.weekday()]}):")
    for d in departures:
        print(f"{d['time']}  {d['route_short_name']:>3}  {d['direction']:8}  -> {d['headsign']}")
