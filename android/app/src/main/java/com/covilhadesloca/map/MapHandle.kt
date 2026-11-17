package com.covilhadesloca.map

import android.graphics.PointF
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.covilhadesloca.data.BusLine
import com.covilhadesloca.data.BusStop
import com.covilhadesloca.data.Coordinates
import com.covilhadesloca.data.Place
import com.covilhadesloca.data.RouteLeg
import com.covilhadesloca.data.TransportMode
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdate
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.textAnchor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloWidth
import org.maplibre.android.style.layers.PropertyFactory.textOffset
import org.maplibre.android.style.layers.PropertyFactory.textOptional
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** Cores por modo de transporte (iguais no mapa e na legenda). */
object ModeColors {
    fun of(mode: TransportMode): Color = when (mode) {
        TransportMode.WALK -> Color(0xFF6B7280)
        TransportMode.BUS -> Color(0xFF2563EB)
        TransportMode.METRO -> Color(0xFFEAB308)
        TransportMode.TRAIN -> Color(0xFF16A34A)
    }

    fun hex(mode: TransportMode): String = "#%06X".format(of(mode).toArgb() and 0xFFFFFF)

    fun label(mode: TransportMode): String = when (mode) {
        TransportMode.WALK -> "A pé"
        TransportMode.BUS -> "Autocarro"
        TransportMode.METRO -> "Metro"
        TransportMode.TRAIN -> "Comboio"
    }
}

/** Margens (em px) a deixar livres ao enquadrar o mapa, p. ex. por causa de um cartão em baixo. */
data class MapInsets(val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0)

/**
 * Tudo o que os ecrãs fazem ao mapa: rota, locais, ponto azul e câmara.
 * As camadas são criadas uma vez (vazias) e depois só se trocam os dados das fontes GeoJSON.
 */
class MapHandle internal constructor(
    private val view: MapView,
    val map: MapLibreMap,
    private val style: Style,
) {
    private val ink = "#1B1B1B"
    private val font = arrayOf("Noto Sans Regular")
    private val fontBold = arrayOf("Noto Sans Bold")

    init {
        map.uiSettings.isLogoEnabled = false
        map.setMaxZoomPreference(18.0)
        addSourcesAndLayers()
    }

    // ---------- Dados ----------

    /** Desenha os troços (linha por modo, a pé tracejado) e as paragens de início/transbordo/fim. */
    fun showRoute(legs: List<RouteLeg>) {
        val lines = legs.filter { it.path.size >= 2 }.map { leg ->
            Feature.fromGeometry(LineString.fromLngLats(leg.path.map { it.toPoint() })).apply {
                addStringProperty("mode", leg.mode.name)
                addStringProperty("color", ModeColors.hex(leg.mode))
            }
        }
        val stops = buildList {
            legs.forEachIndexed { i, leg ->
                val start = leg.path.firstOrNull() ?: return@forEachIndexed
                // No início de cada troço com transporte mostra-se a paragem (com a cor do modo).
                add(stopFeature(start, leg.fromStop, if (i == 0) "end" else "stop", leg.mode))
            }
            legs.lastOrNull()?.let { last ->
                last.path.lastOrNull()?.let { add(stopFeature(it, last.toStop, "end", last.mode)) }
            }
        }
        source(ROUTE_SRC)?.setGeoJson(FeatureCollection.fromFeatures(lines))
        source(ROUTE_STOPS_SRC)?.setGeoJson(FeatureCollection.fromFeatures(stops))
    }

    /** Marcadores de locais (paragens, terminais, cidades), com nome. */
    fun showPlaces(places: List<Place>) {
        val features = places.map { p ->
            Feature.fromGeometry(p.coordinates.toPoint()).apply { addStringProperty("name", p.name) }
        }
        source(PLACES_SRC)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    /** Paragens da rede urbana (Covilhã Mobilidade), com contorno `colorHex`. Lista vazia esconde. */
    fun showBusStops(stops: List<BusStop>, colorHex: String = ModeColors.hex(TransportMode.BUS)) {
        val features = stops.map { s ->
            Feature.fromGeometry(s.coordinates.toPoint()).apply {
                addStringProperty("id", s.id)
                addStringProperty("name", s.name)
                addStringProperty("color", colorHex)
            }
        }
        source(BUS_SRC)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    /** Traçado de uma linha de autocarro, na cor da linha (null esconde). */
    fun showBusLine(line: BusLine?) {
        val features = if (line == null || line.path.size < 2) emptyList() else listOf(
            Feature.fromGeometry(LineString.fromLngLats(line.path.map { it.toPoint() })).apply {
                addStringProperty("color", line.colorHex)
            },
        )
        source(BUS_LINE_SRC)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    /** Id da paragem de autocarro tocada no mapa, ou null. */
    fun busStopIdAt(latLng: LatLng): String? {
        val point = map.projection.toScreenLocation(latLng)
        val area = android.graphics.RectF(point.x - 30, point.y - 30, point.x + 30, point.y + 30)
        return map.queryRenderedFeatures(area, BUS_DOT, BUS_LABEL)
            .minByOrNull {
                val p = (it.geometry() as? Point) ?: return@minByOrNull Double.MAX_VALUE
                val sp = map.projection.toScreenLocation(LatLng(p.latitude(), p.longitude()))
                ((sp.x - point.x) * (sp.x - point.x) + (sp.y - point.y) * (sp.y - point.y)).toDouble()
            }
            ?.getStringProperty("id")
    }

    /** Ponto azul da localização atual (null esconde). */
    fun showUserLocation(c: Coordinates?) {
        val features = if (c == null) emptyList() else listOf(Feature.fromGeometry(c.toPoint()))
        source(USER_SRC)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    /** Nome do local tocado no mapa (camada de locais), ou null. */
    fun placeNameAt(latLng: LatLng): String? {
        val point = map.projection.toScreenLocation(latLng)
        val area = android.graphics.RectF(point.x - 30, point.y - 30, point.x + 30, point.y + 30)
        return map.queryRenderedFeatures(area, PLACES_DOT, PLACES_LABEL)
            .firstOrNull()?.getStringProperty("name")
    }

    // ---------- Câmara ----------

    /** Enquadra todos os pontos. Com um só ponto, centra nele com zoom de rua. */
    fun fit(points: List<Coordinates>, insets: MapInsets, animate: Boolean = true, singlePointZoom: Double = 16.0) {
        val distinct = points.distinct()
        if (distinct.isEmpty()) return
        if (distinct.size == 1) {
            moveTo(distinct[0], singlePointZoom, insets, animate)
            return
        }
        val bounds = LatLngBounds.Builder().apply { distinct.forEach { include(it.toLatLng()) } }.build()
        val update = CameraUpdateFactory.newLatLngBounds(bounds, insets.left, insets.top, insets.right, insets.bottom)
        apply(update, animate)
    }

    fun moveTo(c: Coordinates, zoom: Double, insets: MapInsets = MapInsets(), animate: Boolean = true) {
        val position = CameraPosition.Builder()
            .target(c.toLatLng())
            .zoom(zoom)
            .padding(insets.left.toDouble(), insets.top.toDouble(), insets.right.toDouble(), insets.bottom.toDouble())
            .build()
        apply(CameraUpdateFactory.newCameraPosition(position), animate)
    }

    /** Coordenadas do ponto do ecrã (px, relativo ao mapa). Usado pelo pino fixo do "escolher no mapa". */
    fun coordinatesAt(x: Float, y: Float): Coordinates {
        val latLng = map.projection.fromScreenLocation(PointF(x, y))
        return Coordinates(latLng.latitude, latLng.longitude)
    }

    val width: Int get() = view.width
    val height: Int get() = view.height

    private fun apply(update: CameraUpdate, animate: Boolean) {
        if (animate) map.animateCamera(update, 700) else map.moveCamera(update)
    }

    // ---------- Camadas ----------

    private fun addSourcesAndLayers() {
        val empty = FeatureCollection.fromFeatures(emptyList())
        listOf(BUS_LINE_SRC, BUS_SRC, PLACES_SRC, ROUTE_SRC, ROUTE_STOPS_SRC, USER_SRC).forEach { style.addSource(GeoJsonSource(it, empty)) }

        // Linha de autocarro escolhida (informativo): contorno branco + cor da linha
        style.addLayer(
            LineLayer(BUS_LINE_CASING, BUS_LINE_SRC).withProperties(
                lineColor("#FFFFFF"), lineWidth(9f),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )
        style.addLayer(
            LineLayer(BUS_LINE, BUS_LINE_SRC).withProperties(
                lineColor(Expression.toColor(Expression.get("color"))), lineWidth(5f),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            ),
        )

        // Paragens de autocarro (por baixo de tudo): pequenas de longe, com nome de perto
        style.addLayer(
            CircleLayer(BUS_DOT, BUS_SRC).withProperties(
                circleRadius(
                    Expression.interpolate(
                        Expression.linear(), Expression.zoom(),
                        Expression.stop(11, 1.5f), Expression.stop(14, 3.5f), Expression.stop(17, 7f),
                    ),
                ),
                circleColor("#FFFFFF"),
                circleStrokeColor(Expression.toColor(Expression.get("color"))),
                circleStrokeWidth(
                    Expression.interpolate(
                        Expression.linear(), Expression.zoom(),
                        Expression.stop(11, 1f), Expression.stop(15, 2.5f),
                    ),
                ),
            ),
        )
        style.addLayer(
            SymbolLayer(BUS_LABEL, BUS_SRC).withProperties(
                textField(Expression.get("name")), textFont(font), textSize(11f),
                textColor(Expression.toColor(Expression.get("color"))), textHaloColor("#FFFFFF"), textHaloWidth(1.5f),
                textAnchor(Property.TEXT_ANCHOR_TOP), textOffset(arrayOf(0f, 0.9f)), textOptional(true),
            ).apply { minZoom = 15.5f },
        )

        // Locais (por baixo da rota)
        style.addLayer(
            CircleLayer(PLACES_DOT, PLACES_SRC).withProperties(
                circleRadius(6f), circleColor(ink), circleStrokeColor("#FFFFFF"), circleStrokeWidth(2.5f),
            ),
        )
        style.addLayer(
            SymbolLayer(PLACES_LABEL, PLACES_SRC).withProperties(
                textField(Expression.get("name")), textFont(fontBold), textSize(13f),
                textColor(ink), textHaloColor("#FFFFFF"), textHaloWidth(2f),
                textAnchor(Property.TEXT_ANCHOR_TOP), textOffset(arrayOf(0f, 0.8f)), textOptional(true),
            ),
        )

        // Rota: contorno branco (destaca-se das estradas pretas) + linha colorida; a pé = tracejado.
        val isWalk = Expression.eq(Expression.get("mode"), Expression.literal(TransportMode.WALK.name))
        style.addLayer(
            LineLayer(ROUTE_CASING, ROUTE_SRC).withProperties(
                lineColor("#FFFFFF"), lineWidth(10f),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            ).withFilter(Expression.not(isWalk)),
        )
        style.addLayer(
            LineLayer(ROUTE_LINE, ROUTE_SRC).withProperties(
                lineColor(Expression.toColor(Expression.get("color"))), lineWidth(6f),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            ).withFilter(Expression.not(isWalk)),
        )
        style.addLayer(
            LineLayer(ROUTE_WALK, ROUTE_SRC).withProperties(
                lineColor(ModeColors.hex(TransportMode.WALK)), lineWidth(4.5f),
                lineCap(Property.LINE_CAP_ROUND), lineDasharray(arrayOf(0.1f, 2f)),
            ).withFilter(isWalk),
        )

        // Paragens da rota
        val isEnd = Expression.eq(Expression.get("kind"), Expression.literal("end"))
        style.addLayer(
            CircleLayer(ROUTE_STOPS, ROUTE_STOPS_SRC).withProperties(
                circleRadius(Expression.switchCase(isEnd, Expression.literal(8f), Expression.literal(6f))),
                circleColor(Expression.switchCase(isEnd, Expression.literal(ink), Expression.literal("#FFFFFF"))),
                circleStrokeColor(
                    Expression.switchCase(isEnd, Expression.literal("#FFFFFF"), Expression.toColor(Expression.get("color"))),
                ),
                circleStrokeWidth(3f),
            ),
        )
        style.addLayer(
            SymbolLayer(ROUTE_STOPS_LABEL, ROUTE_STOPS_SRC).withProperties(
                textField(Expression.get("name")), textFont(font), textSize(12f),
                textColor(ink), textHaloColor("#FFFFFF"), textHaloWidth(2f),
                textAnchor(Property.TEXT_ANCHOR_TOP), textOffset(arrayOf(0f, 1f)), textOptional(true),
            ),
        )

        // Localização atual (por cima de tudo)
        style.addLayer(
            CircleLayer(USER_HALO, USER_SRC).withProperties(circleRadius(18f), circleColor("rgba(37, 99, 235, 0.2)")),
        )
        style.addLayer(
            CircleLayer(USER_DOT, USER_SRC).withProperties(
                circleRadius(7f), circleColor("#2563EB"), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f),
            ),
        )
    }

    private fun source(id: String): GeoJsonSource? = style.getSourceAs(id)

    private fun stopFeature(c: Coordinates, name: String, kind: String, mode: TransportMode) =
        Feature.fromGeometry(c.toPoint()).apply {
            addStringProperty("name", name)
            addStringProperty("kind", kind)
            addStringProperty("color", ModeColors.hex(mode))
        }

    private companion object {
        const val BUS_LINE_SRC = "cd-bus-line"
        const val BUS_SRC = "cd-bus"
        const val PLACES_SRC = "cd-places"
        const val ROUTE_SRC = "cd-route"
        const val ROUTE_STOPS_SRC = "cd-route-stops"
        const val USER_SRC = "cd-user"

        const val BUS_LINE_CASING = "cd-bus-line-casing"
        const val BUS_LINE = "cd-bus-line-layer"
        const val BUS_DOT = "cd-bus-dot"
        const val BUS_LABEL = "cd-bus-label"
        const val PLACES_DOT = "cd-places-dot"
        const val PLACES_LABEL = "cd-places-label"
        const val ROUTE_CASING = "cd-route-casing"
        const val ROUTE_LINE = "cd-route-line"
        const val ROUTE_WALK = "cd-route-walk"
        const val ROUTE_STOPS = "cd-route-stops"
        const val ROUTE_STOPS_LABEL = "cd-route-stops-label"
        const val USER_HALO = "cd-user-halo"
        const val USER_DOT = "cd-user-dot"
    }
}

internal fun Coordinates.toPoint(): Point = Point.fromLngLat(lng, lat)
internal fun Coordinates.toLatLng(): LatLng = LatLng(lat, lng)
