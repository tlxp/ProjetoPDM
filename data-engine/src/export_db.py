"""Pré-calcula as rotas (cidade -> Covilhã e Covilhã -> Covilhã, para cada tipo de dia: seg-qui, sex, sab, dom) e carrega-as no Supabase (tabelas de backend/schema.sql).

O backend (POST /rotas) lê do Supabase em vez de chamar o motor, por isso funciona sem o motor
Python a correr. Precisa de SUPABASE_URL e SUPABASE_SECRET_KEY em backend/.env.
Apaga e recarrega as tabelas. Uso (depois de `python src/bootstrap.py`):
    python src/export_db.py
"""

from __future__ import annotations

import json
import os
import sys
import urllib.error
import urllib.request
from concurrent.futures import ProcessPoolExecutor
from datetime import date, timedelta
from pathlib import Path

from calendar_pt import national_holidays
from export_mock import CITIES, COVILHA, SLOTS
from models import Coordinates
from routing_engine import find_routes, get_router

ENV = Path(__file__).resolve().parents[2] / "backend" / ".env"


def load_env() -> dict[str, str]:
    return dict(l.strip().split("=", 1) for l in ENV.read_text(encoding="utf-8").splitlines() if "=" in l and not l.startswith("#"))


def post(base: str, key: str, table: str, rows: list[dict]) -> None:
    for i in range(0, len(rows), 500):
        req = urllib.request.Request(
            f"{base}/rest/v1/{table}", json.dumps(rows[i : i + 500]).encode(), method="POST",
            headers={"apikey": key, "Content-Type": "application/json", "Prefer": "return=minimal"},
        )
        try:
            urllib.request.urlopen(req)
        except urllib.error.HTTPError as e:
            sys.exit(f"{table}: {e.code} {e.read().decode()[:300]}")


# Tipos de dia dos horários (os mesmos da Rede Expressos): chave guardada na BD -> dias da semana (0 = segunda).
DAY_TYPES = {"seg-qui": {0, 1, 2, 3}, "sex": {4}, "sab": {5}, "dom": {6}}


def representative_day(weekdays: set[int]) -> date:
    """Primeiro dia a partir de hoje com um destes dias da semana e que não seja feriado nacional."""
    day = date.today()
    while day.weekday() not in weekdays or day in national_holidays(day.year):
        day += timedelta(days=1)
    return day


def _routes_for(task) -> list[dict]:
    """Rotas de um par origem -> destino, num tipo de dia, nas várias horas (corre num processo à parte)."""
    dia, day, ((o_name, _, o_lat, o_lng), (d_name, _, d_lat, d_lng)) = task
    router = get_router(day)  # em cache por processo
    rows = []
    for slot in SLOTS:
        for opt in find_routes(Coordinates(o_lat, o_lng), Coordinates(d_lat, d_lng), slot, on_date=day, router=router):
            rows.append({"origem": o_name, "destino": d_name, "dia": dia, "partida": slot, "preco": opt.price_euros,
                         "duracao": opt.duration_minutes, "chegada": opt.arrival_time,
                         "transbordos": opt.transfers, "opcao": opt.to_dict()})
    return rows


def main() -> None:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    days = {dia: representative_day(wd) for dia, wd in DAY_TYPES.items()}
    env = load_env()
    base, key = env["SUPABASE_URL"].rstrip("/"), env["SUPABASE_SECRET_KEY"]

    locais = [{"nome": n, "lat": la, "lng": lo, "cidade": True} for n, _, la, lo in CITIES]
    locais += [{"nome": n, "lat": la, "lng": lo, "cidade": False} for n, _, la, lo in COVILHA]
    pairs = [(o, d) for o in CITIES for d in COVILHA] + [(o, d) for o in COVILHA for d in COVILHA if o is not d]
    tasks = [(dia, day, pair) for dia, day in days.items() for pair in pairs]
    rows = []
    # Covilhã -> Covilhã demora ~0,5 s por pesquisa, por isso calcula-se em paralelo (um motor por processo e por dia).
    with ProcessPoolExecutor(os.cpu_count()) as pool:
        for i, found in enumerate(pool.map(_routes_for, tasks, chunksize=4), 1):
            rows += found
            if i % 100 == 0 or i == len(tasks):
                print(f"{i}/{len(tasks)} pesquisas, {len(rows)} rotas", flush=True)

    # Recarrega do zero (apaga rotas antes de locais por causa da chave estrangeira).
    for table, col in (("rotas", "id"), ("locais", "nome")):
        req = urllib.request.Request(f"{base}/rest/v1/{table}?{col}=not.is.null", method="DELETE", headers={"apikey": key})
        urllib.request.urlopen(req)
    post(base, key, "locais", locais)
    post(base, key, "rotas", rows)
    print(f"{len(locais)} locais, {len(rows)} rotas -> {base} (horários de {days})")


if __name__ == "__main__":
    main()
