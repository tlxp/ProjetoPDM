package com.covilhadesloca.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsBusFilled
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Subway
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.Companies
import com.covilhadesloca.data.RouteLeg
import com.covilhadesloca.data.TransportMode
import com.covilhadesloca.data.minutesOf

/** Ícone do tipo de veículo de um troço: a pé, comboio, metro, autocarro urbano ou interurbano. */
fun legIcon(leg: RouteLeg): ImageVector = when (leg.mode) {
    TransportMode.WALK -> Icons.Filled.DirectionsWalk
    TransportMode.TRAIN -> Icons.Filled.Train
    TransportMode.METRO -> Icons.Filled.Subway
    TransportMode.BUS ->
        if (Companies.forLeg(leg)?.intercity == true) Icons.Filled.DirectionsBusFilled else Icons.Filled.DirectionsBus
}

/** Cor do troço: preto para veículos, cinzento para a pé. */
fun legColor(leg: RouteLeg): Color =
    if (leg.mode == TransportMode.WALK) LineGrey else Ink

/** Nome curto do tipo de veículo, para acessibilidade e textos. */
fun legVehicleName(leg: RouteLeg): String = when (leg.mode) {
    TransportMode.WALK -> "A pé"
    TransportMode.TRAIN -> "Comboio"
    TransportMode.METRO -> "Metro"
    TransportMode.BUS ->
        if (Companies.forLeg(leg)?.intercity == true) "Autocarro expresso" else "Autocarro urbano"
}

/** Círculo colorido com o ícone do veículo. */
@Composable
fun VehicleBubble(leg: RouteLeg, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(CircleShape).background(legColor(leg)),
        contentAlignment = Alignment.Center,
    ) { Icon(legIcon(leg), legVehicleName(leg), Modifier.size(size * 0.55f), tint = Paper) }
}

/** Chip de um troço: ícone do veículo + companhia/linha, na cor da companhia. */
@Composable
fun LegChip(leg: RouteLeg, showArrow: Boolean = false, showWalkTime: Boolean = false) {
    val color = legColor(leg)
    val company = Companies.forLeg(leg)
    val label = when {
        company == null -> if (showWalkTime) "A pé · ${(minutesOf(leg.arrivalTime) - minutesOf(leg.departureTime) + 1440) % 1440} min" else "A pé"
        company.intercity -> company.name
        else -> "Urbano" + (leg.line?.let { " $it" } ?: "")
    }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Paper).padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Icon(legIcon(leg), null, Modifier.size(15.dp), tint = Paper)
        }
        Text(label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Ink, maxLines = 1)
    }
}
