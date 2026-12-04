from sources import cp_fares
from sources.covilha_pdf_schedules import _clean_time, _is_data_row


def test_clean_time_accepts_valid_and_drops_impossible_readings():
    assert _clean_time("08:30") == "08:30"
    assert _clean_time("▼07:05") == "07:05"
    assert _clean_time("-") is None
    assert _clean_time("23:93") is None  # OCR leu mal
    assert _clean_time("25:10") is None


def test_single_time_is_a_data_row_but_lone_dash_in_legend_is_not():
    assert _is_data_row(["Urb.", "Clarabóia", "07:40"])  # tabela de 1 viagem
    assert _is_data_row(["Paragem", "-", "-"])  # linha só com traços, mas tabela larga
    assert not _is_data_row(["A-U", "-", "Anual"])  # legenda do rodapé
    assert not _is_data_row(["E", "U"])


def test_official_cp_fares_for_covilha():
    # tabelas oficiais CP 2026 (Intercidades 2ª classe / Regional), bilhete simples inteiro
    assert cp_fares.lookup_fare("IC", "Lisboa Oriente", "Covilha") == 19.80
    assert cp_fares.lookup_fare("IC", "Covilha", "Guarda") == 5.05
    assert cp_fares.lookup_fare("R", "Lisboa Oriente", "Covilha") == 18.95
    assert cp_fares.lookup_fare("R", "Lisboa Santa Apolonia", "Covilha") == 19.20
    assert cp_fares.lookup_fare("IC", "Estacao Que Nao Existe", "Covilha") is None


def test_decorative_dash_does_not_erase_last_time():
    from sources.covilha_pdf_schedules import _extract_stop_row

    row = [
        {"text": "UBI - Polo IV", "x0": 10.0},
        {"text": "07:30", "x0": 100.0},
        {"text": "18:40", "x0": 200.0},
        {"text": "-", "x0": 203.0},  # traço decorativo à direita, mesma coluna
    ]
    name, times = _extract_stop_row(row, column_x=[100.0, 200.0], column_tolerance=15.0)
    assert times == ["07:30", "18:40"]
