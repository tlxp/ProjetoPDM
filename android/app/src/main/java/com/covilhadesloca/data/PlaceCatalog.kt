package com.covilhadesloca.data

import java.text.Normalizer

/**
 * Catálogo de locais com as coordenadas das paragens reais da rede do motor do Zé (data-engine).
 * A lista é a mesma de data-engine/src/export_mock.py: os nomes têm de coincidir com os do
 * ficheiro assets/routes_mock.json (é por nome que o mock encontra as rotas).
 */
object PlaceCatalog {
    val covilhaCenter = Coordinates(40.2806, -7.5040)

    val cities = listOf(
        Place("Lisboa · Santa Apolónia", "Estação CP", Coordinates(38.7158, -9.1207)),
        Place("Lisboa · Oriente", "Estação CP", Coordinates(38.7678, -9.0991)),
        Place("Porto · Campanhã", "Estação CP · FlixBus", Coordinates(41.1486, -8.5854)),
        Place("Porto · Aeroporto", "FlixBus", Coordinates(41.237, -8.67)),
        Place("Guarda", "Estação CP", Coordinates(40.5515, -7.2393)),
        Place("Castelo Branco", "Estação CP", Coordinates(39.8181, -7.4907)),
        Place("Fundão", "Estação CP", Coordinates(40.1414, -7.4964)),
        Place("Entroncamento", "Estação CP", Coordinates(39.4617, -8.4739)),
        Place("Abrantes", "Estação CP", Coordinates(39.4402, -8.1943)),
        Place("Belmonte · Manteigas", "Estação CP", Coordinates(40.3333, -7.3363)),
    )

    val covilhaPlaces = listOf(
        Place("Covilhã · Terminal Rodoviário", "FlixBus · Autocarros urbanos", Coordinates(40.2738, -7.4984)),
        Place("Covilhã · Estação CP", "Linha da Beira Baixa", Coordinates(40.2775, -7.4961)),
        Place("UBI", "Covilhã", Coordinates(40.2779, -7.5086)),
        Place("UBI · Pólo IV", "Covilhã", Coordinates(40.2888, -7.5151)),
        Place("UBI · Pólo III", "Covilhã", Coordinates(40.2686, -7.4941)),
        Place("UBI · Ação Social", "Covilhã", Coordinates(40.2737, -7.5074)),
        Place("Praça do Município", "Covilhã", Coordinates(40.2805, -7.5042)),
        Place("Jardim Público", "Covilhã", Coordinates(40.2841, -7.5051)),
        Place("Mercado Municipal", "Covilhã", Coordinates(40.279, -7.5046)),
        Place("Biblioteca Municipal", "Covilhã", Coordinates(40.2756, -7.4988)),
        Place("Hospital", "Covilhã", Coordinates(40.2652, -7.4922)),
        Place("Shopping Sporting", "Covilhã", Coordinates(40.2803, -7.5026)),
        Place("Serra Shopping", "Covilhã", Coordinates(40.2704, -7.5016)),
        Place("Estádio Municipal", "Covilhã", Coordinates(40.2832, -7.5128)),
        Place("Parque Industrial Canhoso", "Covilhã", Coordinates(40.2899, -7.483)),
        Place("Tortosendo", "Junta de Freguesia", Coordinates(40.2352, -7.5279)),
        Place("Boidobra", "Terminal", Coordinates(40.2484, -7.497)),
        Place("Pousada da Serra da Estrela", "Covilhã", Coordinates(40.2924, -7.5329)),
    )

    val busTerminal: Place = covilhaPlaces.first { it.name == "Covilhã · Terminal Rodoviário" }
    val trainStation: Place = covilhaPlaces.first { it.name == "Covilhã · Estação CP" }

    val all: List<Place> = cities + covilhaPlaces

    /** Paragens da Covilhã Mobilidade (preenchido por BusNetwork.init). Entram na pesquisa por texto. */
    var busStops: List<Place> = emptyList()

    fun search(query: String): List<Place> {
        val q = normalize(query)
        if (q.isBlank()) return emptyList()
        val known = all.filter { normalize(it.name).contains(q) || normalize(it.subtitle).contains(q) }
        val stops = busStops.filter { stop -> normalize(stop.name).contains(q) && known.none { it.name == stop.name } }
        return known + stops.take(8)
    }

    /** "Geocoding inverso" mock: o local do catálogo mais próximo (< 400 m) ou as coordenadas. */
    fun reverseGeocode(c: Coordinates): Place {
        val nearest = all.minByOrNull { haversineKm(it.coordinates, c) }
        if (nearest != null && haversineKm(nearest.coordinates, c) < 0.4) {
            return nearest.copy(coordinates = c)
        }
        return Place("Local selecionado", "%.4f, %.4f".format(c.lat, c.lng), c)
    }

    /** Local do catálogo mais próximo dentro de [maxKm], ou null. Usado para ligar pontos livres do mapa a rotas pré-calculadas. */
    fun nearest(c: Coordinates, maxKm: Double): Place? =
        all.minByOrNull { haversineKm(it.coordinates, c) }?.takeIf { haversineKm(it.coordinates, c) <= maxKm }

    fun isInCovilha(c: Coordinates): Boolean = haversineKm(c, covilhaCenter) < 8.0

    private fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
}
