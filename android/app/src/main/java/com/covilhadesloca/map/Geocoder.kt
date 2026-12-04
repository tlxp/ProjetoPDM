package com.covilhadesloca.map

import com.covilhadesloca.data.Coordinates
import com.covilhadesloca.data.Place
import com.covilhadesloca.data.PlaceCatalog
import com.covilhadesloca.data.haversineKm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Geocoding inverso: coordenadas -> nome do local.
 * 1) local conhecido do catálogo a < 120 m, ou paragem da Covilhã Mobilidade a < 40 m;
 * 2) Nominatim (OpenStreetMap, gratuito — máx. 1 pedido/s, por isso o ecrã faz debounce);
 * 3) sem rede: o fallback antigo do catálogo (local a < 400 m ou as coordenadas).
 */
object Geocoder {
    private const val USER_AGENT = "CovilhaDesloca/0.1 (projeto academico PDM)"
    private val cache = HashMap<String, Place>()

    suspend fun reverse(c: Coordinates): Place {
        PlaceCatalog.all
            .minByOrNull { haversineKm(it.coordinates, c) }
            ?.takeIf { haversineKm(it.coordinates, c) < 0.12 }
            ?.let { return it.copy(coordinates = c) }

        PlaceCatalog.busStops
            .minByOrNull { haversineKm(it.coordinates, c) }
            ?.takeIf { haversineKm(it.coordinates, c) < 0.04 }
            ?.let { return it.copy(coordinates = c) }

        val key = "%.4f,%.4f".format(java.util.Locale.ROOT, c.lat, c.lng)
        synchronized(cache) { cache[key] }?.let { return it.copy(coordinates = c) }

        val found = withContext(Dispatchers.IO) { nominatim(c) }
        if (found != null) synchronized(cache) { cache[key] = found }
        return found ?: PlaceCatalog.reverseGeocode(c)
    }

    /** Geocoding direto: texto (rua, morada, sítio) -> locais reais em Portugal, com preferência pela Covilhã. */
    suspend fun search(query: String): List<Place> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 3) return@withContext emptyList()
        val url = URL(
            "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=6&countrycodes=pt" +
                "&viewbox=-7.75,40.40,-7.30,40.15&q=" + java.net.URLEncoder.encode(q, "UTF-8"),
        )
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 6_000
            conn.readTimeout = 6_000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept-Language", "pt-PT,pt")
            if (conn.responseCode !in 200..299) return@withContext emptyList()
            val arr = org.json.JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                parse(o, Coordinates(o.getDouble("lat"), o.getDouble("lon")))
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn.disconnect()
        }
    }

    private fun nominatim(c: Coordinates): Place? {
        val url = URL(
            "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=18&addressdetails=1" +
                "&lat=${c.lat}&lon=${c.lng}",
        )
        val conn = url.openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 6_000
            conn.readTimeout = 6_000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept-Language", "pt-PT,pt")
            if (conn.responseCode !in 200..299) return null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            if (json.has("error")) return null
            parse(json, c)
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(json: JSONObject, c: Coordinates): Place? {
        val address = json.optJSONObject("address") ?: JSONObject()
        fun a(vararg keys: String) = keys.firstNotNullOfOrNull { k -> address.optString(k).takeIf { it.isNotBlank() } }

        val road = a("road", "pedestrian", "footway", "square", "path")
        val street = road?.let { r -> a("house_number")?.let { "$r, $it" } ?: r }
        val name = json.optString("name").takeIf { it.isNotBlank() }
            ?: street
            ?: json.optString("display_name").substringBefore(",").takeIf { it.isNotBlank() }
            ?: return null

        val area = a("suburb", "neighbourhood", "quarter", "hamlet", "village")
        val city = a("city", "town", "municipality", "village")
        val subtitle = listOfNotNull(street?.takeIf { it != name }, area, city).distinct().joinToString(" · ")
        return Place(name, subtitle, c)
    }
}
