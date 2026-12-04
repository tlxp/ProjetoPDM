from datetime import date

from calendar_pt import column_runs_on, day_kind, easter, is_school_term, national_holidays


def test_easter_known_dates():
    assert easter(2026) == date(2026, 4, 5)
    assert easter(2025) == date(2025, 4, 20)


def test_holidays_include_movable_ones():
    assert date(2026, 4, 3) in national_holidays(2026)  # Sexta-feira Santa
    assert date(2026, 6, 4) in national_holidays(2026)  # Corpo de Deus
    assert date(2026, 12, 25) in national_holidays(2026)


def test_day_kind():
    assert day_kind(date(2026, 10, 14)) == "U"  # quarta
    assert day_kind(date(2026, 10, 17)) == "S"
    assert day_kind(date(2026, 10, 18)) == "DF"
    assert day_kind(date(2026, 10, 5)) == "DF"  # feriado numa segunda
    assert day_kind(date(2026, 12, 25)) == "DF"


def test_school_term():
    assert is_school_term(date(2026, 10, 14))
    assert not is_school_term(date(2026, 8, 10))
    assert not is_school_term(date(2026, 12, 24))
    assert not is_school_term(date(2026, 4, 1))  # pausa da Páscoa


def test_municipal_holiday_counts_as_sunday_schedule():
    assert day_kind(date(2026, 10, 20)) == "DF"  # terça


def test_official_school_year_2026_27():
    assert not is_school_term(date(2026, 9, 10))
    assert is_school_term(date(2026, 9, 15))
    assert not is_school_term(date(2026, 12, 18))
    assert is_school_term(date(2027, 1, 5))
    assert not is_school_term(date(2027, 2, 9))  # Carnaval
    assert not is_school_term(date(2027, 3, 30))  # Páscoa
    assert is_school_term(date(2027, 4, 6))
    assert not is_school_term(date(2027, 6, 20))


def test_column_runs_on():
    wednesday, saturday, sunday = date(2026, 10, 14), date(2026, 10, 17), date(2026, 10, 18)
    assert column_runs_on("A-U", wednesday)
    assert not column_runs_on("A-U", saturday)
    assert column_runs_on("A-S", saturday)
    assert column_runs_on("A-DF", sunday)
    assert column_runs_on("E-U", wednesday) and not column_runs_on("FE-U", wednesday)
    assert column_runs_on("FE-U", date(2026, 8, 12)) and not column_runs_on("E-U", date(2026, 8, 12))
    assert column_runs_on("Todos os dias", sunday)


def test_unreadable_headers_do_not_run():
    assert not column_runs_on("A-?", date(2026, 10, 14))
    assert not column_runs_on("?-U", date(2026, 10, 14))
