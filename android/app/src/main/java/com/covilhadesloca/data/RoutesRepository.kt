package com.covilhadesloca.data

import java.io.IOException

object AppConfig {
  /** true = dados mock locais; false = chama o backend Node.js. */
    const val USE_MOCK = false

 /** 10.0.2.2 permite ao emulador Android aceder ao PC. Backend Node.js: porta 3001. */
const val BASE_URL = "http://10.0.2.2:3000"
}

/** Falha de ligação (sem Internet, servidor em baixo, timeout). */
class NetworkException(message: String? = null, cause: Throwable? = null) : IOException(message, cause)

interface RoutesRepository {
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

fun createRepository(): RoutesRepository =
    if (AppConfig.USE_MOCK) MockRoutesRepository() else RemoteRoutesRepository(AppConfig.BASE_URL)
