from models import RouteLeg
from pricing import SERRA_SHUTTLE_FARE, URBAN_BUS_FARE, URBAN_OPERATOR, estimate_price


def leg(mode, distance=0.0, line=None, operator=None, a="a", b="b"):
    return RouteLeg(mode=mode, from_stop=a, to_stop=b, departure_time="08:00", arrival_time="09:00",
                    line=line, operator=operator, distance_km=distance)


def test_walk_only_is_free():
    assert estimate_price([leg("WALK", 1.0)]) == 0.0


def test_urban_bus_charged_per_boarding():
    legs = [leg("BUS", 2, "12", URBAN_OPERATOR), leg("WALK", 0.2), leg("BUS", 3, "20", URBAN_OPERATOR)]
    assert estimate_price(legs) == round(2 * URBAN_BUS_FARE, 2)
    assert URBAN_BUS_FARE == 1.85  # tarifário 2026 da Covilhã Mobilidade


def test_serra_shuttle_has_its_own_fare_only_on_the_climb():
    assert estimate_price([leg("BUS", 10, "SERRA", URBAN_OPERATOR)]) == SERRA_SHUTTLE_FARE
    assert estimate_price([leg("BUS", 1, "SERRA", URBAN_OPERATOR)]) == URBAN_BUS_FARE


def test_official_cp_fares_are_used():
    assert estimate_price([leg("TRAIN", 235, "IC", "CP", "Lisboa Oriente", "Covilha")]) == 19.80
    assert estimate_price([leg("TRAIN", 40, "IC", "CP", "Covilha", "Guarda")]) == 5.05
    assert estimate_price([leg("TRAIN", 235, "R", "CP", "Lisboa Oriente", "Covilha")]) == 18.95  # Regional


def test_train_falls_back_to_per_km_for_unknown_pairs():
    price = estimate_price([leg("TRAIN", 100, "IC", "CP", "Estacao Desconhecida", "Outra")])
    assert 5 < price < 15


def test_train_has_minimum_fare():
    assert estimate_price([leg("TRAIN", 1, "R", "CP", "x", "y")]) == 1.5


def test_intercity_bus_by_distance():
    assert estimate_price([leg("BUS", 200, "FlixBus", "FlixBus")]) == 12.0
