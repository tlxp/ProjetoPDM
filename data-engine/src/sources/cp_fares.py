"""Tarifário oficial da CP para a Linha da Beira Baixa (Lisboa - Covilhã - Guarda).

A CP publica as tabelas de preços em PDF (cp.pt/info/w/precos-comboios-pdf), uma
por serviço. Este módulo transforma as duas que servem a Covilhã numa tabela
compacta (`cp_fares.json`, guardada no repositório) para o `pricing.py` usar:

- Intercidades (IC): bilhete simples ida, inteiro, **2ª classe**
- Regional (R/IR): bilhete simples ida, inteiro

Cada PDF é uma sequência de blocos "origem -> todas as estações seguintes" — a
coluna da origem vem rodada e ilegível, por isso a origem de cada bloco
deduz-se da ordem das estações (o bloco que começa em X tem como origem a
estação imediatamente antes de X na linha).

Preços válidos a partir de 01/01/2026 — voltar a correr `python src/sources/cp_fares.py`
quando a CP publicar novas tabelas.
"""

from __future__ import annotations

import json
import re
import sys
import tempfile
import unicodedata
from pathlib import Path

import pdfplumber
import requests

FARES_PATH = Path(__file__).parent / "cp_fares.json"
VALID_FROM = "2026-01-01"
SOURCES = {
    "IC": "https://www.cp.pt/info/documents/d/cp/precos-intercidades-lisboa-covilha-guarda",
    "R": "https://www.cp.pt/info/documents/d/cp/precos-regional-lisboa-covilha-guarda",
}
# índice da célula com o preço de ida inteiro (IC: 2ª classe)
PRICE_COLUMN = {"IC": 3, "R": 2}
FIRST_ORIGIN = {"IC": "lisboa", "R": "lisboa"}
HEADERS = {"User-Agent": "Mozilla/5.0 (compatible; ProjetoPDM-data-engine/0.1)"}

_price_re = re.compile(r"(\d+),(\d{2})\s*€")


def normalize_station(name: str) -> str:
    text = unicodedata.normalize("NFD", name.lower())
    text = "".join(c for c in text if c.isalnum() or c == " ")
    text = re.sub(r"\s+", " ", text).strip()
    # as tabelas partem de Lisboa Santa Apolónia; as outras estações de Lisboa
    # (menos o Oriente, que tem preço próprio no Regional) tratam-se como a mesma
    return re.sub(r"^lisboa (santa apolonia|sta apolonia|rossio|campolide|entrecampos)$", "lisboa", text)


def _parse_price(cell: str | None) -> float | None:
    match = _price_re.search(cell or "")
    return int(match.group(1)) + int(match.group(2)) / 100 if match else None


def parse_fare_pdf(pdf_path: Path, service: str) -> dict[str, float]:
    """{"origem|destino": preço} — por estação normalizada, nos dois sentidos."""
    rows: list[tuple[str, float]] = []
    with pdfplumber.open(pdf_path) as pdf:
        for page in pdf.pages:
            for table in page.extract_tables():
                for row in table:
                    cells = [c for c in row]
                    if len(cells) < 4 or cells[1] is None:
                        continue
                    destination = " ".join(cells[1].split())
                    price = _parse_price(cells[PRICE_COLUMN[service]])
                    if price is None or not destination:
                        continue
                    rows.append((destination, price))

    # linha = ordem das estações do 1º bloco (origem = Lisboa)
    order = [FIRST_ORIGIN[service]]
    seen: set[str] = set()
    seen.add(FIRST_ORIGIN[service])
    for destination, _ in rows:
        key = normalize_station(destination)
        if key in seen:
            break
        seen.add(key)
        order.append(key)

    index = {station: i for i, station in enumerate(order)}
    fares: dict[str, float] = {}
    origin_idx = 0
    previous_idx = -1
    for destination, price in rows:
        key = normalize_station(destination)
        if key not in index:
            continue
        dest_idx = index[key]
        if dest_idx <= previous_idx:  # começou um novo bloco: origem = estação anterior à 1ª do bloco
            origin_idx = dest_idx - 1
        previous_idx = dest_idx
        if origin_idx < 0:
            continue
        origin = order[origin_idx]
        fares[f"{origin}|{key}"] = price
        fares[f"{key}|{origin}"] = price
    return fares


def build_fares_json() -> dict:
    tables = {}
    with tempfile.TemporaryDirectory() as tmp:
        for service, url in SOURCES.items():
            response = requests.get(url, headers=HEADERS, timeout=60)
            response.raise_for_status()
            path = Path(tmp) / f"{service}.pdf"
            path.write_bytes(response.content)
            tables[service] = parse_fare_pdf(path, service)
    return {"valid_from": VALID_FROM, "sources": SOURCES, "fares": tables}


_cache: dict | None = None


def lookup_fare(service: str, origin_name: str, destination_name: str) -> float | None:
    """Preço de ida (inteiro; IC em 2ª classe) entre duas estações, ou None se a
    tabela não tiver esse par. `service` é "IC" (Intercidades) ou "R" (Regional)."""
    global _cache
    if _cache is None:
        _cache = json.loads(FARES_PATH.read_text(encoding="utf-8")) if FARES_PATH.exists() else {"fares": {}}
    table = _cache["fares"].get(service, {})
    origin, destination = normalize_station(origin_name), normalize_station(destination_name)
    price = table.get(f"{origin}|{destination}")
    if price is None:  # Intercidades: a tabela de Lisboa não distingue o Oriente
        origin = "lisboa" if origin == "lisboa oriente" else origin
        destination = "lisboa" if destination == "lisboa oriente" else destination
        price = table.get(f"{origin}|{destination}")
    return price


if __name__ == "__main__":
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    data = build_fares_json()
    FARES_PATH.write_text(json.dumps(data, ensure_ascii=False, indent=1, sort_keys=True), encoding="utf-8")
    for service, table in data["fares"].items():
        print(f"{service}: {len(table) // 2} pares de estações")
    for service, a, b in [("IC", "Lisboa Oriente", "Covilhã"), ("IC", "Covilhã", "Guarda"), ("R", "Lisboa Santa Apolonia", "Covilhã"), ("R", "Lisboa Oriente", "Covilhã"), ("R", "Covilhã", "Guarda"), ("R", "Fundão", "Covilhã")]:
        print(service, a, "->", b, data["fares"][service].get(f"{normalize_station(a)}|{normalize_station(b)}"))
