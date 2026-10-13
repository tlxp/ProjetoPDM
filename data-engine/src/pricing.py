"""Estimativa de preço por viagem (bilhete simples, adulto, sem descontos nem passes).

Fontes dos valores:

- **BUS urbano** (Covilhã Mobilidade): bilhete de bordo 1,85 € por viagem —
  tarifário 2026 (covilhamobilidade.pt). Cobra-se por cada autocarro apanhado
  (o bilhete de bordo é "1 viagem"; os pré-comprados a 1,24 € valem 60 min mas
  exigem cartão/app). A linha SERRA (Serra Shuttle) tem bilhete próprio: 12,40 €
  ida e volta Covilhã–Serra da Estrela, o que se aproxima aqui por 6,20 € por ida
  (só em percursos com 5 km ou mais; dentro da cidade conta como urbano).
- **TRAIN** (CP): tabelas oficiais Intercidades e Regional Lisboa–Covilhã–Guarda,
  preços válidos desde 01/01/2026, bilhete simples inteiro (IC em 2ª classe) —
  ver `sources/cp_fares.py`. Pares que a tabela não tem usam um preço por km.
- **BUS interurbano** (FlixBus/Rede Expressos): **sem tarifário público** — estimativa
  por km (0,05 €/km em linha reta x 1,2). Os preços reais variam com a antecedência.
"""

from __future__ import annotations

from models import RouteLeg
from sources import cp_fares

URBAN_OPERATOR = "Covilhã Mobilidade"
URBAN_BUS_FARE = 1.85
SERRA_SHUTTLE_FARE = 6.20  # metade de 12,40 € (ida e volta)
SERRA_MIN_KM = 5.0

# Só para pares de estações que não constam das tabelas da CP
TRAIN_EUR_PER_KM = {"AP": 0.075, "IC": 0.07, "IR": 0.065, "R": 0.065}
TRAIN_DEFAULT_EUR_PER_KM = 0.065
TRAIN_MIN_FARE = 1.50
INTERCITY_BUS_EUR_PER_KM = 0.05
DETOUR_FACTOR = 1.2  # distância real do percurso vs. linha reta


def _train_price(leg: RouteLeg) -> float:
    service = "IC" if leg.line in ("IC", "AP") else "R"
    official = cp_fares.lookup_fare(service, leg.from_stop, leg.to_stop)
    if official is not None:
        return official
    rate = TRAIN_EUR_PER_KM.get(leg.line or "", TRAIN_DEFAULT_EUR_PER_KM)
    return max(TRAIN_MIN_FARE, leg.distance_km * DETOUR_FACTOR * rate)


def leg_price(leg: RouteLeg) -> float:
    if leg.mode == "TRAIN":
        return _train_price(leg)
    if leg.mode == "BUS":
        if leg.operator == URBAN_OPERATOR:
            # a Serra Shuttle só tem tarifa própria na subida à serra; nos primeiros
            # km dentro da cidade assume-se o bilhete urbano
            on_serra = leg.line == "SERRA" and leg.distance_km >= SERRA_MIN_KM
            return SERRA_SHUTTLE_FARE if on_serra else URBAN_BUS_FARE
        return leg.distance_km * DETOUR_FACTOR * INTERCITY_BUS_EUR_PER_KM
    return 0.0  # a pé


def estimate_price(legs: list[RouteLeg]) -> float:
    """Soma o preço de cada troço pago (a pé não custa)."""
    return round(sum(leg_price(leg) for leg in legs), 2)
