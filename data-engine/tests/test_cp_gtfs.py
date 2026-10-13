from datetime import date

import pandas as pd

from network import TRAIN, Network
from sources import cp_gtfs


def tables():
    return {
        "stops": pd.DataFrame({
            "stop_id": ["1", "2", "3"], "stop_name": ["Lisboa", "Covilha", "Guarda"],
            "stop_lat": [38.7, 40.27, 40.55], "stop_lon": [-9.1, -7.49, -7.23],
        }),
        "routes": pd.DataFrame({"route_id": ["r1"], "route_short_name": ["IC"]}),
        "trips": pd.DataFrame({
            "trip_id": ["t-week", "t-sun", "t-other"], "route_id": ["r1"] * 3,
            "service_id": ["WEEK", "SUN", "WEEK"],
        }),
        "stop_times": pd.DataFrame({
            "trip_id": ["t-week"] * 3 + ["t-sun"] * 2 + ["t-other"] * 2,
            "stop_id": ["1", "2", "3", "2", "3", "1", "3"],
            "stop_sequence": [1, 2, 3, 1, 2, 1, 2],
            "arrival_time": ["08:00:00", "11:30:00", "25:10:00", "09:00:00", "10:00:00", "07:00:00", "08:00:00"],
            "departure_time": ["08:00:00", "11:35:00", "25:10:00", "09:00:00", "10:00:00", "07:00:00", "08:00:00"],
        }),
        "calendar": pd.DataFrame({
            "service_id": ["WEEK", "SUN"],
            **{d: [1, 0] for d in cp_gtfs.WEEKDAY_COLUMNS[:5]},
            "saturday": [0, 0], "sunday": [0, 1],
            "start_date": [20260101] * 2, "end_date": [20261231] * 2,
        }),
        "calendar_dates": pd.DataFrame({"service_id": ["WEEK"], "date": [20261225], "exception_type": [2]}),
    }


def test_active_services_by_weekday_and_exceptions():
    t = tables()
    assert cp_gtfs.get_active_service_ids(t, date(2026, 10, 14)) == {"WEEK"}
    assert cp_gtfs.get_active_service_ids(t, date(2026, 10, 18)) == {"SUN"}
    assert cp_gtfs.get_active_service_ids(t, date(2026, 12, 25)) == set()


def test_add_train_trips_uses_active_trips_through_covilha_only():
    net = Network()
    cp_gtfs.add_train_trips(net, tables(), date(2026, 10, 14), shift=0)
    assert [t.id for t in net.trips] == ["cp:t-week:2026-10-14"]  # t-other não passa pela Covilhã
    trip = net.trips[0]
    assert trip.kind == TRAIN and trip.line == "IC"
    assert trip.arrivals == [480, 690, 25 * 60 + 10]  # horas > 24h preservadas
    assert trip.departures[1] == 695
    assert "cp:2" in net.stops


def test_shift_moves_trips_to_adjacent_day():
    net = Network()
    cp_gtfs.add_train_trips(net, tables(), date(2026, 10, 14), shift=1440)
    assert net.trips[0].arrivals[0] == 1440 + 480
