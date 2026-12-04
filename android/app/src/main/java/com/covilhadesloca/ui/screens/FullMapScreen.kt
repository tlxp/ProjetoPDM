package com.covilhadesloca.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.RouteLeg
import com.covilhadesloca.data.RouteOption
import com.covilhadesloca.data.TransportMode
import com.covilhadesloca.map.BaseMap
import com.covilhadesloca.map.MapHandle
import com.covilhadesloca.map.MapInsets
import com.covilhadesloca.map.MapRoundButton
import com.covilhadesloca.map.RouteGeometry
import com.covilhadesloca.map.ModeColors
import com.covilhadesloca.map.rememberLocationPermission
import com.covilhadesloca.map.rememberUserLocation
import com.covilhadesloca.ui.BackButton
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.formatDuration
import com.covilhadesloca.ui.formatPrice

/** Rota desenhada no mapa em ecrã inteiro, com legenda das cores por modo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullMapScreen(option: RouteOption, onBack: () -> Unit) {
    val density = LocalDensity.current
    var map by remember { mutableStateOf<MapHandle?>(null) }
    var cardHeightPx by remember { mutableIntStateOf(0) }

    val userLocation = rememberUserLocation(rememberLocationPermission().granted)
    // Começa com o trajeto como vem da API e troca pelo que segue as ruas quando estiver pronto
    val legs by rememberSnappedLegs(option)
    val points = remember(legs) { legs.flatMap { it.path } }

    fun insets() = with(density) {
        MapInsets(
            left = 48.dp.roundToPx(), top = 96.dp.roundToPx(),
            right = 48.dp.roundToPx(), bottom = cardHeightPx + 40.dp.roundToPx(),
        )
    }

    var firstFit by remember { mutableStateOf(true) }
    LaunchedEffect(map, legs, cardHeightPx) {
        val m = map ?: return@LaunchedEffect
        m.showRoute(legs)
        if (cardHeightPx > 0) {
            m.fit(points, insets(), animate = !firstFit)
            firstFit = false
        }
    }
    LaunchedEffect(map, userLocation) { map?.showUserLocation(userLocation) }

    Box(Modifier.fillMaxSize()) {
        BaseMap(Modifier.fillMaxSize()) { map = it }
        BackButton(onBack, Modifier.statusBarsPadding().padding(16.dp))
        MapRoundButton(
            icon = Icons.Outlined.CenterFocusStrong,
            contentDescription = "Ver a rota toda",
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp),
        ) { map?.fit(points, insets()) }

        // Resumo + legenda
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { cardHeightPx = it.height }
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(Paper)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text("${option.departureTime} → ${option.arrivalTime}", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("${formatDuration(option.durationMinutes)} · ${formatPrice(option.priceEuros)}", color = Muted, fontSize = 16.sp)
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                option.legs.map { it.mode }.distinct().forEach { LegendItem(it) }
            }
        }
    }
}

@Composable
private fun LegendItem(mode: TransportMode, small: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (mode == TransportMode.WALK) {
            // tracejado, como no mapa
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(3) { Box(Modifier.size(5.dp).clip(RoundedCornerShape(50)).background(ModeColors.of(mode))) }
            }
        } else {
            Box(Modifier.width(22.dp).height(6.dp).clip(RoundedCornerShape(50)).background(ModeColors.of(mode)))
        }
        Spacer(Modifier.size(8.dp))
        Text(ModeColors.label(mode), fontSize = if (small) 13.sp else 15.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * Mini-mapa do detalhe da rota: o trajeto desenhado e enquadrado, sem gestos (para não lutar
 * com o scroll do ecrã). Tocar em qualquer sítio chama [onClick] (abre o ecrã inteiro).
 */
@Composable
fun RouteMiniMap(option: RouteOption, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val density = LocalDensity.current
    var map by remember { mutableStateOf<MapHandle?>(null) }
    val legs by rememberSnappedLegs(option)
    LaunchedEffect(map, legs) {
        val m = map ?: return@LaunchedEffect
        m.showRoute(legs)
        val pad = with(density) { 28.dp.roundToPx() }
        m.fit(legs.flatMap { it.path }, MapInsets(pad, pad, pad, pad), animate = false)
    }
    Box(modifier) {
        BaseMap(Modifier.fillMaxSize(), interactive = false, cornerRadius = 20.dp) { map = it }
        // Camada transparente por cima: apanha o toque sem bloquear o scroll vertical
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick))
        // Legenda compacta
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Paper.copy(alpha = 0.92f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            option.legs.map { it.mode }.distinct().forEach { LegendItem(it, small = true) }
        }
    }
}

/** Troços da rota com o caminho pelas ruas (ver [RouteGeometry]); até lá, os originais. */
@Composable
private fun rememberSnappedLegs(option: RouteOption): State<List<RouteLeg>> =
    produceState(initialValue = option.legs, option) { value = RouteGeometry.snap(option.legs) }
