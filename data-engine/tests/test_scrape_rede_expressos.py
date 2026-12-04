import datetime as dt
import json
from pathlib import Path

import pytest

import scrape_rede_expressos as s

FIXTURE = Path(s.__file__).parent / "one_way_guarda_covilha_2026-12-07.json"


@pytest.fixture
def resp():
    return json.loads(FIXTURE.read_text(encoding="utf-8"))


def test_parse_directs_skips_transfers_and_dedupes(resp):
    trips = s.parse_directs(resp)
    assert len(resp["outgoingSchedules"]) == 28
    assert len(trips) == 26  # -1 com ligação, -1 reforço 20:25 repetido
    assert ("20:25", "21:00") in trips
    assert ("23:55", "00:30") in trips  # chegada após meia-noite fica HH:MM
    assert ("08:10", "17:15") not in trips


def test_build_origin_merges_days_and_sorts():
    out = s.build_origin({"dias_uteis": {("10:00", "10:35")}, "sexta": {("10:00", "10:35"), ("09:00", "09:35")}})
    assert out == [
        {"partida": "09:00", "chegada": "09:35", "dias": ["sexta"]},
        {"partida": "10:00", "chegada": "10:35", "dias": ["dias_uteis", "sexta"]},
    ]


def test_next_dates_2026_12_04():
    assert s.next_dates(dt.date(2026, 12, 4)) == {
        "dias_uteis": "2026-12-07", "sexta": "2026-12-11", "sabado": "2026-12-05", "domingo": "2026-12-06"}


def test_parse_stops_pt_only_and_unescapes():
    js = r'x{"id":"1","name":"Covilh\xe3","country":"PT","parentId":""},{"id":"2","name":"Vigo","country":"ES","parentId":""}'
    assert s.parse_stops(js) == {"Covilhã": "1"}


def test_diff_and_check_drop():
    old = {"A": [{"partida": "1", "chegada": "2", "dias": ["sexta"]}]}
    new = {"A": [{"partida": "3", "chegada": "4", "dias": ["sexta"]}]}
    assert s.diff(old, new) == ([("A", "3", "4", ("sexta",))], [("A", "1", "2", ("sexta",))])
    s.check_drop(10, 8)
    with pytest.raises(RuntimeError):
        s.check_drop(10, 7)
