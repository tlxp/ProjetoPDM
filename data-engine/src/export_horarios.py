"""Exporta todos os horários para JSON simples em `data/horarios/` (versionado
no git, ao contrário das caches em `data/covilha/` e `data/gtfs/`):

- rede_expressos_covilha.json   <- data/rede_expressos_covilha/horarios_rede_expressos_covilha.xlsx
- cp_comboios_covilha.json      <- feed GTFS da CP (os mesmos comboios dos PDFs Beira Baixa/Alta)
- covilha_mobilidade.json       <- PDFs da rede urbana (cache OCR em data/covilha/schedules.json)

Uso: python src/export_horarios.py
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

import openpyxl

sys.path.insert(0, str(Path(__file__).resolve().parent))

from sources import cp_gtfs

ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT / "data" / "horarios"
XLSX = ROOT / "data" / "rede_expressos_covilha" / "horarios_rede_expressos_covilha.xlsx"
LEGEND_START = re.compile(r"\s*[”\"]?\s*\b(?:A|E|FE)-(?:U|S|DF)\b.*$")
LEGEND_ONLY = re.compile(r"^(?:A|E|FE)-(?:U|S|DF)\b")
OCR_FIXES = [(re.compile(r"\b(?:Il|ll|I1)$"), "II"), (re.compile(r"Herminios"), "Hermínios")]
SCHEDULES = ROOT / "data" / "covilha" / "schedules.json"
DAY_RE = re.compile(r"(\d{2})/(\d{2})/(\d{4})")


def _write(name: str, data: dict) -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    path = OUT_DIR / name
    path.write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"{path.relative_to(ROOT)}")


def _rows(ws) -> list[tuple]:
    return [r for r in ws.iter_rows(min_row=2, values_only=True) if r[0] is not None]


def export_rede_expressos() -> None:
    wb = openpyxl.load_workbook(XLSX)
    notes = [r[0] for r in wb["Notas"].iter_rows(values_only=True) if r[0]][1:]
    # horários base por tipo de dia: as datas concretas consultadas não interessam
    notes = [
        "Horários por tipo de dia (segunda a quinta, sexta, sábado, domingo): valem para todos os dias da semana desse tipo."
        if n.startswith("Dias consultados")
        else n.replace("terça", "dias úteis").replace(' (ter)"', '"').replace("da folha", "da folha")
        for n in notes
    ]

    # Os horários só variam com o tipo de dia, não com a data: a terça (03/11)
    # representa os dias úteis (seg-qui), depois sexta, sábado e domingo.
    tipo_dia = {"Ter": "dias_uteis", "Sex": "sexta", "Sáb": "sabado", "Dom": "domingo"}
    grouped: dict[tuple, dict] = {}
    for origin, day, dep, arr, _n_dias in _rows(wb["Horários diretos"]):
        key = (origin, dep, arr)
        trip = grouped.setdefault(key, {"partida": dep, "chegada": arr, "dias": []})
        trip["dias"].append(tipo_dia[day.split()[0]])
    direct: dict[str, list] = {}
    for (origin, _, _), trip in grouped.items():
        direct.setdefault(origin, []).append(trip)
    for trips in direct.values():
        trips.sort(key=lambda t: t["partida"])

    with_transfer = [
        {"origem": o, "viagens_dias_uteis": n, "primeira_partida": first, "ultima_partida": last, "ligacoes_por_viagem": links}
        for o, n, first, last, links in _rows(wb["Só com ligação (ter)"])
    ]
    no_service = [
        {"paragem": p, "situacao": re.sub(r"em \w+ \d{2}/\d{2}", "em dias úteis", s)} for p, s in _rows(wb["Sem viagens"])
    ]

    _write(
        "rede_expressos_covilha.json",
        {
            "operador": "Rede Expressos",
            "fonte": "rede-expressos.pt, consultado a 2026-10-30",
            "notas": notes,
            "destino": "Covilhã",
            "dias": {
                "dias_uteis": "segunda a quinta-feira",
                "sexta": "sexta-feira",
                "sabado": "sábado",
                "domingo": "domingo",
            },
            "viagens_diretas_por_origem": direct,
            "so_com_ligacao": with_transfer,
            "sem_viagens": no_service,
        },
    )


def export_cp() -> None:
    tables = cp_gtfs.load_cached_feed()
    stops = tables["stops"].set_index("stop_id")
    covilha_ids = set(stops[stops["stop_name"].str.contains("Covilh", case=False, na=False)].index)
    stop_times = tables["stop_times"]
    trips = tables["trips"]
    trips = trips[trips["trip_id"].isin(set(stop_times.loc[stop_times["stop_id"].isin(covilha_ids), "trip_id"]))]
    routes = tables["routes"].set_index("route_id")["route_short_name"].to_dict()
    times = stop_times[stop_times["trip_id"].isin(trips["trip_id"])].sort_values(["trip_id", "stop_sequence"])
    by_trip = {t: g for t, g in times.groupby("trip_id")}

    out_trips = []
    for t in trips.itertuples():
        paragens = [
            {
                "paragem": stops.loc[r.stop_id, "stop_name"],
                "chegada": r.arrival_time[:5],
                "partida": r.departure_time[:5],
                "lat": float(stops.loc[r.stop_id, "stop_lat"]),
                "lon": float(stops.loc[r.stop_id, "stop_lon"]),
            }
            for r in by_trip[t.trip_id].itertuples()
        ]
        out_trips.append(
            {
                "numero": str(t.trip_short_name),
                "categoria": routes[t.route_id],
                "destino": t.trip_headsign,
                "servico": t.service_id,
                "paragens": paragens,
            }
        )
    out_trips.sort(key=lambda x: next(p["partida"] for p in x["paragens"] if p["paragem"].startswith("Covilh")))

    service_ids = set(trips["service_id"])
    cal = tables["calendar"]
    cal = cal[cal["service_id"].isin(service_ids)]
    servicos = {
        r.service_id: {
            "dias_semana": [d for d in cp_gtfs.WEEKDAY_COLUMNS if getattr(r, d) == 1],
            "inicio": str(r.start_date),
            "fim": str(r.end_date),
        }
        for r in cal.itertuples()
    }
    exc = tables.get("calendar_dates")
    excecoes = []
    if exc is not None:
        for r in exc[exc["service_id"].isin(service_ids)].itertuples():
            excecoes.append({"servico": r.service_id, "data": str(r.date), "tipo": "adicionado" if r.exception_type == 1 else "removido"})

    _write(
        "cp_comboios_covilha.json",
        {
            "operador": "CP - Comboios de Portugal",
            "fonte": "GTFS publico.cp.pt/gtfs/gtfs.zip (igual aos PDFs Linha da Beira Baixa e Linha da Beira Alta, em vigor desde 2026-09-20)",
            "linhas": ["Linha da Beira Baixa", "Linha da Beira Alta (ramal Guarda-Covilhã)"],
            "servicos": servicos,
            "excecoes": excecoes,
            "comboios": out_trips,
        },
    )


def clean_stop_name(name: str) -> str:
    """Tira o lixo de OCR dos nomes de paragem: legenda do calendário colada ao
    nome, "= = =", horas/números soltos no fim, "º", e "Il" lido em vez de "II"."""
    name = LEGEND_START.sub("", name)
    name = re.sub(r"\s*(=\s*)+\w?$", "", name)
    name = re.sub(r"(\s+[-º=.]*)+$", "", name)
    name = re.sub(r"(\s+(?:\d{2,}|0|\w?:\d+|\d+[:/.º-]+\d*)[\d:/.º-]*)+$", "", name)  # horas coladas; "Terminal 3" fica
    name = re.sub(r"[\s=º-]+$", "", name)
    for pattern, repl in OCR_FIXES:
        name = pattern.sub(repl, name)
    return name


def export_covilha_mobilidade() -> None:
    raw = json.loads(SCHEDULES.read_text(encoding="utf-8"))
    lines = {}
    for line_id, items in raw.items():
        lines[line_id] = []
        for it in items:
            # linhas só de legenda (sem horas, texto de rodapé lido como paragem) saem
            keep = [n for n, name in enumerate(it["stops"]) if not (LEGEND_ONLY.match(name) and not any(it["times"][n]))]
            it = {**it, "stops": [clean_stop_name(it["stops"][n]) for n in keep], "times": [it["times"][n] for n in keep]}
            viagens = []
            for col, tipo_dia in enumerate(it["day_type_headers"]):
                viagens.append(
                    {
                        "tipo_dia": tipo_dia,
                        "horas": {s: row[col] for s, row in zip(it["stops"], it["times"]) if col < len(row) and row[col]},
                    }
                )
            lines[line_id].append({"sentido": it["direction"] or "circular", "paragens": it["stops"], "viagens": viagens})
    _write(
        "covilha_mobilidade.json",
        {
            "operador": "Covilhã Mobilidade (Transdev)",
            "fonte": "PDFs oficiais de horário por linha (extraídos por texto/OCR)",
            "legenda_tipo_dia": "U=dias úteis, S=sábados, DF=domingos e feriados; prefixo = calendário (A/E/FE) — ver PDFs",
            "linhas": lines,
        },
    )


if __name__ == "__main__":
    export_rede_expressos()
    export_cp()
    export_covilha_mobilidade()
