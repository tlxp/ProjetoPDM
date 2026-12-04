"""Testes com os dados reais (cache em data/). Ignorados se ainda não foram
descarregados — correr `python src/bootstrap.py` primeiro."""

from datetime import date

import pytest

from models import Coordinates
from network import build_network
from routing_engine import Router, find_routes
from sources import covilha_api, cp_gtfs
from sources.covilha_pdf_schedules import SCHEDULES_CACHE

pytestmark = pytest.mark.skipif(
    not (
        SCHEDULES_CACHE.exists()
        and cp_gtfs.CACHED_ZIP_PATH.exists()
        and (covilha_api.DATA_DIR / "route_details.json").exists()
    ),
    reason="dados não descarregados (python src/bootstrap.py)",
)

STATION = Coordinates(40.2775, -7.4961)
LISBON_ORIENTE = Coordinates(38.7678, -9.0991)
DAY = date(2026, 10, 14)  # quarta-feira, período escolar


@pytest.fixture(scope="module")
def router():
    return Router(build_network(DAY))


def test_network_has_all_three_sources(router):
    assert {t.kind for t in router.network.trips} == {"urban_bus", "train", "intercity_bus"}


def test_urban_trips_have_increasing_times(router):
    urban = [t for t in router.network.trips if t.kind == "urban_bus"]
    assert urban
    for trip in urban:
        assert trip.arrivals == sorted(trip.arrivals)
        assert trip.arrivals[-1] > trip.arrivals[0]


def test_covilha_to_lisbon_by_train(router):
    options = find_routes(STATION, LISBON_ORIENTE, "08:00", router=router)
    assert options
    assert any(leg.mode == "TRAIN" for leg in options[0].legs)
    assert 10 < options[0].price_euros < 30


def test_porto_to_covilha_by_rede_expressos(router):
    options = find_routes(Coordinates(41.1486, -8.5854), STATION, "09:00", router=router)
    assert any(leg.line == "Rede Expressos" for o in options for leg in o.legs)


def test_urban_trip_inside_covilha(router):
    options = find_routes(Coordinates(40.2768, -7.5083), STATION, "09:00", router=router)
    assert options
    assert all(o.duration_minutes < 60 for o in options)
