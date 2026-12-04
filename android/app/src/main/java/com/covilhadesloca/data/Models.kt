package com.covilhadesloca.data

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Espelha o contrato de POST /rotas (data-engine/src/models.py). */
data class Coordinates(val lat: Double, val lng: Double)

enum class TransportMode { WALK, BUS, METRO, TRAIN }

data class RouteLeg(
    val mode: TransportMode,
    val line: String?,
    val fromStop: String,
    val toStop: String,
    val departureTime: String, // "HH:MM"
    val arrivalTime: String,   // "HH:MM"
    val path: List<Coordinates>,
)

data class RouteOption(
    val id: String,
    val priceEuros: Double,
    val durationMinutes: Int,
    val arrivalTime: String,
    val transfers: Int,
    val legs: List<RouteLeg>,
) {
    val departureTime: String get() = legs.first().departureTime

    /** Percurso feito só a pé: não tem preço. */
    val isWalkOnly: Boolean get() = legs.all { it.mode == TransportMode.WALK }

    /** Chegada em minutos desde a meia-noite do dia da pesquisa (ordena bem depois da meia-noite). */
    val absoluteArrivalMinutes: Int
        get() = minutesOf(departureTime) + durationMinutes
}

enum class SortBy(val api: String) {
    DURATION("DURATION"), PRICE("PRICE"), ARRIVAL("ARRIVAL")
}

enum class TripMode { ARRIVE, WITHIN }

data class Place(val name: String, val subtitle: String, val coordinates: Coordinates)

data class RecentSearch(val origin: Place, val destination: Place, val mode: TripMode)

fun minutesOf(hhmm: String): Int = hhmm.substring(0, 2).toInt() * 60 + hhmm.substring(3, 5).toInt()

fun formatClock(minutes: Int): String {
    val m = ((minutes % 1440) + 1440) % 1440
    return "%02d:%02d".format(m / 60, m % 60)
}

fun haversineKm(a: Coordinates, b: Coordinates): Double {
    val r = 6371.0
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLng = Math.toRadians(b.lng - a.lng)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLng / 2) * sin(dLng / 2)
    return 2 * r * atan2(sqrt(h), sqrt(1 - h))
}
