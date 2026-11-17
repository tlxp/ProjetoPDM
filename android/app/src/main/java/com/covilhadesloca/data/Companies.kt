package com.covilhadesloca.data

/**
 * Companhias que servem a Covilhã, as mesmas que o motor do Zé usa (data-engine: intercity_scraper,
 * cp_gtfs, covilha_timetable). `resName` é o nome do ficheiro do logótipo em res/drawable
 * (ex.: company_flixbus.png); se não existir, desenha-se um logótipo simples com a cor da marca.
 */
data class Company(
    val name: String,
    val short: String,
    val resName: String,
    val brandColor: Long,
    val kind: String,
    val description: String,
)

object Companies {
    val all = listOf(
        Company(
            "Rede Expressos", "RE", "company_rede_expressos", 0xFFD71920, "Autocarro interurbano",
            "Lisboa (Sete Rios) – Covilhã em cerca de 3 h 25 min, com partidas aproximadamente de 3 em 3 horas. Chega à Central de Camionagem.",
        ),
        Company(
            "FlixBus", "FB", "company_flixbus", 0xFF73D700, "Autocarro interurbano",
            "Liga o Porto (Campanhã e Aeroporto) e Viseu à Covilhã, com poucas partidas por dia.",
        ),
        Company(
            "CP", "CP", "company_cp", 0xFF00833E, "Comboio",
            "Linha da Beira Baixa: Intercidades e Regionais entre a Covilhã e Lisboa, Guarda e Castelo Branco. A estação fica fora do centro.",
        ),
        Company(
            "Covilhã Mobilidade", "CM", "company_covilha_mobilidade", 0xFF1F5FA8, "Autocarro urbano",
            "Rede urbana da cidade (operada pela Transdev), com 16 linhas, incluindo a Serra Shuttle. Bilhete simples a cerca de 1,50 €.",
        ),
    )
}
