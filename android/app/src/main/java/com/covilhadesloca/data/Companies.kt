package com.covilhadesloca.data

/**
 * Companhias que servem a Covilhã, as mesmas que o motor do Zé usa (data-engine: intercity_scraper,
 * cp_gtfs, covilha_timetable). `resName` é o ficheiro do logótipo em res/drawable (company_*.png).
 * `brandColor` é usado em chips, ícones e linhas da viagem.
 */
data class Company(
    val name: String,
    val short: String,
    val resName: String,
    val brandColor: Long,
    val kind: String,
    val mode: TransportMode,
    val intercity: Boolean,
    val description: String,
    val square: Boolean = false,
    val label: String = kind,
)

object Companies {
    val redeExpressos = Company(
        "Rede Expressos", "RE", "company_rede_expressos", 0xFF0BA5E0, "Autocarro interurbano",
        TransportMode.BUS, true,
        "Lisboa (Sete Rios) – Covilhã em cerca de 3 h 25 min, com partidas aproximadamente de 3 em 3 horas. Chega à Central de Camionagem.",
        label = "Expresso",
    )
    val flixbus = Company(
        "FlixBus", "FB", "company_flixbus", 0xFF5BAA00, "Autocarro interurbano",
        TransportMode.BUS, true,
        "Liga o Porto (Campanhã e Aeroporto) e Viseu à Covilhã, com poucas partidas por dia.",
        label = "Expresso",
    )
    val cp = Company(
        "CP", "CP", "company_cp", 0xFF2E9A47, "Comboio",
        TransportMode.TRAIN, true,
        "Linha da Beira Baixa: Intercidades e Regionais entre a Covilhã e Lisboa, Guarda e Castelo Branco. A estação fica fora do centro.",
        label = "Comboio",
    )
    val covilhaMobilidade = Company(
        "Covilhã Mobilidade", "CM", "company_covilha_mobilidade", 0xFFE0242E, "Autocarro urbano",
        TransportMode.BUS, false,
        "Rede urbana da cidade (operada pela Transdev), com 16 linhas, incluindo a Serra Shuttle. Bilhete simples a cerca de 1,50 €.",
        square = true,
        label = "Urbano",
    )

    val all = listOf(redeExpressos, flixbus, cp, covilhaMobilidade)

    /** Companhia de um troço: a partir do modo e do campo `line` do contrato da API. */
    fun forLeg(leg: RouteLeg): Company? = when (leg.mode) {
        TransportMode.WALK, TransportMode.METRO -> null
        TransportMode.TRAIN -> cp
        TransportMode.BUS -> when (leg.line) {
            "Rede Expressos" -> redeExpressos
            "FlixBus" -> flixbus
            else -> covilhaMobilidade
        }
    }
}
