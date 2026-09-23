"""CLI para testar o motor de rotas isoladamente, sem depender do backend.

Uso:
    python src/main.py --origin-lat 38.7444 --origin-lng -9.1394 \
                        --dest-lat 38.7255 --dest-lng -9.1500
"""

import argparse
import json

from models import Coordinates
from routing_engine import find_routes


def main() -> None:
    parser = argparse.ArgumentParser(description="Calcula rotas entre dois pontos.")
    parser.add_argument("--origin-lat", type=float, required=True)
    parser.add_argument("--origin-lng", type=float, required=True)
    parser.add_argument("--dest-lat", type=float, required=True)
    parser.add_argument("--dest-lng", type=float, required=True)
    args = parser.parse_args()

    origin = Coordinates(lat=args.origin_lat, lng=args.origin_lng)
    destination = Coordinates(lat=args.dest_lat, lng=args.dest_lng)

    options = find_routes(origin, destination)
    print(json.dumps({"options": [o.to_dict() for o in options]}, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
