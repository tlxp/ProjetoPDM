"""Motor de cálculo de rotas multimodal.

Duas abordagens possíveis (ver plano do MVP):
1. OpenTripPlanner (recomendado) — recebe os feeds GTFS e devolve rotas com
   transbordos já calculados; este módulo passaria a ser apenas um cliente
   HTTP para o OTP.
2. Grafo próprio + Dijkstra — mais trabalho, mas sem dependências externas.
   Esqueleto abaixo assume esta segunda abordagem, sobre 2-3 linhas fixas.

find_routes() é o ponto de entrada usado pela API do Diogo (via backend/src/controllers/rotasController.ts).
"""

from dataclasses import dataclass, field
import heapq

from models import Coordinates, RouteLeg, RouteOption
from pricing import estimate_price


@dataclass
class Edge:
    to_stop_id: str
    mode: str
    line: str | None
    duration_minutes: int


@dataclass
class Graph:
    edges: dict[str, list[Edge]] = field(default_factory=dict)

    def add_edge(self, from_stop_id: str, edge: Edge) -> None:
        self.edges.setdefault(from_stop_id, []).append(edge)


def shortest_path(graph: Graph, origin_stop_id: str, destination_stop_id: str) -> list[Edge]:
    """Dijkstra simples sobre o grafo de paragens, minimizando duração total.

    TODO(Zé): popular o Graph a partir dos dados GTFS importados (import_gtfs.py)
    em vez de um grafo vazio/mock.
    """
    distances = {origin_stop_id: 0}
    previous: dict[str, tuple[str, Edge]] = {}
    queue = [(0, origin_stop_id)]
    visited = set()

    while queue:
        dist, current = heapq.heappop(queue)
        if current in visited:
            continue
        visited.add(current)

        if current == destination_stop_id:
            break

        for edge in graph.edges.get(current, []):
            new_dist = dist + edge.duration_minutes
            if new_dist < distances.get(edge.to_stop_id, float("inf")):
                distances[edge.to_stop_id] = new_dist
                previous[edge.to_stop_id] = (current, edge)
                heapq.heappush(queue, (new_dist, edge.to_stop_id))

    if destination_stop_id not in previous and origin_stop_id != destination_stop_id:
        return []

    path: list[Edge] = []
    node = destination_stop_id
    while node in previous:
        prev_node, edge = previous[node]
        path.append(edge)
        node = prev_node
    path.reverse()
    return path


def find_routes(
    origin: Coordinates,
    destination: Coordinates,
    departure_time: str = "now",
) -> list[RouteOption]:
    """Ponto de entrada principal: dado (origem, destino, hora), devolve as
    opções de rota possíveis, já com preço estimado.

    TODO(Zé):
    - Mapear origin/destination (coordenadas) para as paragens GTFS mais próximas.
    - Construir/carregar o Graph a partir dos dados importados.
    - Chamar shortest_path() e converter o resultado em RouteOption(s).
    - Gerar 2-3 opções alternativas (não só a mais rápida).
    """
    mock_leg = RouteLeg(
        mode="BUS",
        line="703",
        from_stop="Origem",
        to_stop="Destino",
        departure_time="14:04",
        arrival_time="14:32",
        path=[origin, destination],
    )
    return [
        RouteOption(
            id="engine-mock-1",
            price_euros=estimate_price([mock_leg]),
            duration_minutes=28,
            arrival_time="14:32",
            transfers=0,
            legs=[mock_leg],
        )
    ]
