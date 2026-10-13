"""Explorador interativo dos transportes da Covilhã e região.

Agrega as três fontes de dados investigadas (ver data-engine/README.md) em
três listas separadas — rede urbana, comboios regionais, autocarros
interurbanos — e deixa escolher um item de cada lista para ver o detalhe.

Uso:
    python src/explorer.py
"""

from __future__ import annotations

from datetime import date

from sources import covilha_api, cp_gtfs
from sources.covilha_pdf_schedules import PDF_DIR, PdfRequiresOCR, download_schedule_pdf, parse_schedule_pdf
from sources.intercity_scraper import TERMINALS, load_intercity_routes

CATEGORIES = ["Rede urbana (Covilhã Mobilidade)", "Comboios regionais (CP)", "Autocarros interurbanos"]


def load_urban_lines() -> list[covilha_api.CovilhaRoute]:
    return sorted(covilha_api.get_routes(), key=lambda r: r.name_short)


def load_regional_trains(on_date: date) -> tuple[list[dict], dict]:
    """Só devolve os comboios que circulam mesmo em `on_date` (ver
    cp_gtfs.get_active_service_ids) — evita mostrar comboios de dias úteis
    num domingo/feriado, por exemplo."""
    return cp_gtfs.load_regional_trains(on_date=on_date)


def load_intercity() -> list:
    return load_intercity_routes()


def show_urban_line_detail(route: covilha_api.CovilhaRoute) -> None:
    detail = covilha_api.get_route_detail(route.id)
    stop_names = [s["stage"]["name"] for s in detail["stops"]]
    schedules = {s["nameShort"]: s["fileName"] for s in covilha_api.get_schedule_pdfs()}
    pdf_url = schedules.get(route.name_short)

    print(f"\n== Linha {route.name_short} — {route.name} ==")
    print(f"Cor: #{route.color}  |  Ativa: {'sim' if route.is_active else 'não'}")
    print(f"Paragens ({len(stop_names)}):")
    for i, name in enumerate(stop_names, start=1):
        print(f"  {i:>2}. {name}")

    print(f"\nHorário oficial (PDF): {pdf_url or 'não encontrado'}")
    if not pdf_url:
        return

    pdf_path = PDF_DIR / f"{route.name_short}.pdf"
    if not pdf_path.exists():
        pdf_path = download_schedule_pdf(pdf_url, route.name_short)

    try:
        schedules = parse_schedule_pdf(pdf_path)
    except PdfRequiresOCR as exc:
        print(f"(sem OCR disponível para ler este PDF: {exc})")
        return
    except ValueError as exc:
        print(f"(não consegui ler a tabela deste PDF automaticamente: {exc})")
        return

    for schedule in schedules:
        label = f" — {schedule.direction}" if schedule.direction else ""
        confidence_note = " (via OCR, pode ter pequenos erros)" if schedule.source == "ocr" else ""
        print(f"\nHorários{label} ({len(schedule.day_type_headers)} viagens/dia{confidence_note}):")
        for name, row_times in zip(schedule.stops, schedule.times):
            times_str = ", ".join(t for t in row_times if t) or "sem horário"
            print(f"  {name:<30} {times_str}")


def show_regional_train_detail(departure: dict, tables: dict) -> None:
    itinerary = cp_gtfs.get_trip_detail(tables, departure["trip_id"])

    print(f"\n== Comboio {departure['route_short_name']} — {departure['time']} ({departure['direction']}) ==")
    print(f"Destino/proveniência: {departure['headsign']}")
    print("Itinerário completo:")
    for _, row in itinerary.iterrows():
        print(f"  {row['stop_sequence']:>2}. {row['stop_name']:<30} chegada {row['arrival_time']}  partida {row['departure_time']}")


def show_intercity_detail(departure) -> None:
    print(f"\n== {departure.operator}: {TERMINALS[departure.origin][0]} -> {TERMINALS[departure.destination][0]} ==")
    print(f"Partida: {departure.departure_time or 'sem hora exata (' + departure.note + ')'}")
    print(f"Duração: {departure.duration_minutes // 60}h{departure.duration_minutes % 60:02d}")
    if departure.approximate:
        print("Horário indicativo — não entra no cálculo de rotas.")
    print("(dados curados à mão — ver src/sources/intercity_scraper.py)")


def choose(prompt: str, count: int) -> int | None:
    """Pede um número entre 1 e count (ou vazio/'q' para voltar). Devolve o
    índice 0-based escolhido, ou None se o utilizador quiser sair."""
    raw = input(prompt).strip().lower()
    if raw in ("", "q", "sair"):
        return None
    if not raw.isdigit() or not (1 <= int(raw) <= count):
        print("Opção inválida.")
        return choose(prompt, count)
    return int(raw) - 1


def main() -> None:
    today = date.today()
    print("A carregar dados (rede urbana + CP)...")
    urban_lines = load_urban_lines()
    regional_departures, cp_tables = load_regional_trains(today)
    intercity_departures = load_intercity()

    lists = [urban_lines, regional_departures, intercity_departures]

    while True:
        print(f"\n=== Transportes da Covilhã e região — hoje, {today.isoformat()} ===")
        for i, (name, items) in enumerate(zip(CATEGORIES, lists), start=1):
            print(f"  {i}. {name} ({len(items)})")
        print("  (Enter ou 'q' para sair)")

        category_index = choose("Escolhe uma categoria: ", len(CATEGORIES))
        if category_index is None:
            break

        items = lists[category_index]
        print(f"\n-- {CATEGORIES[category_index]} --")
        for i, item in enumerate(items, start=1):
            if category_index == 0:
                print(f"  {i:>2}. {item.name_short:<6} {item.name}")
            elif category_index == 1:
                print(f"  {i:>2}. {item['time']}  {item['route_short_name']:>3}  {item['direction']:8} -> {item['headsign']}")
            else:
                print(f"  {i:>2}. [{item.operator}] {TERMINALS[item.origin][0]} -> {TERMINALS[item.destination][0]} ({item.departure_time or item.note})")

        item_index = choose("Escolhe um item para ver os detalhes: ", len(items))
        if item_index is None:
            continue

        selected = items[item_index]
        if category_index == 0:
            show_urban_line_detail(selected)
        elif category_index == 1:
            show_regional_train_detail(selected, cp_tables)
        else:
            show_intercity_detail(selected)


if __name__ == "__main__":
    main()
