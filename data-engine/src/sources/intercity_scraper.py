"""Autocarros interurbanos/regionais que passam pela Covilhã (Rede Expressos,
FlixBus) — ligação a Lisboa, Porto, Guarda, Viseu.

Ao contrário da CP (GTFS oficial) e da rede urbana (API JSON da Eleven Systems),
nenhum destes dois operadores publica dados abertos para Portugal:

- Rede Expressos: sem GTFS/API pública encontrada. `rede-expressos.pt` devolve
  HTTP 403 a pedidos sem browser real (Cloudflare ou proteção semelhante) —
  confirmado com curl (UA de browser incluído). Fazer scraping aqui implicaria
  um browser headless (Playwright/Selenium) só para contornar essa proteção,
  o que é uma decisão a tomar com a equipa (custo de manutenção + risco do
  scraper partir a qualquer atualização do site) antes de investir tempo.
  Serviço confirmado: Sete Rios (Lisboa) <-> Covilhã, ~3h25, a cada ~3h.

- FlixBus: sem GTFS oficial para Portugal (o feed comunitário indexado no
  Mobility Database é para a rede EU/GB via NDOV Loket, cobertura de PT não
  confirmada). O site `flixbus.pt` responde normalmente a pedidos simples
  (sem bloqueio tipo Cloudflare), pelo que dá para tentar scraping direto do
  HTML/JSON da pesquisa de viagens — por implementar. Rota confirmada: Porto
  (Campanhã + Aeroporto) <-> Viseu <-> Covilhã, 2 partidas/dia em cada sentido.

DECISÃO: como o MVP só precisa de 2-3 opções de rota (não o horário completo
do dia), em vez de scraping (frágil, e a Rede Expressos exige browser real) os
horários das poucas ligações relevantes ficam curados à mão em
`KNOWN_DEPARTURES`, e entram no motor de rotas via `add_intercity_trips`.
Atualizar à mão de vez em quando, a partir dos sites dos operadores.

Notas de pesquisa (2026-10-13): FlixBus lançou a linha com 4 partidas/dia (10:55 e
20:50 da Covilhã; 06:20 Campanhã e 15:30 Aeroporto, via Campanhã 15:55), mas a página
genérica da FlixBus indica 4 viagens entre 07:25 e 18:10 — por confirmar na app.
Rede Expressos: ~3h25 e ~a cada 3h (Rome2Rio), 6-20 EUR; o Omio mostra Sete Rios 17:30
e 23:30 mas sem data — não chega para um horário.

Só as partidas com hora exata (`approximate=False`) entram no motor — a Rede
Expressos só tem frequência indicativa ("~a cada 3h"), e inventar horas
daria rotas falsas. Para as ativar basta preencher horas reais.
"""

from __future__ import annotations

from dataclasses import dataclass
from datetime import date

from network import INTERCITY_BUS, NetStop, Network, Trip, parse_hhmm

# Coordenadas aproximadas dos terminais (centro da estação/paragem).
TERMINALS: dict[str, tuple[str, float, float]] = {
    "covilha": ("Covilhã (Terminal Rodoviário)", 40.27383, -7.49839),
    "porto-campanha": ("Porto (Campanhã)", 41.14860, -8.58540),
    "porto-aeroporto": ("Porto (Aeroporto)", 41.23700, -8.67000),
    "lisboa-sete-rios": ("Lisboa (Sete Rios)", 38.74210, -9.16730),
}

@dataclass
class IntercityDeparture:
    operator: str  # "Rede Expressos" | "FlixBus"
    origin: str  # chave em TERMINALS
    destination: str  # chave em TERMINALS
    departure_time: str | None  # "HH:MM"; None = só há frequência indicativa
    duration_minutes: int
    price_euros: float | None = None  # informativo (o motor estima o preço por km, ver pricing.py)
    approximate: bool = False  # True = horário indicativo, não entra no motor
    note: str = ""


# Curado à mão a partir da pesquisa (2026-09-28). Durações: FlixBus ~3h30 via
# Viseu (a hora de chegada em Porto-Aeroporto assume as mesmas 3h30 de Campanhã).
KNOWN_DEPARTURES: list[IntercityDeparture] = [
    IntercityDeparture("Rede Expressos", "lisboa-sete-rios", "covilha", None, 205, 6.0,
                       approximate=True, note="~a cada 3h, ~3h25"),
    IntercityDeparture("Rede Expressos", "covilha", "lisboa-sete-rios", None, 205, 6.0,
                       approximate=True, note="~a cada 3h, ~3h25"),
    IntercityDeparture("FlixBus", "covilha", "porto-campanha", "10:55", 210, None),
    IntercityDeparture("FlixBus", "covilha", "porto-campanha", "20:50", 210, None),
    IntercityDeparture("FlixBus", "porto-aeroporto", "covilha", "15:30", 210, None),
    IntercityDeparture("FlixBus", "porto-campanha", "covilha", "15:55", 185, None),
    IntercityDeparture("FlixBus", "porto-campanha", "covilha", "06:20", 210, None),
]


def load_intercity_routes() -> list[IntercityDeparture]:
    """Lista curada à mão (ver KNOWN_DEPARTURES)."""
    return KNOWN_DEPARTURES


def add_intercity_trips(network: Network, on_date: date, shift: int = 0) -> None:
    """Acrescenta à rede as partidas com hora exata. Assume que circulam todos
    os dias (não há calendário nos dados curados)."""
    for n, dep in enumerate(KNOWN_DEPARTURES):
        if dep.departure_time is None or dep.approximate:
            continue
        for key in (dep.origin, dep.destination):
            name, lat, lon = TERMINALS[key]
            network.add_stop(NetStop(f"ic:{key}", name, lat, lon))
        start = parse_hhmm(dep.departure_time) + shift
        network.trips.append(
            Trip(
                id=f"ic:{n}:{on_date.isoformat()}",
                kind=INTERCITY_BUS,
                line=dep.operator,
                operator=dep.operator,
                stop_ids=[f"ic:{dep.origin}", f"ic:{dep.destination}"],
                arrivals=[start, start + dep.duration_minutes],
                departures=[start, start + dep.duration_minutes],
            )
        )
