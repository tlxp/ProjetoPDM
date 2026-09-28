"""Estimativa de preço por viagem.

Tarifários reais (zonas, passes, descontos) são complexos — para o MVP basta
uma estimativa simples por modo de transporte, conforme o plano do MVP.
"""

from models import RouteLeg

# TODO(Zé): afinar com tarifários reais (Covilhã Mobilidade para BUS urbano,
# CP para TRAIN na Linha da Beira Baixa) — bilhete simples, sem passes.
FLAT_FARE_BY_MODE = {
    "WALK": 0.0,
    "BUS": 2.0,
    "METRO": 1.65,
    "TRAIN": 2.5,
}


def estimate_price(legs: list[RouteLeg]) -> float:
    """Soma uma tarifa fixa por cada modo de transporte usado (ignora segmentos a pé)."""
    paid_modes = {leg.mode for leg in legs if leg.mode != "WALK"}
    if not paid_modes:
        return 0.0
    return round(sum(FLAT_FARE_BY_MODE.get(mode, 0.0) for mode in paid_modes), 2)
