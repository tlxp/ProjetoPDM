"""PDFs de horários da CP (cp.pt/info/pt/w/horarios-comboios-pdf) que servem a Covilhã.

Dos 30 PDFs distintos da página (todos imagem, verificado por OCR em 2026-10-30)
só dois mencionam a Covilhã. Os comboios deles já vêm no feed GTFS (cp_gtfs.py) —
conferido um a um para os 15 comboios/dia (IC 540-545, R 5620/5621/5670/5674/5677/
5682-5685) — por isso os PDFs servem de validação e de referência humana.

- Linha da Beira Baixa: Lisboa - Entroncamento - Castelo Branco - Covilhã - Guarda - Vilar Formoso
- Linha da Beira Alta: Lisboa/Porto - Coimbra - Guarda - ramal Guarda-Covilhã
"""

from __future__ import annotations

from pathlib import Path

import requests

PDF_DIR = Path(__file__).resolve().parent.parent.parent / "data" / "cp" / "pdfs"
BASE_URL = "https://cp.pt/info/documents/d/cp/"
VALID_FROM = "2026-09-20"
COVILHA_PDFS = {
    "beira-baixa": "comboio-linha-beira-baixa-lisboa-covilha",
    "beira-alta": "comboio-linha-beira-alta-lisboa-guarda",
}


def download_covilha_pdfs() -> list[Path]:
    PDF_DIR.mkdir(parents=True, exist_ok=True)
    paths = []
    for slug in COVILHA_PDFS.values():
        path = PDF_DIR / f"{slug}.pdf"
        if not path.exists():
            r = requests.get(BASE_URL + slug, headers={"User-Agent": "Mozilla/5.0"}, timeout=60)
            r.raise_for_status()
            path.write_bytes(r.content)
        paths.append(path)
    return paths
