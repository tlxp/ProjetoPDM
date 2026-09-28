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

Dado o MVP só precisa de 2-3 opções de rota (não o horário completo do dia),
uma alternativa mais simples e robusta do que scraping é fixar manualmente
os horários das poucas ligações interurbanas relevantes (Rede Expressos +
FlixBus, talvez 4-6 partidas/dia no total) num ficheiro de config e
atualizá-lo à mão ocasionalmente — discutir com a equipa antes de escolher.
"""

from __future__ import annotations

from dataclasses import dataclass


@dataclass
class IntercityDeparture:
    operator: str  # "Rede Expressos" | "FlixBus"
    origin: str
    destination: str
    departure_time: str
    arrival_time: str
    price_euros: float | None = None


# Curado à mão a partir da pesquisa (2026-09-28) enquanto scrape_rede_expressos/
# scrape_flixbus não estão implementados — ver TODOs abaixo. Atualizar
# manualmente de vez em quando (ou substituir por scraping real, se a equipa
# decidir que vale a pena o custo de manutenção de um scraper).
KNOWN_DEPARTURES: list[IntercityDeparture] = [
    IntercityDeparture(
        operator="Rede Expressos",
        origin="Lisboa (Sete Rios)",
        destination="Covilhã",
        departure_time="~a cada 3h",
        arrival_time="+3h25",
        price_euros=6.0,
    ),
    IntercityDeparture(
        operator="FlixBus",
        origin="Covilhã",
        destination="Porto (Campanhã / Aeroporto)",
        departure_time="10:55",
        arrival_time="+3h30 (via Viseu)",
        price_euros=None,
    ),
    IntercityDeparture(
        operator="FlixBus",
        origin="Covilhã",
        destination="Porto (Campanhã / Aeroporto)",
        departure_time="20:50",
        arrival_time="+3h30 (via Viseu)",
        price_euros=None,
    ),
    IntercityDeparture(
        operator="FlixBus",
        origin="Porto (Aeroporto Francisco Sá Carneiro)",
        destination="Covilhã",
        departure_time="15:30",
        arrival_time="+3h30 (via Campanhã 15:55, Viseu)",
        price_euros=None,
    ),
    IntercityDeparture(
        operator="FlixBus",
        origin="Porto (Campanhã)",
        destination="Covilhã",
        departure_time="06:20",
        arrival_time="+3h30 (via Viseu)",
        price_euros=None,
    ),
]


def load_intercity_routes() -> list[IntercityDeparture]:
    """Lista curada à mão (ver KNOWN_DEPARTURES) — sem GTFS/API para nenhum
    dos dois operadores, ver docstring do módulo."""
    return KNOWN_DEPARTURES


def scrape_rede_expressos(origin: str, destination: str) -> list[IntercityDeparture]:
    """TODO(Zé, decisão de equipa): rede-expressos.pt bloqueia pedidos HTTP
    simples (403, provável Cloudflare) — precisa de Playwright/Selenium para
    passar por um browser real. Avaliar custo/benefício antes de implementar.
    """
    raise NotImplementedError("scrape_rede_expressos ainda não está implementado")


def scrape_flixbus(origin: str, destination: str) -> list[IntercityDeparture]:
    """TODO(Zé): flixbus.pt não bloqueia pedidos simples — inspecionar a
    pesquisa de viagens (provavelmente uma API JSON por trás do formulário,
    à semelhança do que se encontrou em covilha_api.py) e implementar aqui.
    """
    raise NotImplementedError("scrape_flixbus ainda não está implementado")
