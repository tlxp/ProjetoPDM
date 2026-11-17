"""CLI para testar o motor de rotas isoladamente, sem depender do backend.

Uso:
    python src/main.py --origin-lat 40.2845 --origin-lng -7.5130 \
                        --dest-lat 40.2775 --dest-lng -7.4961 --depart 08:30

`--depart` aceita "now", "HH:MM" ou "YYYY-MM-DDTHH:MM".
"""

import argparse
import json
import sys

from models import Coordinates
from routing_engine import find_routes


def main() -> None:
    parser = argparse.ArgumentParser(description="Calcula rotas entre dois pontos.")
    parser.add_argument("--origin-lat", type=float, required=True)
    parser.add_argument("--origin-lng", type=float, required=True)
    parser.add_argument("--dest-lat", type=float, required=True)
    parser.add_argument("--dest-lng", type=float, required=True)
    parser.add_argument("--depart", default="now", help='"now", "HH:MM" ou "YYYY-MM-DDTHH:MM"')
    args = parser.parse_args()

    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")

    origin = Coordinates(lat=args.origin_lat, lng=args.origin_lng)
    destination = Coordinates(lat=args.dest_lat, lng=args.dest_lng)

    options = find_routes(origin, destination, args.depart)
    print(json.dumps({"options": [o.to_dict() for o in options]}, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
