"""Gera app/src/main/assets/covilha_stops.json com as paragens da Covilhã Mobilidade.

Fonte: API pública (não oficial) da Covilhã Mobilidade / Eleven Systems — a mesma que o
motor do Zé usa (data-engine/src/sources/covilha_api.py). Fica guardado na app como
"fotografia" para funcionar sem rede; voltar a correr isto se a rede mudar:

    python3 android/scripts/update_covilha_stops.py

Paragens com o mesmo nome a < 120 m (os dois sentidos da mesma rua) são juntas numa só.
Paragens sem nenhuma linha ativa ficam de fora.

Para cada linha guarda também o traçado (`path`, para desenhar no mapa) e a sequência de
paragens. O traçado vem do `shape` da API (polyline codificada); se não cobrir as paragens
da linha (algumas linhas trazem um shape incompleto), o percurso é pedido ao OSRM (público)
pelas ruas, passando pelas paragens; se o OSRM falhar, usa-se a sequência das paragens em linha reta.
"""
from __future__ import annotations

import json
import math
import time
import urllib.request
from pathlib import Path

BASE = "https://cov.elevensystems.pt/api/"
UA = "Mozilla/5.0 (compatible; ProjetoPDM-android/0.1)"
OUT = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "assets" / "covilha_stops.json"
MERGE_KM = 0.12

KEEP_UPPER = {"CP", "UBI", "EB", "EB1", "EB2", "EB23", "GNR", "PSP", "IPJ", "CTT", "ACT", "IP", "II", "III", "IV", "N", "S."}
LOWER = {"de", "da", "do", "das", "dos", "e", "a", "o"}


def get(path: str):
    req = urllib.request.Request(BASE + path, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=20) as r:
        return json.load(r)


def km(a, b) -> float:
    la1, lo1, la2, lo2 = map(math.radians, (a[0], a[1], b[0], b[1]))
    h = math.sin((la2 - la1) / 2) ** 2 + math.cos(la1) * math.cos(la2) * math.sin((lo2 - lo1) / 2) ** 2
    return 2 * 6371 * math.asin(math.sqrt(h))


def decode_polyline(encoded: str) -> list[tuple[float, float]]:
    """Polyline codificada (formato Google, precisão 1e-5) -> [(lat, lng), ...]."""
    points, idx, lat, lng = [], 0, 0, 0
    while idx < len(encoded):
        for which in (0, 1):
            shift = result = 0
            while True:
                b = ord(encoded[idx]) - 63
                idx += 1
                result |= (b & 0x1F) << shift
                shift += 5
                if b < 0x20:
                    break
            delta = ~(result >> 1) if result & 1 else result >> 1
            if which == 0:
                lat += delta
            else:
                lng += delta
        points.append((lat / 1e5, lng / 1e5))
    # tira pontos repetidos seguidos
    return [p for i, p in enumerate(points) if i == 0 or p != points[i - 1]]


OSRM = "https://router.project-osrm.org/route/v1/driving/"
OSRM_CHUNK = 40  # paragens por pedido (o demo público limita o tamanho do URL)


def road_route(stops: list[tuple[float, float]]) -> list[tuple[float, float]]:
    """Percurso pelas ruas através das paragens, por troços de OSRM_CHUNK. Falhou -> paragens em linha reta."""
    pts = [p for i, p in enumerate(stops) if i == 0 or p != stops[i - 1]]
    path: list[tuple[float, float]] = []
    for i in range(0, len(pts) - 1, OSRM_CHUNK - 1):
        chunk = pts[i:i + OSRM_CHUNK]
        coords = ";".join(f"{lng:.6f},{lat:.6f}" for lat, lng in chunk)
        try:
            req = urllib.request.Request(f"{OSRM}{coords}?overview=full&geometries=polyline", headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=30) as r:
                data = json.load(r)
            path += decode_polyline(data["routes"][0]["geometry"])
        except Exception as e:  # noqa: BLE001 - qualquer falha de rede/resposta: cai para linha reta
            print(f"    OSRM falhou ({e}); troço em linha reta")
            path += chunk
        time.sleep(1)
    return path


def shape_covers(shape: list[tuple[float, float]], stops: list[tuple[float, float]], max_km: float = 0.15) -> bool:
    if len(shape) < 2:
        return False
    far = sum(1 for s in stops if min(km(s, p) for p in shape) > max_km)
    return far <= max(1, len(stops) // 10)


def nice(name: str) -> str:
    words = []
    for i, w in enumerate(name.split()):
        core = w.strip("().,-")
        if core.upper() in KEEP_UPPER or any(ch.isdigit() for ch in core):
            words.append(w.upper())
        elif i > 0 and w.lower() in LOWER:
            words.append(w.lower())
        else:
            # capitaliza a primeira letra (também depois de "(")
            low = w.lower()
            idx = next((k for k, ch in enumerate(low) if ch.isalpha()), 0)
            words.append(low[:idx] + low[idx:idx + 1].upper() + low[idx + 1:])
    return " ".join(words)


def main() -> None:
    routes = [r for r in get("Routes") if r.get("isActive")]
    lines_by_stop: dict[str, set[str]] = {}
    details: dict[str, dict] = {}
    for r in routes:
        detail = get(f"Routes/{r['id']}")
        details[r["nameShort"]] = detail
        for s in detail.get("stops", []):
            lines_by_stop.setdefault(s["stage"]["id"], set()).add(r["nameShort"])
        time.sleep(0.3)

    order = {r["nameShort"]: i for i, r in enumerate(routes)}
    merged: list[dict] = []
    for s in get("Stops"):
        lines = lines_by_stop.get(s["id"])
        if not lines:
            continue
        pos = (s["position"]["lat"], s["position"]["lon"])
        name = nice(s["name"])
        twin = next((m for m in merged if m["name"] == name and km(pos, (m["lat"], m["lng"])) < MERGE_KM), None)
        if twin:
            n = twin.pop("_n")
            twin["lat"] = (twin["lat"] * n + pos[0]) / (n + 1)
            twin["lng"] = (twin["lng"] * n + pos[1]) / (n + 1)
            twin["_n"] = n + 1
            twin["ids"].append(s["id"])
            twin["lines"] = sorted(set(twin["lines"]) | lines, key=order.get)
        else:
            merged.append({"ids": [s["id"]], "name": name, "lat": pos[0], "lng": pos[1],
                           "lines": sorted(lines, key=order.get), "_n": 1})

    for m in merged:
        m.pop("_n")
        m["lat"] = round(m["lat"], 6)
        m["lng"] = round(m["lng"], 6)
    merged.sort(key=lambda m: m["name"])

    # id original da API -> id da paragem junta
    merged_id = {orig: m["ids"][0] for m in merged for orig in m["ids"]}
    out_routes = []
    for r in routes:
        seq = sorted(details[r["nameShort"]].get("stops", []), key=lambda s: s["sequence"])
        stop_pos = [(s["stage"]["position"]["lat"], s["stage"]["position"]["lon"]) for s in seq]
        stop_ids = []
        for s in seq:
            mid = merged_id.get(s["stage"]["id"])
            if mid and mid not in stop_ids:
                stop_ids.append(mid)
        shape = decode_polyline(details[r["nameShort"]].get("shape") or "")
        used_shape = shape_covers(shape, stop_pos)
        path = shape if used_shape else road_route(stop_pos)
        print(f"  linha {r['nameShort']:>5}: {len(stop_ids)} paragens, traçado {'shape' if used_shape else 'OSRM'} ({len(path)} pts)")
        out_routes.append({
            "code": r["nameShort"], "name": nice(r["name"]), "color": "#" + r["color"],
            "stops": stop_ids,
            "path": [[round(a, 5), round(b, 5)] for a, b in path],
        })

    out = {
        "source": "Covilhã Mobilidade (cov.elevensystems.pt)",
        "generated": time.strftime("%Y-%m-%d"),
        "routes": out_routes,
        "stops": merged,
    }
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"{len(merged)} paragens, {len(routes)} linhas -> {OUT}")


if __name__ == "__main__":
    main()
