"""Calendário português: feriados nacionais e período letivo (aproximado).

Os horários da Covilhã Mobilidade têm colunas por tipo de dia — U (dias úteis),
S (sábados), DF (domingos e feriados) — e por calendário — A (todo o ano),
E (período escolar), FE (férias escolares). Para saber que colunas circulam
num dia concreto é preciso classificar esse dia.
"""

from __future__ import annotations

from datetime import date, timedelta


def easter(year: int) -> date:
    """Domingo de Páscoa (algoritmo gregoriano anónimo)."""
    a = year % 19
    b, c = divmod(year, 100)
    d, e = divmod(b, 4)
    f = (b + 8) // 25
    g = (b - f + 1) // 3
    h = (19 * a + b - d - g + 15) % 30
    i, k = divmod(c, 4)
    l = (32 + 2 * e + 2 * i - h - k) % 7
    m = (a + 11 * h + 22 * l) // 451
    month, day = divmod(h + l - 7 * m + 114, 31)
    return date(year, month, day + 1)


def national_holidays(year: int) -> set[date]:
    pascoa = easter(year)
    return {
        date(year, 1, 1),
        pascoa - timedelta(days=2),  # Sexta-feira Santa
        pascoa,
        date(year, 4, 25),
        date(year, 5, 1),
        pascoa + timedelta(days=60),  # Corpo de Deus
        date(year, 6, 10),
        date(year, 8, 15),
        date(year, 10, 5),
        date(year, 11, 1),
        date(year, 12, 1),
        date(year, 12, 8),
        date(year, 12, 25),
    }


# Feriado municipal da Covilhã: 20 de outubro (segundo a Wikipédia; não confirmado
# no site da Câmara). Assume-se que os autocarros fazem o horário de feriado.
MUNICIPAL_HOLIDAY = (10, 20)

# Anos letivos oficiais (Continente) — Despacho n.º 10430/2026 segundo a imprensa;
# conferir no Diário da República. Interrupções: Natal, Carnaval e Páscoa. O fim das
# aulas varia por ano de escolaridade (4, 11 e 30 de junho) — usa-se o do meio.
SCHOOL_YEARS = [
    {
        "start": date(2026, 9, 14),
        "end": date(2027, 6, 11),
        "breaks": [
            (date(2026, 12, 16), date(2027, 1, 1)),
            (date(2027, 2, 8), date(2027, 2, 10)),
            (date(2027, 3, 22), date(2027, 4, 2)),
        ],
    },
]


def day_kind(on_date: date) -> str:
    """"U" (dia útil), "S" (sábado) ou "DF" (domingo/feriado)."""
    is_holiday = on_date in national_holidays(on_date.year) or (on_date.month, on_date.day) == MUNICIPAL_HOLIDAY
    if is_holiday or on_date.weekday() == 6:
        return "DF"
    if on_date.weekday() == 5:
        return "S"
    return "U"


def is_school_term(on_date: date) -> bool:
    """Período escolar. Usa o calendário oficial dos anos em `SCHOOL_YEARS`; para
    os restantes aproxima: meados de setembro a meados de junho, sem as pausas do
    Natal, Carnaval e Páscoa (o calendário oficial muda todos os anos)."""
    for school_year in SCHOOL_YEARS:
        if school_year["start"] <= on_date <= school_year["end"]:
            return not any(start <= on_date <= end for start, end in school_year["breaks"])
    year = on_date.year
    if not (date(year, 9, 15) <= on_date or on_date <= date(year, 6, 15)):
        return False
    if on_date >= date(year, 12, 18) or on_date <= date(year, 1, 3):
        return False
    pascoa = easter(year)
    if pascoa - timedelta(days=9) <= on_date <= pascoa + timedelta(days=1):
        return False
    carnaval = pascoa - timedelta(days=47)
    if carnaval - timedelta(days=1) <= on_date <= carnaval:
        return False
    return True


def column_runs_on(header: str, on_date: date) -> bool:
    """Se uma coluna de horário com este cabeçalho ("A-U", "FE-S", "Todos os
    dias"...) circula em `on_date`. Cabeçalhos ilegíveis (com "?", erro de OCR)
    não circulam — preferimos perder uma viagem a inventar uma."""
    header = header.strip()
    if header.lower().startswith("todos"):
        return True
    if "-" not in header or "?" in header:
        return False
    calendar, kind = header.split("-", 1)
    if kind != day_kind(on_date):
        return False
    if calendar == "A":
        return True
    if calendar == "E":
        return is_school_term(on_date)
    if calendar == "FE":
        return not is_school_term(on_date)
    return False
