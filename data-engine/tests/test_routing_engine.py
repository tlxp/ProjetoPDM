from datetime import date, datetime

from models import Coordinates
from network import INTERCITY_BUS, TRAIN, URBAN_BUS, NetStop, Network, Trip
from routing_engine import Router, find_routes, format_time, parse_departure, walk_minutes

# Rede sintética: A --bus 1--> B   (B a ~55 m de C)   C --comboio--> D      E (isolada)
STOPS = {
    "A": (40.2800, -7.5300),
    "B": (40.2800, -7.4900),
    "C": (40.2805, -7.4900),
    "D": (40.5000, -7.2000),
    "E": (39.0000, -8.0000),
}


def make_network() -> Network:
    net = Network()
    for stop_id, (lat, lon) in STOPS.items():
        net.add_stop(NetStop(stop_id, f"Paragem {stop_id}", lat, lon))
    net.trips.append(Trip("bus-1", URBAN_BUS, "1", "Covilhã Mobilidade", ["A", "B"], [480, 490], [480, 490]))
    net.trips.append(Trip("bus-2", URBAN_BUS, "1", "Covilhã Mobilidade", ["A", "B"], [540, 550], [540, 550]))
    net.trips.append(Trip("train-1", TRAIN, "IC", "CP", ["C", "D"], [495, 560], [495, 560]))
    net.trips.append(Trip("train-2", TRAIN, "IC", "CP", ["C", "D"], [600, 665], [600, 665]))
    return net


def point(stop_id):
    lat, lon = STOPS[stop_id]
    return Coordinates(lat, lon)


def test_direct_ride_found():
    journeys = Router(make_network()).search([("A", 0)], [("B", 0)], 470)
    assert len(journeys) == 1
    assert journeys[0].arrival == 490
    assert journeys[0].start() == 480


def test_transfer_via_footpath():
    journeys = Router(make_network()).search([("A", 0)], [("D", 0)], 470)
    assert journeys[-1].arrival == 560  # bus 480-490, anda B->C, comboio 495-560
    rides = [s for s in journeys[-1].steps if s[0] == "ride"]
    assert [r[1].trip.id for r in rides] == ["bus-1", "train-1"]


def test_missed_connection_takes_next_train():
    journeys = Router(make_network()).search([("A", 0)], [("D", 0)], 495)  # perdeu o bus-1
    assert journeys[-1].arrival == 665  # bus-2 chega 550, comboio das 10:00


def test_transfer_buffer_is_respected():
    net = make_network()
    # comboio parte 1 min depois de o autocarro chegar: sem folga para transbordar
    net.trips[2] = Trip("train-1", TRAIN, "IC", "CP", ["C", "D"], [491, 556], [491, 556])
    journeys = Router(net).search([("A", 0)], [("D", 0)], 470)
    assert journeys[-1].arrival == 665


def test_kinds_filter_excludes_trains():
    assert Router(make_network()).search([("A", 0)], [("D", 0)], 470, frozenset({URBAN_BUS})) == []


def test_unreachable_destination():
    assert Router(make_network()).search([("A", 0)], [("E", 0)], 470) == []


def test_access_walk_delays_boarding():
    journeys = Router(make_network()).search([("A", 15)], [("B", 0)], 470)  # chega a A às 485: perde o das 480
    assert journeys[0].arrival == 550


def test_search_range_finds_later_departures():
    journeys = Router(make_network()).search_range([("A", 0)], [("D", 0)], 470, frozenset({URBAN_BUS, TRAIN}))
    assert {j.arrival for j in journeys} >= {560, 665}


def test_find_routes_returns_priced_options_with_contract_fields():
    options = find_routes(point("A"), point("D"), "07:50", router=Router(make_network()))
    assert options
    data = options[0].to_dict()
    assert set(data) == {"id", "priceEuros", "durationMinutes", "arrivalTime", "transfers", "legs"}
    assert data["transfers"] == 1
    assert data["priceEuros"] > 0
    modes = [leg["mode"] for leg in data["legs"]]
    assert "BUS" in modes and "TRAIN" in modes
    assert set(data["legs"][0]) == {"mode", "line", "fromStop", "toStop", "departureTime", "arrivalTime", "path"}


def test_find_routes_adds_walking_option_for_short_trips():
    options = find_routes(point("B"), point("C"), "08:00", router=Router(make_network()))
    assert any(len(o.legs) == 1 and o.legs[0].mode == "WALK" and o.price_euros == 0 for o in options)


def test_find_routes_empty_when_out_of_coverage():
    assert find_routes(Coordinates(38.0, -9.0), point("A"), "08:00", router=Router(make_network())) == []


def test_find_routes_never_more_than_three_options():
    assert len(find_routes(point("A"), point("D"), "06:00", router=Router(make_network()))) <= 3


def test_options_are_distinct():
    options = find_routes(point("A"), point("D"), "06:00", router=Router(make_network()))
    signatures = [tuple((leg.mode, leg.line, leg.departure_time) for leg in o.legs) for o in options]
    assert len(signatures) == len(set(signatures))


def test_intercity_trip_is_routable():
    net = make_network()
    net.trips.append(Trip("fx", INTERCITY_BUS, "FlixBus", "FlixBus", ["C", "D"], [500, 700], [500, 700]))
    journeys = Router(net).search([("C", 0)], [("D", 0)], 499, frozenset({INTERCITY_BUS}))
    assert journeys and journeys[0].arrival == 700


def test_parse_departure():
    now = datetime(2026, 10, 14, 9, 5)
    assert parse_departure("now", now) == (date(2026, 10, 14), 545)
    assert parse_departure("08:30", now) == (date(2026, 10, 14), 510)
    assert parse_departure("2026-10-20T07:15", now) == (date(2026, 10, 20), 435)


def test_format_time_wraps_past_midnight():
    assert format_time(25 * 60 + 5) == "01:05"


def test_walk_minutes_minimum_one():
    assert walk_minutes(1) == 1
    assert walk_minutes(750) > 10


def test_terminal_not_crowded_out_by_nearer_urban_stops():
    # 15 paragens urbanas mais perto do destino do que a estação de comboio: com o limite global de 12 a estação ficava de fora.
    net = Network()
    net.add_stop(NetStop("T", "Estação", 40.2900, -7.5000))
    net.add_stop(NetStop("Z", "Longe", 40.4000, -7.5000))
    net.trips.append(Trip("t1", TRAIN, "IC", "CP", ["Z", "T"], [480, 540], [480, 540]))
    for i in range(15):
        net.add_stop(NetStop(f"U{i}", f"Urbana {i}", 40.2800 + i * 0.0001, -7.5000))
        net.trips.append(Trip(f"u{i}", URBAN_BUS, "1", "Covilhã Mobilidade", [f"U{i}", "Z"], [480, 500], [480, 500]))
    ids = [stop_id for stop_id, _ in Router(net).nearby_stops(Coordinates(40.2800, -7.5000))]
    assert "T" in ids and sum(i.startswith("U") for i in ids) == 12


def test_dominated_option_is_dropped():
    from models import RouteLeg, RouteOption
    from routing_engine import _drop_dominated

    def option(oid, price, minutes, transfers):
        leg = RouteLeg("BUS", "A", "B", "10:00", "10:30")
        return RouteOption(oid, price, minutes, format_time(600 + minutes), transfers, [leg])

    walk, bus2, cheap_slow, copy = option("walk", 0.0, 35, 0), option("bus2", 3.7, 36, 2), option("cheap", 0.0, 50, 1), option("copy", 0.0, 35, 0)
    kept = [o.id for o in _drop_dominated([bus2, walk, cheap_slow, copy])]
    assert kept == ["walk"]  # bus2 e cheap_slow piores em tudo; copy é igual a walk (fica só uma)
    assert [o.id for o in _drop_dominated([option("fast", 5.0, 20, 1), option("cheap", 0.0, 50, 0)])] == ["fast", "cheap"]  # nenhuma domina a outra


def test_next_day_departures_only_when_nothing_today():
    net = make_network()
    # o mesmo autocarro no dia seguinte (a rede carrega o dia seguinte com +1440 min)
    net.trips.append(Trip("bus-next", URBAN_BUS, "1", "Covilhã Mobilidade", ["A", "B"], [1440 + 480, 1440 + 490], [1440 + 480, 1440 + 490]))
    router = Router(net)
    today = find_routes(point("A"), point("B"), "08:55", router=router)
    assert [o.arrival_time for o in today] == ["09:11"]  # só a de hoje, não a das 08:00 de amanhã
    nothing_today = find_routes(point("A"), point("B"), "09:30", router=router)
    assert [o.arrival_time for o in nothing_today] == ["08:11"]  # sem mais hoje: aparece a de amanhã
