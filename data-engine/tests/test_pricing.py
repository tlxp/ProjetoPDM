from models import RouteLeg
from pricing import URBAN_BUS_FARE, URBAN_OPERATOR, estimate_price


def leg(mode, distance=0.0, line=None, operator=None):
    return RouteLeg(mode=mode, from_stop="a", to_stop="b", departure_time="08:00", arrival_time="09:00",
                    line=line, operator=operator, distance_km=distance)


def test_walk_only_is_free():
    assert estimate_price([leg("WALK", 1.0)]) == 0.0


def test_urban_bus_charged_once_even_with_transfer():
    legs = [leg("BUS", 2, "12", URBAN_OPERATOR), leg("WALK", 0.2), leg("BUS", 3, "20", URBAN_OPERATOR)]
    assert estimate_price(legs) == URBAN_BUS_FARE


def test_train_price_scales_with_distance_and_class():
    short = estimate_price([leg("TRAIN", 20, "R", "CP")])
    long_ic = estimate_price([leg("TRAIN", 235, "IC", "CP")])
    assert short < long_ic
    assert 15 < long_ic < 25  # calibrado com ~19,80 EUR Lisboa-Covilhã (2ª classe)


def test_train_has_minimum_fare():
    assert estimate_price([leg("TRAIN", 1, "R", "CP")]) == 1.5


def test_intercity_bus_by_distance():
    assert estimate_price([leg("BUS", 200, "FlixBus", "FlixBus")]) == 12.0


def test_price_is_rounded_to_5_cents():
    price = estimate_price([leg("TRAIN", 37.3, "IC", "CP")])
    assert abs(price * 20 - round(price * 20)) < 1e-9
