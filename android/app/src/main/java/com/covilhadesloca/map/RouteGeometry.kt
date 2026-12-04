package com.covilhadesloca.map

import com.covilhadesloca.data.BusLine
import com.covilhadesloca.data.BusNetwork
import com.covilhadesloca.data.Coordinates
import com.covilhadesloca.data.RouteLeg
import com.covilhadesloca.data.TransportMode
import com.covilhadesloca.data.haversineKm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * O motor de rotas (e o mock) só dá as coordenadas das paragens de cada troço, por isso o
 * trajeto sairia em linhas retas. Isto troca o `path` de cada troço por um que segue as ruas:
 *
 * - Autocarro urbano com linha conhecida: o traçado oficial da linha (Covilhã Mobilidade),
 *   cortado entre a paragem de entrada e a de saída.
 * - A pé: routing pedonal do OpenStreetMap (OSRM em routing.openstreetmap.de).
 * - Outro autocarro (linha sem traçado, interurbanos): routing de carro pelas paragens do troço.
 * - Comboio: fica como vem (sequência de estações).
 *
 * Se a rede falhar, o troço fica como estava (linha reta) — o mapa nunca fica vazio.
 * O início e o fim de cada troço mantêm-se iguais, para as paragens no mapa não mudarem.
 */
object RouteGeometry {
    private const val USER_AGENT = "CovilhaDesloca/0.1 (projeto academico PDM)"
    private const val OSRM = "https://routing.openstreetmap.de"
    private const val MAX_SNAP_KM = 0.3 // paragem a mais de 300 m do traçado da linha => não usar o traçado
    private const val MAX_WAYPOINTS = 25

    private val cache = HashMap<String, List<Coordinates>>()

    suspend fun snap(legs: List<RouteLeg>): List<RouteLeg> = coroutineScope {
        legs.map { leg -> async { leg.copy(path = snapLeg(leg)) } }.awaitAll()
    }

    private suspend fun snapLeg(leg: RouteLeg): List<Coordinates> {
        val path = leg.path
        if (path.size < 2) return path
        val key = "${leg.mode}|${leg.line}|" + path.joinToString(";") { "${it.lat},${it.lng}" }
        synchronized(cache) { cache[key] }?.let { return it }

        val snapped = when (leg.mode) {
            TransportMode.WALK -> osrm("routed-foot", listOf(path.first(), path.last()))
            TransportMode.BUS -> busLine(leg.line)?.let { slice(it.path, path.first(), path.last()) }
                ?: osrm("routed-car", waypoints(path))
            TransportMode.TRAIN, TransportMode.METRO -> null
        }
        val result = snapped?.let { listOf(path.first()) + it + listOf(path.last()) } ?: path
        if (snapped != null) synchronized(cache) { cache[key] = result }
        return result
    }

    /** "10", "UNI", "Linha 10" -> a linha da Covilhã Mobilidade com esse código. */
    private fun busLine(line: String?): BusLine? {
        if (line.isNullOrBlank()) return null
        BusNetwork.lines[line.trim()]?.let { return it }
        return line.split(' ', '·', '-').map { it.trim() }.firstNotNullOfOrNull { BusNetwork.lines[it] }
    }

    /**
     * Pedaço do traçado da linha entre os pontos mais próximos de `from` e `to`. As linhas são
     * circuitos, por isso se a saída vier "antes" da entrada dá-se a volta pelo fim do traçado.
     */
    private fun slice(line: List<Coordinates>, from: Coordinates, to: Coordinates): List<Coordinates>? {
        if (line.size < 2) return null
        val i = line.indices.minByOrNull { haversineKm(line[it], from) } ?: return null
        if (haversineKm(line[i], from) > MAX_SNAP_KM) return null
        // procura a saída a seguir à entrada (no sentido da linha)
        val ordered = (i until line.size) + (0 until i)
        val j = ordered.minByOrNull { haversineKm(line[it], to) } ?: return null
        if (haversineKm(line[j], to) > MAX_SNAP_KM) return null
        val piece = if (j >= i) line.subList(i, j + 1) else line.subList(i, line.size) + line.subList(0, j + 1)
        // um pedaço absurdamente longo (ex.: deu a volta toda ao circuito) é pior do que uma reta
        val straight = haversineKm(from, to)
        val along = piece.zipWithNext().sumOf { (a, b) -> haversineKm(a, b) }
        return if (piece.size >= 2 && along <= maxOf(4 * straight, straight + 3.0)) piece else null
    }

    /** No máximo [MAX_WAYPOINTS] pontos (o OSRM limita), mantendo o primeiro e o último. */
    private fun waypoints(path: List<Coordinates>): List<Coordinates> {
        if (path.size <= MAX_WAYPOINTS) return path
        val step = (path.size - 1).toDouble() / (MAX_WAYPOINTS - 1)
        return (0 until MAX_WAYPOINTS).map { path[Math.round(it * step).toInt()] }
    }

    private suspend fun osrm(profile: String, points: List<Coordinates>): List<Coordinates>? = withContext(Dispatchers.IO) {
        val coords = points.joinToString(";") { "${it.lng},${it.lat}" }
        val longTrip = haversineKm(points.first(), points.last()) > 30
        val overview = if (longTrip) "simplified" else "full"
        val conn = URL("$OSRM/$profile/route/v1/driving/$coords?overview=$overview&geometries=geojson")
            .openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8_000
            conn.readTimeout = 12_000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            if (conn.responseCode !in 200..299) return@withContext null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            if (json.optString("code") != "Ok") return@withContext null
            val line = json.getJSONArray("routes").getJSONObject(0)
                .getJSONObject("geometry").getJSONArray("coordinates")
            (0 until line.length()).map {
                val p = line.getJSONArray(it)
                Coordinates(p.getDouble(1), p.getDouble(0))
            }.takeIf { it.size >= 2 }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }
}
