package com.covilhadesloca.data

import android.content.Context
import org.json.JSONObject

/**
 * Linha da rede urbana (Covilhã Mobilidade), com a cor oficial, as paragens por ordem e o
 * traçado para desenhar no mapa (segue as ruas quando a API o tem; senão liga as paragens).
 */
data class BusLine(
    val code: String,
    val name: String,
    val colorHex: String,
    val stopIds: List<String> = emptyList(),
    val path: List<Coordinates> = emptyList(),
)

/** Paragem da rede urbana. `lines` são os códigos das linhas que lá passam (ex.: "10", "UNI"). */
data class BusStop(val id: String, val name: String, val coordinates: Coordinates, val lines: List<String>) {
    fun toPlace(): Place = Place(name, "Paragem · linhas ${lines.joinToString(", ")}", coordinates)
}

/**
 * Paragens e linhas da Covilhã Mobilidade, lidas de assets/covilha_stops.json
 * (gerado por android/scripts/update_covilha_stops.py a partir da API da Covilhã Mobilidade).
 */
object BusNetwork {
    var stops: List<BusStop> = emptyList()
        private set
    var lines: Map<String, BusLine> = emptyMap()
        private set

    fun init(context: Context) {
        if (stops.isNotEmpty()) return
        val json = JSONObject(context.assets.open("covilha_stops.json").bufferedReader().use { it.readText() })

        val routes = json.getJSONArray("routes")
        lines = (0 until routes.length()).associate { i ->
            val r = routes.getJSONObject(i)
            val ids = r.optJSONArray("stops")
            val path = r.optJSONArray("path")
            r.getString("code") to BusLine(
                code = r.getString("code"),
                name = r.getString("name"),
                colorHex = r.getString("color"),
                stopIds = if (ids == null) emptyList() else (0 until ids.length()).map { ids.getString(it) },
                path = if (path == null) emptyList() else (0 until path.length()).map {
                    val p = path.getJSONArray(it)
                    Coordinates(p.getDouble(0), p.getDouble(1))
                },
            )
        }

        val arr = json.getJSONArray("stops")
        stops = (0 until arr.length()).map { i ->
            val s = arr.getJSONObject(i)
            val ids = s.getJSONArray("ids")
            val ls = s.getJSONArray("lines")
            BusStop(
                id = ids.getString(0),
                name = s.getString("name"),
                coordinates = Coordinates(s.getDouble("lat"), s.getDouble("lng")),
                lines = (0 until ls.length()).map { ls.getString(it) },
            )
        }
        PlaceCatalog.busStops = stops.map { it.toPlace() }
    }

    fun byId(id: String): BusStop? = stops.firstOrNull { it.id == id }

    /** Paragens de uma linha, pela ordem do percurso. */
    fun stopsOf(line: BusLine): List<BusStop> {
        val byId = stops.associateBy { it.id }
        return line.stopIds.mapNotNull { byId[it] }
    }
}
