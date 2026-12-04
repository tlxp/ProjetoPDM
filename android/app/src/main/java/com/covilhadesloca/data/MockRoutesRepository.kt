package com.covilhadesloca.data

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.InputStreamReader
import java.time.LocalTime

/**
 * Dados "mock" que na verdade são reais: assets/routes_mock.json é gerado pelo motor do Zé
 * (data-engine/src/export_mock.py) e contém, para cada par de locais do catálogo e várias horas
 * de partida, as rotas calculadas com os horários da CP, da FlixBus e da Covilhã Mobilidade.
 *
 * Pontos livres do mapa ou a localização atual ligam-se ao local do catálogo mais próximo.
 * Para usar o servidor em vez deste ficheiro: AppConfig.USE_MOCK = false.
 */
class MockRoutesRepository(private val context: Context) : RoutesRepository {

    private class RawLeg(
        val mode: TransportMode, val line: String?, val from: String, val to: String,
        val dep: String, val arr: String, val path: Int,
    )

    private class RawOption(
        val id: String, val price: Double, val dur: Int, val arr: String, val tr: Int, val legs: List<RawLeg>,
    )

    private class Data(
        val slots: List<String>,
        val paths: List<List<Coordinates>>,
        val pairs: Map<String, Map<String, List<RawOption>>>,
        val version: String,
        val last: Map<String, String>,
        val departures: List<Departure>,
    )

    override suspend fun warmUp() {
        load()
    }

    override suspend fun departures(): List<Departure> = load().departures

    override suspend fun lastDeparture(from: Place, to: Place): Int? =
        load().last["${from.name}>${to.name}"]?.let { minutesOf(it) }

    override suspend fun dataVersion(): String = load().version

    override suspend fun search(
        origin: Coordinates,
        destination: Coordinates,
        departureTime: String,
        sortBy: SortBy,
    ): List<RouteOption> {
        val data = load()
        delay(700) // dá tempo a ver o estado "a carregar"

        val from = PlaceCatalog.nearest(origin, maxKmFor(origin)) ?: return emptyList()
        val to = PlaceCatalog.nearest(destination, maxKmFor(destination)) ?: return emptyList()
        if (from.name == to.name) return emptyList()

        val bySlot = data.pairs["${from.name}>${to.name}"] ?: return emptyList()
        val wanted = wantedMinutes(departureTime)
        // Primeira hora pré-calculada >= à pedida; se já passou a última, volta ao início do dia.
        val slot = data.slots.firstOrNull { minutesOf(it) >= wanted && bySlot.containsKey(it) }
            ?: data.slots.firstOrNull { bySlot.containsKey(it) }
            ?: return emptyList()

        return bySlot.getValue(slot).map { o ->
            RouteOption(
                id = o.id,
                priceEuros = o.price,
                durationMinutes = o.dur,
                arrivalTime = o.arr,
                transfers = o.tr,
                legs = o.legs.map { l ->
                    RouteLeg(l.mode, l.line, l.from, l.to, l.dep, l.arr, data.paths[l.path])
                },
            )
        }
    }

    private fun maxKmFor(c: Coordinates) = if (PlaceCatalog.isInCovilha(c)) 2.0 else 15.0

    private fun wantedMinutes(departureTime: String): Int =
        if (departureTime == "now" || departureTime.isBlank()) {
            LocalTime.now().let { it.hour * 60 + it.minute }
        } else {
            minutesOf(departureTime.substringAfter('T'))
        }

    private suspend fun load(): Data = cached ?: withContext(Dispatchers.Default) {
        JsonReader(InputStreamReader(context.applicationContext.assets.open(ASSET), Charsets.UTF_8).buffered())
            .use { parse(it) }
            .also { cached = it }
    }

    // ---- Leitura em streaming (o ficheiro tem alguns MB) -----------------------------------

    private fun parse(r: JsonReader): Data {
        var slots = emptyList<String>()
        var paths = emptyList<List<Coordinates>>()
        var pairs = emptyMap<String, Map<String, List<RawOption>>>()
        var version = ""
        var last = emptyMap<String, String>()
        var departures = emptyList<Departure>()
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "generatedOn" -> version = r.nextString()
                "last" -> last = readStrings(r)
                "departures" -> departures = readList(r) { readDeparture(it) }
                "slots" -> slots = readList(r) { it.nextString() }
                "paths" -> paths = readList(r) { readPath(it) }
                "pairs" -> pairs = readPairs(r)
                else -> r.skipValue()
            }
        }
        r.endObject()
        return Data(slots, paths, pairs, version, last, departures)
    }

    private fun readStrings(r: JsonReader): Map<String, String> {
        val out = HashMap<String, String>()
        r.beginObject()
        while (r.hasNext()) out[r.nextName()] = r.nextString()
        r.endObject()
        return out
    }

    private fun readDeparture(r: JsonReader): Departure {
        r.beginArray()
        val departure = Departure(
            TransportMode.valueOf(r.nextString()), r.nextString(), r.nextString(), r.nextString(), r.nextInt(),
        )
        r.endArray()
        return departure
    }

    private fun <T> readList(r: JsonReader, item: (JsonReader) -> T): List<T> {
        val out = ArrayList<T>()
        r.beginArray()
        while (r.hasNext()) out += item(r)
        r.endArray()
        return out
    }

    private fun readPath(r: JsonReader): List<Coordinates> {
        val nums = readList(r) { it.nextDouble() }
        return List(nums.size / 2) { Coordinates(nums[it * 2], nums[it * 2 + 1]) }
    }

    private fun readPairs(r: JsonReader): Map<String, Map<String, List<RawOption>>> {
        val out = HashMap<String, Map<String, List<RawOption>>>()
        r.beginObject()
        while (r.hasNext()) {
            val key = r.nextName()
            val slots = HashMap<String, List<RawOption>>()
            r.beginObject()
            while (r.hasNext()) slots[r.nextName()] = readList(r) { readOption(it) }
            r.endObject()
            out[key] = slots
        }
        r.endObject()
        return out
    }

    private fun readOption(r: JsonReader): RawOption {
        var id = ""; var price = 0.0; var dur = 0; var arr = ""; var tr = 0
        var legs = emptyList<RawLeg>()
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "id" -> id = r.nextString()
                "price" -> price = r.nextDouble()
                "dur" -> dur = r.nextInt()
                "arr" -> arr = r.nextString()
                "tr" -> tr = r.nextInt()
                "legs" -> legs = readList(r) { readLeg(it) }
                else -> r.skipValue()
            }
        }
        r.endObject()
        return RawOption(id, price, dur, arr, tr, legs)
    }

    private fun readLeg(r: JsonReader): RawLeg {
        r.beginArray()
        val mode = TransportMode.valueOf(r.nextString())
        val line = if (r.peek() == JsonToken.NULL) { r.nextNull(); null } else r.nextString()
        val leg = RawLeg(mode, line, r.nextString(), r.nextString(), r.nextString(), r.nextString(), r.nextInt())
        r.endArray()
        return leg
    }

    private companion object {
        const val ASSET = "routes_mock.json"
        @Volatile var cached: Data? = null
    }
}
