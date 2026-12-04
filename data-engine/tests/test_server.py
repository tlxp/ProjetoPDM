import pytest

import server
from models import RouteLeg, RouteOption


def option(option_id, price, duration, depart="08:00"):
    leg = RouteLeg(mode="BUS", from_stop="a", to_stop="b", departure_time=depart, arrival_time="09:00")
    return RouteOption(id=option_id, price_euros=price, duration_minutes=duration, arrival_time="09:00", transfers=0, legs=[leg])


BODY = {"origin": {"lat": 40.27, "lng": -7.49}, "destination": {"lat": 40.28, "lng": -7.5}}


@pytest.fixture
def fake_engine(monkeypatch):
    monkeypatch.setattr(server, "find_routes", lambda *a, **k: [option("slow-cheap", 1.0, 60), option("fast-dear", 9.0, 20)])


def test_sorts_by_requested_criterion(fake_engine):
    assert [o["id"] for o in server.handle_rotas({**BODY, "sortBy": "DURATION"})["options"]] == ["fast-dear", "slow-cheap"]
    assert [o["id"] for o in server.handle_rotas({**BODY, "sortBy": "PRICE"})["options"]] == ["slow-cheap", "fast-dear"]


def test_default_sort_is_duration(fake_engine):
    assert server.handle_rotas(BODY)["options"][0]["id"] == "fast-dear"


@pytest.mark.parametrize(
    "body",
    [
        {},
        {"origin": {"lat": 40, "lng": -7}},
        {**BODY, "origin": {"lat": "x", "lng": 1}},
        {**BODY, "origin": {"lat": 100, "lng": 1}},
        {**BODY, "sortBy": "NOPE"},
        {**BODY, "departureTime": "banana"},
    ],
)
def test_invalid_requests_are_rejected(body, fake_engine):
    with pytest.raises(server.BadRequest):
        server.handle_rotas(body)
