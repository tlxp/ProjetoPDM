"""Estimativa de preço por viagem.

Tarifários reais (zonas, passes, descontos) são complexos — para o MVP basta
uma estimativa simples, bilhete simples sem descontos. **Nenhum destes valores
foi confirmado em tabelas tarifárias oficiais** — são pontos de partida para
afinar (a CP publica as tabelas em cp.pt; a Covilhã Mobilidade na app/site):

- BUS urbano (Covilhã Mobilidade): bilhete único por viagem, cobrado uma vez
  (assume-se que os transbordos entre linhas urbanas não se pagam de novo).
- TRAIN (CP): por km em linha reta x 1,2, com taxa por serviço. Calibrado com
  a tabela Intercidades Lisboa-Covilhã (~19,80 EUR em 2ª classe, ~280 km).
- BUS interurbano (FlixBus/Rede Expressos): por km, igual à lógica do comboio.
"""

from __future__ import annotations

from models import RouteLeg

URBAN_BUS_FARE = 1.50
TRAIN_EUR_PER_KM = {"AP": 0.075, "IC": 0.065, "IR": 0.055, "R": 0.05}
TRAIN_DEFAULT_EUR_PER_KM = 0.05
TRAIN_MIN_FARE = 1.50
INTERCITY_BUS_EUR_PER_KM = 0.05
DETOUR_FACTOR = 1.2  # distância real do percurso vs. linha reta

URBAN_OPERATOR = "Covilhã Mobilidade"


def _round_to_5_cents(value: float) -> float:
    return round(round(value / 0.05) * 0.05, 2)


def leg_price(leg: RouteLeg) -> float:
    """Preço de um troço (sem contar o bilhete único urbano — ver estimate_price)."""
    km = leg.distance_km * DETOUR_FACTOR
    if leg.mode == "TRAIN":
        return max(TRAIN_MIN_FARE, km * TRAIN_EUR_PER_KM.get(leg.line or "", TRAIN_DEFAULT_EUR_PER_KM))
    if leg.mode == "BUS" and leg.operator != URBAN_OPERATOR:
        return km * INTERCITY_BUS_EUR_PER_KM
    return 0.0


def estimate_price(legs: list[RouteLeg]) -> float:
    """Soma o preço dos troços pagos; a pé não custa, e o urbano conta uma vez."""
    total = sum(leg_price(leg) for leg in legs)
    if any(leg.mode == "BUS" and leg.operator == URBAN_OPERATOR for leg in legs):
        total += URBAN_BUS_FARE
    return _round_to_5_cents(total)
