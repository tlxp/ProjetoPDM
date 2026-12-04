from datetime import date

from sources.intercity_scraper import (
    day_type,
    describe_connection_only_origin,
    load_intercity_routes,
    load_stops,
)


def test_day_types():
    assert day_type(date(2026, 11, 2)) == "dias_uteis"  # segunda
    assert day_type(date(2026, 11, 5)) == "dias_uteis"  # quinta
    assert day_type(date(2026, 11, 6)) == "sexta"
    assert day_type(date(2026, 11, 7)) == "sabado"
    assert day_type(date(2026, 11, 8)) == "domingo"


def test_friday_has_more_trips_than_tuesday():
    assert len(load_intercity_routes(date(2026, 11, 6))) > len(load_intercity_routes(date(2026, 11, 3)))


def test_every_direct_origin_has_coordinates():
    stops = load_stops()
    assert {d.origin for d in load_intercity_routes(date(2026, 11, 6))} <= set(stops)


def test_after_midnight_arrival_has_positive_duration():
    assert all(d.duration_minutes > 0 for d in load_intercity_routes(date(2026, 11, 7)))


def test_connection_only_origin_message():
    msg = describe_connection_only_origin("A do Pinto")
    assert "Sem horário exato" in msg and "08:05" in msg
    assert describe_connection_only_origin("Inexistente") is None
