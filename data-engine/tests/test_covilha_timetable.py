from datetime import date

from sources.covilha_pdf_schedules import LineSchedule
from sources.covilha_timetable import _monotonic, _plausible, build_line_trips, match_schedule_rows


def stage(i, name, lat, lon):
    return {"stage": {"id": str(i), "name": name, "position": {"lat": lat, "lon": lon}}}


# circuito: A B C D (ida) ... D C B A (volta); ~0,85 km entre paragens
ROUTE = [
    stage(1, "PARAGEM A", 40.280, -7.500), stage(2, "PARAGEM B", 40.280, -7.490),
    stage(3, "PARAGEM C", 40.280, -7.480), stage(4, "PARAGEM D", 40.280, -7.470),
    stage(5, "PARAGEM D", 40.281, -7.470), stage(6, "PARAGEM C", 40.281, -7.480),
    stage(7, "PARAGEM B", 40.281, -7.490), stage(8, "PARAGEM A", 40.281, -7.500),
]


def schedule(direction, stops, times, headers=None):
    return LineSchedule(
        line_id="X", line_name_short="X", direction=direction,
        day_type_headers=headers or ["A-U"] * len(times[0]), stops=stops, times=times,
    )


def test_matching_distinguishes_direction_by_position():
    ida = schedule("Ida", ["Paragem A", "Paragem D"], [["08:00"], ["08:10"]])
    volta = schedule("Volta", ["Paragem D", "Paragem A"], [["08:20"], ["08:30"]])
    ida_rows, pos = match_schedule_rows(ida, ROUTE)
    volta_rows, _ = match_schedule_rows(volta, ROUTE, start=pos)
    assert ida_rows == [0, 3]
    assert volta_rows == [4, 7]


def test_matching_drops_unknown_names():
    sched = schedule("Ida", ["Paragem B", "Nome totalmente diferente"], [["08:00"], ["08:05"]])
    rows, _ = match_schedule_rows(sched, ROUTE)
    assert rows == [1, None]


def test_monotonic_drops_out_of_order_and_handles_midnight():
    assert _monotonic([(0, 600), (1, 590), (2, 610)]) == [(0, 600), (2, 610)]
    assert _monotonic([(0, 23 * 60 + 50), (1, 10)]) == [(0, 23 * 60 + 50), (1, 24 * 60 + 10)]


def test_plausible_drops_teleporting_points():
    # A->D são ~2,5 km: em 1 min é impossível, em 10 min (15 km/h) é normal
    assert _plausible([(0, 480), (3, 481)], ROUTE) == [(0, 480)]
    assert _plausible([(0, 480), (3, 490)], ROUTE) == [(0, 480), (3, 490)]


def test_build_trips_interpolates_untimed_stops_and_filters_by_day():
    sched = schedule("Ida", ["Paragem A", "Paragem D"], [["08:00", "09:00"], ["08:12", "09:12"]], headers=["A-U", "A-DF"])
    wednesday, sunday = date(2026, 10, 14), date(2026, 10, 18)

    trips = build_line_trips("X", [sched], ROUTE, wednesday)
    assert len(trips) == 1  # só a coluna A-U
    indices, times = trips[0]
    assert indices == [0, 1, 2, 3]  # B e C foram interpoladas
    assert times == [480, 484, 488, 492]

    assert len(build_line_trips("X", [sched], ROUTE, sunday)) == 1  # só a A-DF


def test_build_trips_interpolates_matched_stop_without_time():
    sched = schedule(
        "Ida",
        ["Paragem A", "Paragem B", "Paragem D"],
        [["08:00"], [None], ["08:12"]],
    )

    trips = build_line_trips("X", [sched], ROUTE, date(2026, 10, 14))

    assert len(trips) == 1
    indices, times = trips[0]
    assert indices == [0, 1, 2, 3]
    assert times == [480, 484, 488, 492]


def test_matching_does_not_confuse_stop_name_with_longer_name():
    route = [
        stage(1, "BAIXO SERRA SHOPPING", 40.280, -7.500),
    ]

    sched = schedule(
        "Ida",
        ["Serra Shopping"],
        [["08:00"]],
    )

    rows, _ = match_schedule_rows(sched, route)

    assert rows == [None]
