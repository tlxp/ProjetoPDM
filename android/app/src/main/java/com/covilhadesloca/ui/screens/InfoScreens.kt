package com.covilhadesloca.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.BusLine
import com.covilhadesloca.data.BusNetwork
import com.covilhadesloca.data.BusStop
import com.covilhadesloca.data.Place
import com.covilhadesloca.ui.Field
import com.covilhadesloca.data.PlaceCatalog
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Soft
import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import com.covilhadesloca.map.BaseMap
import com.covilhadesloca.map.MapHandle
import com.covilhadesloca.map.MapInsets
import com.covilhadesloca.map.rememberLocationPermission
import com.covilhadesloca.map.rememberUserLocation

/**
 * "Paragens": mapa da Covilhã com os terminais e as paragens da Covilhã Mobilidade.
 * Terminal (marcador ou cartão) -> planear viagem até lá; paragem -> painel com as linhas.
 */
@Composable
fun StopsScreen(onSelect: (Place) -> Unit, onPlanStop: (Place, Field) -> Unit) {
    val stops = listOf(PlaceCatalog.busTerminal, PlaceCatalog.trainStation)
    val density = LocalDensity.current
    var map by remember { mutableStateOf<MapHandle?>(null) }
    val userLocation = rememberUserLocation(rememberLocationPermission().granted)
    val currentOnSelect by rememberUpdatedState(onSelect)
    var selectedStop by remember { mutableStateOf<BusStop?>(null) }
    var shownLine by remember { mutableStateOf<BusLine?>(null) }

    LaunchedEffect(map, shownLine) {
        val m = map ?: return@LaunchedEffect
        val line = shownLine
        m.showBusLine(line)
        if (line == null) m.showBusStops(BusNetwork.stops) else {
            m.showBusStops(BusNetwork.stopsOf(line), line.colorHex)
            val pad = with(density) { 24.dp.roundToPx() }
            m.fit(line.path, MapInsets(pad, with(density) { 96.dp.roundToPx() }, pad, pad))
        }
    }

    LaunchedEffect(map) {
        val m = map ?: return@LaunchedEffect
        m.showPlaces(stops)
        val pad = with(density) { 24.dp.roundToPx() }
        m.fit(PlaceCatalog.covilhaPlaces.map { it.coordinates }, MapInsets(pad, pad, pad, pad), animate = false)
        m.map.addOnMapClickListener { latLng ->
            m.placeNameAt(latLng)?.let { name ->
                stops.firstOrNull { it.name == name }?.let { currentOnSelect(it) }
                return@addOnMapClickListener true
            }
            val stop = m.busStopIdAt(latLng)?.let { BusNetwork.byId(it) } ?: return@addOnMapClickListener false
            selectedStop = stop
            true
        }
    }
    LaunchedEffect(map, userLocation) { map?.showUserLocation(userLocation) }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("Paragens", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("Toca numa paragem para ver as linhas, ou num terminal para planear a viagem.", color = Muted)
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            BaseMap(Modifier.fillMaxSize(), cornerRadius = 20.dp) { map = it }
            shownLine?.let { line ->
                LineChip(
                    line, BusNetwork.stopsOf(line).size,
                    onClose = { shownLine = null },
                    modifier = Modifier.align(Alignment.TopCenter).padding(10.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        stops.forEach { place ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Soft)
                    .clickable { onSelect(place) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.LocationOn, null, Modifier.size(30.dp))
                Spacer(Modifier.size(14.dp))
                Column {
                    Text(place.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(place.subtitle, color = Muted)
                }
            }
        }
    }

    selectedStop?.let { stop ->
        StopSheet(
            stop,
            onDismiss = { selectedStop = null },
            onGoTo = { selectedStop = null; onPlanStop(stop.toPlace(), Field.DESTINATION) },
            onStartFrom = { selectedStop = null; onPlanStop(stop.toPlace(), Field.ORIGIN) },
            onShowLine = { shownLine = it; selectedStop = null },
        )
    }
}

@Composable
fun HelpScreen() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("Como chegar à Covilhã", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        GuideBlock(
            "Comboio (CP)",
            "Linha da Beira Baixa: Lisboa e Guarda ligam à Covilhã com Intercidades e Regionais. " +
                "A estação fica fora do centro; há autocarro urbano para a cidade.",
        )
        GuideBlock(
            "Rede Expressos",
            "Lisboa (Sete Rios) – Covilhã em cerca de 3 h 25 min, com partidas aproximadamente de 3 em 3 horas. " +
                "Chega à Central de Camionagem.",
        )
        GuideBlock(
            "FlixBus",
            "Porto e Viseu ligam à Covilhã com poucas partidas por dia. Convém confirmar o horário do dia.",
        )
        GuideBlock(
            "Dentro da cidade",
            "Rede urbana Covilhã Mobilidade (Transdev), bilhete simples a cerca de 1,50 €. " +
                "O centro é bastante inclinado: confirma o tempo a pé antes de decidir.",
        )
        Text("Os preços e horários são estimativas. Sem informação em tempo real.", color = Muted, fontSize = 14.sp)
    }
}

@Composable
private fun GuideBlock(title: String, text: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Soft)
            .padding(16.dp),
    ) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 19.sp)
        Spacer(Modifier.height(4.dp))
        Text(text, color = Muted, fontSize = 16.sp)
    }
}
