package com.covilhadesloca.data

import android.content.Context
import java.io.IOException

object AppConfig {
    /** true = dados mock locais; false = chama o backend/motor em BASE_URL. */
    const val USE_MOCK = false

    /** Motor do Zé: porta 8001. No telemóvel por USB: `adb reverse tcp:8001 tcp:8001` (no emulador usar 10.0.2.2). */
    const val BASE_URL = "http://localhost:8001"
}

/** Falha de ligação (sem Internet, servidor em baixo, timeout). */
class NetworkException(message: String? = null, cause: Throwable? = null) : IOException(message, cause)

interface RoutesRepository {
    /** Prepara os dados em segundo plano (chamado durante o ecrã de loading). */
    suspend fun warmUp() {}

    /** Partidas programadas das paragens principais da Covilhã. */
    suspend fun departures(): List<Departure> = emptyList()

    /** Última partida do dia entre dois locais do catálogo, em minutos desde a meia-noite. */
    suspend fun lastDeparture(from: Place, to: Place): Int? = null

    /** Data de geração dos horários (muda quando os dados são atualizados). */
    suspend fun dataVersion(): String? = null

    /**
     * @param departureTime "now" | "HH:MM" | "YYYY-MM-DDTHH:MM" (igual ao contrato da API)
     * @return lista vazia se não houver rotas
     * @throws NetworkException se não for possível contactar o servidor
     */
    suspend fun search(
        origin: Coordinates,
        destination: Coordinates,
        departureTime: String,
        sortBy: SortBy,
    ): List<RouteOption>
}

fun createRepository(context: Context): RoutesRepository =
    if (AppConfig.USE_MOCK) MockRoutesRepository(context) else RemoteRoutesRepository(AppConfig.BASE_URL)
