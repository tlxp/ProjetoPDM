"""Descarrega e prepara todos os dados de uma vez (para uma máquina nova ou
para atualizar tudo): paragens/linhas da Covilhã Mobilidade, PDFs de horário,
feed GTFS da CP e a cache dos horários extraídos dos PDFs (OCR, ~3 min).

Uso:
    python src/bootstrap.py            # só o que falta
    python src/bootstrap.py --refresh  # volta a descarregar tudo
"""

import argparse
import sys

from sources import covilha_api, cp_gtfs, cp_pdfs
from sources.covilha_pdf_schedules import download_all_schedule_pdfs, load_all_schedules


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--refresh", action="store_true", help="ignora as caches e descarrega tudo de novo")
    args = parser.parse_args()
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")

    stops = covilha_api.get_stops()
    routes = covilha_api.get_routes()
    covilha_api._save_json([s.__dict__ for s in stops], "stops.json")
    covilha_api._save_json([r.__dict__ for r in routes], "routes.json")
    covilha_api._save_json(covilha_api.get_schedule_pdfs(), "schedule_pdfs.json")
    print(f"Covilhã Mobilidade: {len(stops)} paragens, {len(routes)} linhas")

    details = covilha_api.load_route_details(force_refresh=args.refresh)
    print(f"Traçados e sequências de paragens: {len(details)} linhas")

    pdfs = download_all_schedule_pdfs()
    print(f"PDFs de horário: {len(pdfs)}")

    if args.refresh or not cp_gtfs.CACHED_ZIP_PATH.exists():
        cp_gtfs.download_cp_feed()
    print(f"Feed GTFS da CP: {cp_gtfs.CACHED_ZIP_PATH}")

    print(f"PDFs de horário da CP (Beira Baixa/Alta): {len(cp_pdfs.download_covilha_pdfs())}")

    print("A extrair horários dos PDFs (OCR, pode demorar uns minutos)...")
    schedules = load_all_schedules(force_refresh=args.refresh)
    for line, items in schedules.items():
        summary = ", ".join(f"{s.direction or 'circular'}: {len(s.stops)} paragens x {len(s.day_type_headers)} viagens" for s in items)
        print(f"  {line:>6}  {summary or 'SEM DADOS (PDF ilegível)'}")


if __name__ == "__main__":
    main()
