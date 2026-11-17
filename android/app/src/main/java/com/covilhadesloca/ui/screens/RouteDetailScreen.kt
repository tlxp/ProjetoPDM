package com.covilhadesloca.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.RouteLeg
import com.covilhadesloca.data.RouteOption
import com.covilhadesloca.data.minutesOf
import com.covilhadesloca.data.TransportMode
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.Soft
import com.covilhadesloca.ui.RouteSketch
import com.covilhadesloca.ui.ScreenTitle
import com.covilhadesloca.ui.BackButton
import com.covilhadesloca.ui.formatDuration
import com.covilhadesloca.ui.formatPrice
import com.covilhadesloca.ui.formatTransfers
import com.covilhadesloca.ui.legTitle

@Composable
fun RouteDetailScreen(option: RouteOption, onBack: () -> Unit, onFullMap: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle("Detalhe da rota", onBack)

        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("${option.departureTime} → ${option.arrivalTime}", fontSize = 36.sp, fontWeight = FontWeight.Bold)
            Text(
                "${formatDuration(option.durationMinutes)} · ${formatPrice(option.priceEuros)} · ${formatTransfers(option.transfers)}",
                color = Muted, fontSize = 18.sp,
            )
            Spacer(Modifier.height(16.dp))
            // Pré-visualização do trajeto. O Robalo troca isto pelo mapa real (mesmo tamanho).
            RouteSketch(
                option,
                Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(20.dp)),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Ver mapa em ecrã inteiro",
                Modifier.clickable(onClick = onFullMap),
                textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Medium, fontSize = 17.sp,
            )
            Spacer(Modifier.height(20.dp))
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

/** Linha temporal: nó (hora · paragem) -> cartão do troço -> nó (transbordo) -> ... */
@Composable
private fun Timeline(option: RouteOption) {
    val legs = option.legs
    legs.forEachIndexed { i, leg ->
        // Nó de partida do troço (só o 1.º troço mostra a origem; os outros mostram o transbordo)
        if (i == 0) {
            TimelineNode(leg.departureTime, leg.fromStop, null, filled = false, lineBelow = true)
        }
        LegCard(leg)

        val next = legs.getOrNull(i + 1)
        if (next == null) {
            TimelineNode(leg.arrivalTime, leg.toStop, null, filled = true, lineBelow = false)
        } else {
            val wait = (minutesOf(next.departureTime) - minutesOf(leg.arrivalTime)).let { if (it < 0) it + 1440 else it }
            val isTransfer = leg.mode != TransportMode.WALK && next.mode != TransportMode.WALK
            TimelineNode(
                leg.arrivalTime, leg.toStop,
                if (isTransfer) "Transbordo · espera $wait min" else null,
                filled = true, lineBelow = true, dashedBelow = true,
            )
        }
    }
}

@Composable
private fun TimelineNode(
    time: String, place: String, note: String?, filled: Boolean, lineBelow: Boolean, dashedBelow: Boolean = false,
) {
    Row(Modifier.fillMaxWidth()) {
        Canvas(Modifier.size(width = 28.dp, height = if (note != null) 64.dp else 40.dp)) {
            val cx = size.width / 2
            val r = 12.dp.toPx()
            if (filled) drawCircle(Ink, r, Offset(cx, r)) else {
                drawCircle(Ink, r, Offset(cx, r))
                drawCircle(Paper, r - 4.dp.toPx(), Offset(cx, r))
            }
            if (lineBelow) {
                drawLine(
                    Ink, Offset(cx, r * 2), Offset(cx, size.height), strokeWidth = 4.dp.toPx(),
                    pathEffect = if (dashedBelow) PathEffect.dashPathEffect(floatArrayOf(8f, 10f)) else null,
                )
            }
        }
        Column(Modifier.padding(start = 12.dp)) {
            Text("$time · $place", fontWeight = FontWeight.Bold, fontSize = 19.sp)
            if (note != null) Text(note, color = Muted, fontSize = 16.sp)
        }
    }
}

@Composable
private fun LegCard(leg: RouteLeg) {
    val minutes = (minutesOf(leg.arrivalTime) - minutesOf(leg.departureTime)).let { if (it < 0) it + 1440 else it }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Canvas(Modifier.width(28.dp).fillMaxHeight()) {
            drawLine(Ink, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), strokeWidth = 4.dp.toPx())
        }
        Column(
            Modifier
                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Soft)
                .padding(16.dp),
        ) {
            Text(legTitle(leg), fontWeight = FontWeight.Bold, fontSize = 19.sp)
            Text("${leg.fromStop} → ${leg.toStop}", color = Muted, fontSize = 15.sp, maxLines = 2)
            Text(formatDuration(minutes), color = Muted, fontSize = 16.sp)
        }
    }
}
