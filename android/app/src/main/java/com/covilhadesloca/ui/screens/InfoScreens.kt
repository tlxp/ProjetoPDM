package com.covilhadesloca.ui.screens

import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import com.covilhadesloca.data.BusLine
import com.covilhadesloca.data.BusNetwork
import com.covilhadesloca.data.BusStop
import com.covilhadesloca.map.BaseMap
import com.covilhadesloca.map.MapHandle
import com.covilhadesloca.map.MapInsets
import com.covilhadesloca.map.rememberLocationPermission
import com.covilhadesloca.map.rememberUserLocation
import com.covilhadesloca.ui.Field
import com.covilhadesloca.ui.OnAccent
import com.covilhadesloca.ui.HeroStart
import com.covilhadesloca.ui.LogoBackground
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.Companies
import com.covilhadesloca.data.Company
import com.covilhadesloca.data.Place
import com.covilhadesloca.data.PlaceCatalog
import com.covilhadesloca.ui.Accent
import com.covilhadesloca.ui.AccentDark
import com.covilhadesloca.ui.LogoCircle
import com.covilhadesloca.ui.CompanyLogo
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.LineGrey
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.Soft

// ======================================================================================
// PARAGENS
// ======================================================================================

/** Filtro por tipo de transporte. `urban`: paragens da Covilhã Mobilidade; `places`: terminais que mostra. */
private enum class StopFilter(val label: String, val urban: Boolean, val places: List<Place>) {
    ALL("Todas", true, listOf(PlaceCatalog.busTerminal, PlaceCatalog.trainStation)),
    URBAN("Urbano", true, listOf(PlaceCatalog.busTerminal)),
    EXPRESS("Expresso", false, listOf(PlaceCatalog.busTerminal)), // Rede Expressos / FlixBus
    TRAIN("Comboio", false, listOf(PlaceCatalog.trainStation)),
}

/**
 * "Paragens": mapa da Covilhã com os terminais e as paragens da Covilhã Mobilidade.
 * Terminal (marcador ou cartão) -> planear viagem até lá; paragem -> painel com as linhas.
 */
@Composable
fun StopsScreen(onSelect: (Place) -> Unit, onPlanStop: (Place, Field) -> Unit) {
    var filter by remember { mutableStateOf(StopFilter.ALL) }
    val stops = filter.places
    val density = LocalDensity.current
    var map by remember { mutableStateOf<MapHandle?>(null) }
    val userLocation = rememberUserLocation(rememberLocationPermission().granted)
    val currentOnSelect by rememberUpdatedState(onSelect)
    var selectedStop by remember { mutableStateOf<BusStop?>(null) }
    var shownLine by remember { mutableStateOf<BusLine?>(null) }

    LaunchedEffect(map, shownLine, filter) {
        val m = map ?: return@LaunchedEffect
        val line = shownLine
        m.showBusLine(line)
        if (line == null) m.showBusStops(if (filter.urban) BusNetwork.stops else emptyList()) else {
            m.showBusStops(BusNetwork.stopsOf(line), line.colorHex)
            val pad = with(density) { 24.dp.roundToPx() }
            m.fit(line.path, MapInsets(pad, with(density) { 96.dp.roundToPx() }, pad, pad))
        }
    }

    LaunchedEffect(map, filter) { map?.showPlaces(stops) }

    LaunchedEffect(map) {
        val m = map ?: return@LaunchedEffect
        val pad = with(density) { 24.dp.roundToPx() }
        m.fit(PlaceCatalog.covilhaPlaces.map { it.coordinates }, MapInsets(pad, pad, pad, pad), animate = false)
        m.map.addOnMapClickListener { latLng ->
            m.placeNameAt(latLng)?.let { name ->
                StopFilter.ALL.places.firstOrNull { it.name == name }?.let { currentOnSelect(it) }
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
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StopFilter.entries.forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f; shownLine = null },
                    label = { Text(f.label) },
                )
            }
        }
        if (filter == StopFilter.URBAN) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BusNetwork.lines.values.forEach { line ->
                    FilterChip(
                        selected = shownLine == line,
                        onClick = { shownLine = if (shownLine == line) null else line },
                        label = { Text(line.code) },
                        leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(lineColor(line.code))) },
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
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

// ======================================================================================
// AJUDA
// ======================================================================================

private data class Faq(val question: String, val answer: String)

private val faqs = listOf(
    Faq(
        "Os horários são em tempo real?",
        "Não. Mostramos os horários programados das companhias. Atrasos e cancelamentos não aparecem.",
    ),
    Faq(
        "Os preços são exatos?",
        "São estimativas. O bilhete urbano ronda 1,50 € e os interurbanos e o comboio dependem da distância. Confirma sempre o preço na companhia antes de comprar.",
    ),
    Faq(
        "A estação de comboios fica longe do centro?",
        "Fica fora do centro. Por isso a app propõe autocarro urbano ou ir a pé a partir da estação, consoante o destino.",
    ),
    Faq(
        "Como escolho um local no mapa?",
        "Em Planear a viagem toca em «Escolher no mapa», arrasta o mapa para mover o pino e confirma o local.",
    ),
    Faq(
        "Porque não encontra rotas?",
        "Por agora só estão cobertas a Covilhã e as cidades ligadas por comboio e autocarro expresso. Tenta outra hora ou outro destino.",
    ),
)

@Composable
fun HelpScreen() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(20.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(HeroStart, AccentDark)))
                .padding(22.dp),
        ) {
            Text("AJUDA", color = OnAccent.copy(alpha = 0.7f), fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(6.dp))
            Text("Chegar e andar na Covilhã", color = OnAccent, fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 31.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                "Comboio, autocarro expresso ou rede urbana: o que escolher, onde sair e quanto custa, mais ou menos.",
                color = OnAccent.copy(alpha = 0.85f), fontSize = 16.sp,
            )
        }

        SectionTitle("Como chegar à Covilhã")
        TransportHelp(
            Companies.cp,
            "Linha da Beira Baixa, com Intercidades e Regionais desde Lisboa, Guarda e Castelo Branco.",
            listOf("Estação fora do centro", "Mais confortável em viagens longas"),
        )
        TransportHelp(
            Companies.redeExpressos,
            "Lisboa (Sete Rios) – Covilhã em cerca de 3 h 25 min, com partidas de cerca de 3 em 3 horas.",
            listOf("Chega à Central de Camionagem", "Mais barato que o comboio"),
        )
        TransportHelp(
            Companies.flixbus,
            "Liga o Porto e Viseu à Covilhã, com poucas partidas por dia.",
            listOf("Poucas partidas: confirma o dia", "Chega à Central de Camionagem"),
        )

        SectionTitle("Dentro da cidade")
        TransportHelp(
            Companies.covilhaMobilidade,
            "Rede urbana com 16 linhas (operada pela Transdev), incluindo a Serra Shuttle. Bilhete simples a cerca de 1,50 €.",
            listOf("O centro é inclinado: vê o tempo a pé", "Transbordos contam como uma só viagem"),
        )

        SectionTitle("Perguntas frequentes")
        faqs.forEach { FaqItem(it) }

        Spacer(Modifier.height(16.dp))
        Text("Preços e horários são estimativas. Sem informação em tempo real.", color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Spacer(Modifier.height(26.dp))
    Text(text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun TransportHelp(company: Company, text: String, tips: List<String>) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Soft)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoCircle(company, 56.dp)
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f)) {
                Text(company.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(company.kind, color = Muted, fontSize = 14.sp)
            }
            val icon = if (company.mode == com.covilhadesloca.data.TransportMode.TRAIN) Icons.Filled.Train else Icons.Filled.DirectionsBus
            Box(Modifier.size(36.dp).clip(CircleShape).background(Ink), contentAlignment = Alignment.Center) {
                Icon(icon, company.kind, Modifier.size(20.dp), tint = Paper)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(text, fontSize = 16.sp, lineHeight = 22.sp)
        Spacer(Modifier.height(10.dp))
        tips.forEach { tip ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(Accent))
                Spacer(Modifier.size(10.dp))
                Text(tip, fontSize = 14.sp, color = Ink)
            }
        }
    }
}

@Composable
private fun FaqItem(faq: Faq) {
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Soft)
            .clickable { open = !open }
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(faq.question, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = Accent)
        }
        AnimatedVisibility(open) {
            Text(faq.answer, Modifier.padding(top = 8.dp), color = Muted, fontSize = 15.sp, lineHeight = 21.sp)
        }
    }
}
