package com.covilhadesloca.ui

import com.covilhadesloca.data.RouteLeg
import com.covilhadesloca.data.RouteOption
import com.covilhadesloca.data.SortBy
import com.covilhadesloca.data.TransportMode
import java.time.LocalTime
import java.util.Locale

fun formatDuration(minutes: Int): String =
    if (minutes < 60) "$minutes min" else "${minutes / 60} h %02d min".format(minutes % 60)

fun formatPrice(euros: Double): String = String.format(Locale("pt", "PT"), "%.2f €", euros)

fun formatTransfers(n: Int): String = if (n == 1) "1 transbordo" else "$n transbordos"

fun formatDeparture(t: LocalTime?): String = t?.let { "%02d:%02d".format(it.hour, it.minute) } ?: "Agora"

fun departureParam(t: LocalTime?): String = t?.let { "%02d:%02d".format(it.hour, it.minute) } ?: "now"

private val intercityOperators = setOf("Rede Expressos", "FlixBus")

/** Texto do "chip" de cada troço, como nos wireframes (ex.: "Rede Expressos", "Autocarro urbano"). */
fun legChipLabel(leg: RouteLeg): String = when (leg.mode) {
    TransportMode.WALK -> "A pé"
    TransportMode.TRAIN -> "Comboio"
    TransportMode.METRO -> "Metro"
    TransportMode.BUS ->
        if (leg.line in intercityOperators) leg.line!! else "Autocarro urbano"
}

/** Título do troço no detalhe (ex.: "Autocarro urbano · linha 2"). */
fun legTitle(leg: RouteLeg): String = when (leg.mode) {
    TransportMode.WALK -> "A pé"
    TransportMode.TRAIN -> "Comboio" + (leg.line?.let { " · $it" } ?: "")
    TransportMode.METRO -> "Metro" + (leg.line?.let { " · linha $it" } ?: "")
    TransportMode.BUS ->
        if (leg.line in intercityOperators) leg.line!!
        else "Autocarro urbano" + (leg.line?.let { " · linha $it" } ?: "")
}

fun sortOptions(options: List<RouteOption>, sortBy: SortBy): List<RouteOption> = when (sortBy) {
    SortBy.DURATION -> options.sortedWith(compareBy({ it.durationMinutes }, { it.priceEuros }))
    SortBy.PRICE -> options.sortedWith(compareBy({ it.priceEuros }, { it.durationMinutes }))
    SortBy.ARRIVAL -> options.sortedWith(compareBy({ it.absoluteArrivalMinutes }, { it.durationMinutes }))
}

/** Etiquetas "Mais rápido / Mais barato / Chegada mais cedo" por id de opção. */
fun badgesFor(options: List<RouteOption>): Map<String, List<String>> {
    if (options.isEmpty()) return emptyMap()
    val result = mutableMapOf<String, MutableList<String>>()
    fun tag(o: RouteOption?, label: String) {
        if (o != null) result.getOrPut(o.id) { mutableListOf() }.add(label)
    }
    // Em caso de empate, ganha a opção mais curta / mais barata.
    tag(options.minWithOrNull(compareBy({ it.durationMinutes }, { it.priceEuros })), "Mais rápido")
    tag(options.minWithOrNull(compareBy({ it.priceEuros }, { it.durationMinutes })), "Mais barato")
    tag(options.minWithOrNull(compareBy({ it.absoluteArrivalMinutes }, { it.durationMinutes })), "Chegada mais cedo")
    return result
}
