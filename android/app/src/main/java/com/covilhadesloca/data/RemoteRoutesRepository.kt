package com.covilhadesloca.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Cliente de POST {baseUrl}{ROUTES_PATH}: função `rotas` do Supabase (ou, em dev, backend/motor com ROUTES_PATH = "/rotas"). */
class RemoteRoutesRepository(private val baseUrl: String) : RoutesRepository {

    override suspend fun search(
        origin: Coordinates,
        destination: Coordinates,
        departureTime: String,
        sortBy: SortBy,
    ): List<RouteOption> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("origin", JSONObject().put("lat", origin.lat).put("lng", origin.lng))
            .put("destination", JSONObject().put("lat", destination.lat).put("lng", destination.lng))
            .put("departureTime", departureTime)
            .put("sortBy", sortBy.api)

        val conn = (URL("$baseUrl${AppConfig.ROUTES_PATH}").openConnection() as HttpURLConnection)
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 8000
            conn.readTimeout = 20000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("apikey", AppConfig.API_KEY)
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code >= 500) throw NetworkException("Servidor respondeu $code")
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (code !in 200..299) throw IOException("Pedido inválido ($code): $text")
            parse(JSONObject(text).getJSONArray("options"))
        } catch (e: NetworkException) {
            throw e
        } catch (e: IOException) {
            throw NetworkException(e.message, e)
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(options: JSONArray): List<RouteOption> =
        (0 until options.length()).map { i ->
            val o = options.getJSONObject(i)
            val legs = o.getJSONArray("legs")
            RouteOption(
                id = o.getString("id"),
                priceEuros = o.getDouble("priceEuros"),
                durationMinutes = o.getInt("durationMinutes"),
                arrivalTime = o.getString("arrivalTime"),
                transfers = o.getInt("transfers"),
                legs = (0 until legs.length()).map { j -> parseLeg(legs.getJSONObject(j)) },
            )
        }

    private fun parseLeg(l: JSONObject): RouteLeg {
        val path = l.optJSONArray("path") ?: JSONArray()
        return RouteLeg(
            mode = TransportMode.valueOf(l.getString("mode")),
            line = if (l.isNull("line")) null else l.getString("line"),
            fromStop = l.getString("fromStop"),
            toStop = l.getString("toStop"),
            departureTime = l.getString("departureTime"),
            arrivalTime = l.getString("arrivalTime"),
            path = (0 until path.length()).map {
                val p = path.getJSONObject(it)
                Coordinates(p.getDouble("lat"), p.getDouble("lng"))
            },
        )
    }
}
