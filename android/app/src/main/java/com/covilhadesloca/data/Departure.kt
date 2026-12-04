package com.covilhadesloca.data

/** Uma partida programada de uma paragem principal da Covilhã. */
data class Departure(
    val mode: TransportMode,
    val line: String,
    val stop: String,
    val destination: String,
    val minuteOfDay: Int,
) {
    val company: Company
        get() = when {
            mode == TransportMode.TRAIN -> Companies.cp
            line == "FlixBus" -> Companies.flixbus
            line == "Rede Expressos" -> Companies.redeExpressos
            else -> Companies.covilhaMobilidade
        }

    /** Minutos que faltam a partir de [now] (as partidas já passadas contam para o dia seguinte). */
    fun minutesFrom(now: Int): Int = (minuteOfDay - now + 1440) % 1440
}
