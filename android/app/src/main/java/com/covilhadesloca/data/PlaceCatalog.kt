package com.covilhadesloca.data

import java.text.Normalizer

/**
 * Catálogo local de locais (mock do autocomplete do Diogo).
 * Quando houver endpoint de autocomplete, substitui-se `search` por uma chamada à API.
 */
object PlaceCatalog {
    val covilhaCenter = Coordinates(40.2806, -7.5040)

    val busTerminal = Place("Covilhã, Central de Camionagem", "Rede Expressos · FlixBus", Coordinates(40.2737, -7.4982))
    val trainStation = Place("Covilhã, Estação CP", "Linha da Beira Baixa", Coordinates(40.2775, -7.4961))

    val cities = listOf(
        Place("Lisboa", "Sete Rios", Coordinates(38.7418, -9.1685)),
        Place("Porto", "Campanhã", Coordinates(41.1488, -8.5855)),
        Place("Coimbra", "Coimbra-B", Coordinates(40.2033, -8.4103)),
        Place("Viseu", "Terminal rodoviário", Coordinates(40.6566, -7.9139)),
        Place("Guarda", "Estação", Coordinates(40.5373, -7.2679)),
        Place("Castelo Branco", "Estação", Coordinates(39.8222, -7.4909)),
        Place("Fundão", "Estação", Coordinates(40.1383, -7.5001)),
        Place("Belmonte", "Centro", Coordinates(40.3600, -7.3500)),
    )

    val covilhaPlaces = listOf(
        busTerminal,
        trainStation,
        Place("UBI · Faculdade de Engenharia", "Covilhã", Coordinates(40.2775, -7.5095)),
        Place("UBI · Pólo das Ciências Sociais", "Covilhã", Coordinates(40.2822, -7.5115)),
        Place("Pelourinho", "Covilhã, centro histórico", Coordinates(40.2832, -7.5021)),
        Place("Praça do Município", "Covilhã", Coordinates(40.2827, -7.5037)),
        Place("Hospital Pêro da Covilhã", "Covilhã", Coordinates(40.2741, -7.5070)),
        Place("Jardim Público", "Covilhã", Coordinates(40.2811, -7.5062)),
        Place("Parque Industrial", "Covilhã", Coordinates(40.2610, -7.4890)),
    )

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

    fun isInCovilha(c: Coordinates): Boolean = haversineKm(c, covilhaCenter) < 8.0

    private fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
}
