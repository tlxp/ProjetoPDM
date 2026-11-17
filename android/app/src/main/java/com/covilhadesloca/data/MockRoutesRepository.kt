package com.covilhadesloca.data

import kotlinx.coroutines.delay
import java.time.LocalTime
import kotlin.math.roundToInt

/**
 * Dados falsos mas plausíveis, no mesmo formato da API real. Permite desenvolver
 * todos os ecrãs sem backend. Trocar por RemoteRoutesRepository em AppConfig.USE_MOCK.
 */
class MockRoutesRepository : RoutesRepository {

    private data class Node(val name: String, val coords: Coordinates)
    private data class Seg(val mode: TransportMode, val line: String?, val minutes: Int)

    override suspend fun search(
        origin: Coordinates,
        destination: Coordinates,
        departureTime: String,
        sortBy: SortBy,
    ): List<RouteOption> {
        delay(900) // simula latência para se ver o estado "a carregar"
        val start = startMinutes(departureTime)
        val originLocal = PlaceCatalog.isInCovilha(origin)
        val destLocal = PlaceCatalog.isInCovilha(destination)
        val originPlace = PlaceCatalog.reverseGeocode(origin)
        val destPlace = PlaceCatalog.reverseGeocode(destination)

        return when {
            originLocal && destLocal -> within(originPlace, destPlace, start)
            originLocal != destLocal -> {
                val remote = if (originLocal) destPlace else originPlace
                val local = if (originLocal) originPlace else destPlace
                intercity(remote, local, towardsCovilha = destLocal, start = start)
            }
            else -> emptyList()
        }
    }

    // ---- Dentro da Covilhã -------------------------------------------------------------

    private fun within(from: Place, to: Place, start: Int): List<RouteOption> {
        val km = haversineKm(from.coordinates, to.coordinates)
        if (km < 0.1) return emptyList()
        val nodes2 = listOf(Node(from.name, from.coordinates), Node(to.name, to.coordinates))
        val line = listOf("1", "2", "3", "12", "UNI")[(from.name.length + to.name.length) % 5]
        val out = mutableListOf<RouteOption>()

        val walk = (km * 1.3 / 4.5 * 60).roundToInt()
        if (walk <= 60) {
            out += assemble("w", nodes2, listOf(Seg(TransportMode.WALK, null, walk)), start, 0, 0.0)
        }
        val busMin = 6 + (km / 18 * 60).roundToInt()
        out += assemble("b1", nodes2, listOf(Seg(TransportMode.BUS, line, busMin)), start, 7, 1.50)

        val hub = Node(PlaceCatalog.busTerminal.name, PlaceCatalog.busTerminal.coordinates)
        out += assemble(
            "b2",
            listOf(nodes2[0], hub, nodes2[1]),
            listOf(
                Seg(TransportMode.BUS, "2", 6 + (haversineKm(from.coordinates, hub.coords) / 18 * 60).roundToInt()),
                Seg(TransportMode.BUS, "12", 6 + (haversineKm(hub.coords, to.coordinates) / 18 * 60).roundToInt()),
            ),
            start, 4, 1.50,
        )
        return out
    }

    // ---- Chegar à Covilhã (ou sair dela) -----------------------------------------------

    private fun intercity(remote: Place, local: Place, towardsCovilha: Boolean, start: Int): List<RouteOption> {
        val km = haversineKm(remote.coordinates, PlaceCatalog.busTerminal.coordinates)
        if (km > 450) return emptyList()

        val busMin = (km * 0.75 + 10).roundToInt()
        val busPrice = round2(km * 0.05)
        val trainMin = (km * 0.85 + 20).roundToInt()
        val trainPrice = round2(km * 0.086)

        val remoteNode = Node(remote.name, remote.coordinates)
        val localNode = Node(local.name, local.coordinates)
        val terminal = Node(PlaceCatalog.busTerminal.name, PlaceCatalog.busTerminal.coordinates)
        val station = Node(PlaceCatalog.trainStation.name, PlaceCatalog.trainStation.coordinates)

        fun urban(from: Node, to: Node, line: String) =
            Seg(TransportMode.BUS, line, 8 + (haversineKm(from.coords, to.coords) / 16 * 60).roundToInt())
        fun walk(from: Node, to: Node) =
            Seg(TransportMode.WALK, null, (haversineKm(from.coords, to.coords) * 1.3 / 4.5 * 60).roundToInt().coerceAtLeast(1))
        val bus = Seg(TransportMode.BUS, "Rede Expressos", busMin)
        val train = Seg(TransportMode.TRAIN, "IC", trainMin)

        val options = mutableListOf<RouteOption>()

        // Rede Expressos + autocarro urbano até ao destino
        val lastTerminalToDest = haversineKm(terminal.coords, localNode.coords)
        options += if (lastTerminalToDest < 0.3) {
            build("bus", listOf(remoteNode, terminal), listOf(bus), 15, busPrice, towardsCovilha, start)
        } else {
            build(
                "bus-urb", listOf(remoteNode, terminal, localNode),
                listOf(bus, urban(terminal, localNode, "2")), 15, round2(busPrice + 1.5), towardsCovilha, start,
            )
        }

        // Só autocarro interurbano + a pé (a mais barata: sem bilhete urbano)
        options += build(
            "bus-walk", listOf(remoteNode, terminal, localNode),
            listOf(bus, walk(terminal, localNode)), 25, busPrice, towardsCovilha, start,
        )

        // Comboio + a pé / autocarro urbano a partir da estação
        val stationToDest = haversineKm(station.coords, localNode.coords)
        options += if (stationToDest < 1.2) {
            build(
                "train-walk", listOf(remoteNode, station, localNode),
                listOf(train, walk(station, localNode)), 40, trainPrice, towardsCovilha, start,
            )
        } else {
            build(
                "train-urb", listOf(remoteNode, station, localNode),
                listOf(train, urban(station, localNode, "3")), 40, round2(trainPrice + 1.5), towardsCovilha, start,
            )
        }
        return options
    }

    /** Constrói a opção; se for a sair da Covilhã, inverte a ordem dos troços. */
    private fun build(
        id: String, nodes: List<Node>, segs: List<Seg>, wait: Int, price: Double,
        towardsCovilha: Boolean, start: Int,
    ): RouteOption {
        val n = if (towardsCovilha) nodes else nodes.reversed()
        val s = if (towardsCovilha) segs else segs.reversed()
        return assemble(id, n, s, start, wait, price)
    }

    // ---- Montagem ----------------------------------------------------------------------

    private fun startMinutes(departureTime: String): Int {
        return if (departureTime == "now" || departureTime.isBlank()) {
            LocalTime.now().let { it.hour * 60 + it.minute }
        } else {
            minutesOf(departureTime.substringAfter('T'))
        }
    }

    private fun assemble(
        id: String, nodes: List<Node>, segs: List<Seg>, start: Int, initialWait: Int, price: Double,
    ): RouteOption {
        var t = start + initialWait
        val firstDeparture = t
        val legs = mutableListOf<RouteLeg>()
        segs.forEachIndexed { i, seg ->
            if (i > 0 && seg.mode != TransportMode.WALK && segs[i - 1].mode != TransportMode.WALK) t += 10
            val dep = t
            t += seg.minutes
            legs += RouteLeg(
                mode = seg.mode,
                line = seg.line,
                fromStop = nodes[i].name,
                toStop = nodes[i + 1].name,
                departureTime = formatClock(dep),
                arrivalTime = formatClock(t),
                path = listOf(nodes[i].coords, nodes[i + 1].coords),
            )
        }
        val vehicles = segs.count { it.mode != TransportMode.WALK }
        return RouteOption(
            id = id,
            priceEuros = price,
            durationMinutes = t - firstDeparture,
            arrivalTime = formatClock(t),
            transfers = (vehicles - 1).coerceAtLeast(0),
            legs = legs,
        )
    }

    private fun round2(v: Double) = (v * 100).roundToInt() / 100.0
}
