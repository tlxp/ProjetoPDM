package com.covilhadesloca.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.Companies
import com.covilhadesloca.data.RouteLeg
import com.covilhadesloca.data.RouteOption
import com.covilhadesloca.data.TransportMode
import com.covilhadesloca.data.minutesOf
import com.covilhadesloca.ui.Accent
import com.covilhadesloca.ui.BackButton
import com.covilhadesloca.ui.LogoCircle
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.Pill
import com.covilhadesloca.ui.rememberNotificationGate
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import com.covilhadesloca.ui.RouteSketch
import com.covilhadesloca.ui.ScreenTitle
import com.covilhadesloca.ui.Soft
import com.covilhadesloca.ui.VehicleBubble
import com.covilhadesloca.ui.formatDuration
import com.covilhadesloca.ui.formatPrice
import com.covilhadesloca.ui.formatTransfers
import com.covilhadesloca.ui.legColor
import com.covilhadesloca.ui.legTitle
import com.covilhadesloca.ui.legVehicleName

@Composable
fun RouteDetailScreen(
    option: RouteOption,
    watched: Boolean,
    onToggleReminders: () -> Unit,
    onBack: () -> Unit,
    onFullMap: () -> Unit,
) {
    val gate = rememberNotificationGate()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle("Detalhe da rota", onBack)

        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("${option.departureTime} → ${option.arrivalTime}", fontSize = 36.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatDuration(option.durationMinutes), color = Muted, fontSize = 18.sp)
                if (!option.isWalkOnly) {
                    Text("  ·  ", color = Muted, fontSize = 18.sp)
                    Text(formatPrice(option.priceEuros), color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Text("  ·  ", color = Muted, fontSize = 18.sp)
                Text(formatTransfers(option.transfers), color = Muted, fontSize = 18.sp)
            }

            // Resumo: sequência de veículos desta viagem
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                option.legs.forEachIndexed { i, leg ->
                    if (i > 0) Text("›", color = Muted, fontSize = 22.sp)
                    VehicleBubble(leg, 44.dp)
                }
            }

            Spacer(Modifier.height(14.dp))
            Pill(
                if (watched) "Cancelar avisos desta viagem" else "Avisar-me desta viagem",
                selected = watched,
                leading = Icons.Outlined.Notifications,
            ) { if (watched) onToggleReminders() else gate { onToggleReminders() } }

            Spacer(Modifier.height(18.dp))
            // Pré-visualização do trajeto (o mapa real é do Robalo)
            RouteSketch(
                option,
                Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(20.dp)),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Ver mapa em ecrã inteiro",
                Modifier.clickable(onClick = onFullMap),
                textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Medium, fontSize = 17.sp,
                color = Ink,
            )
            Spacer(Modifier.height(22.dp))
            Timeline(option)
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
fun FullMapScreen(option: RouteOption, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        RouteSketch(option, Modifier.fillMaxSize())
        BackButton(onBack, Modifier.statusBarsPadding().padding(16.dp))
    }
}

/** Percurso: paragem → troço (veículo + companhia) → paragem de transbordo → ... → destino. */
@Composable
private fun Timeline(option: RouteOption) {
    val legs = option.legs
    legs.forEachIndexed { i, leg ->
        if (i == 0) StopRow(leg.departureTime, leg.fromStop, null, legColor(leg), end = true)
        LegBlock(leg)

        val next = legs.getOrNull(i + 1)
        if (next == null) {
            StopRow(leg.arrivalTime, leg.toStop, null, Accent, end = true)
        } else {
            val wait = (minutesOf(next.departureTime) - minutesOf(leg.arrivalTime)).let { if (it < 0) it + 1440 else it }
            val isTransfer = leg.mode != TransportMode.WALK && next.mode != TransportMode.WALK
            StopRow(
                leg.arrivalTime, leg.toStop,
                if (isTransfer) "Transbordo · espera $wait min" else null,
                legColor(next),
            )
        }
    }
}

@Composable
private fun StopRow(time: String, place: String, note: String?, color: Color, end: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(if (end) 22.dp else 18.dp).clip(CircleShape).background(color))
            Box(Modifier.size(if (end) 10.dp else 8.dp).clip(CircleShape).background(Paper))
        }
        Column(Modifier.padding(start = 10.dp)) {
            Text("$time · $place", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (note != null) Text(note, color = Muted, fontSize = 15.sp)
        }
    }
}

@Composable
private fun LegBlock(leg: RouteLeg) {
    val color = legColor(leg)
    val company = Companies.forLeg(leg)
    val minutes = (minutesOf(leg.arrivalTime) - minutesOf(leg.departureTime)).let { if (it < 0) it + 1440 else it }
    val title = legTitle(leg)
    val subtitle = if (title.startsWith(legVehicleName(leg))) formatDuration(minutes)
    else "${legVehicleName(leg)} · ${formatDuration(minutes)}"

    // A linha colorida é desenhada atrás do cartão, por isso tem sempre a altura certa.
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val w = 6.dp.toPx()
                drawRoundRect(
                    color,
                    topLeft = Offset(22.dp.toPx() - w / 2, 0f),
                    size = Size(w, size.height),
                    cornerRadius = CornerRadius(w / 2),
                )
            },
    ) {
        Column(
            Modifier
                .padding(start = 54.dp, top = 6.dp, bottom = 6.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Soft)
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VehicleBubble(leg, 40.dp)
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(subtitle, color = Muted, fontSize = 15.sp)
                }
                if (company != null) LogoCircle(company, 44.dp)
            }
            Spacer(Modifier.height(10.dp))
            Text("${leg.departureTime}  ${leg.fromStop}", fontSize = 15.sp, color = Ink)
            Text("${leg.arrivalTime}  ${leg.toStop}", fontSize = 15.sp, color = Ink)
        }
    }
}
