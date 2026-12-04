package com.covilhadesloca.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsBusFilled
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.Companies
import com.covilhadesloca.data.Departure
import com.covilhadesloca.data.TransportMode
import com.covilhadesloca.data.formatClock
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.Pill
import com.covilhadesloca.ui.ScreenTitle
import com.covilhadesloca.ui.Soft
import kotlinx.coroutines.delay
import java.time.LocalTime

private enum class DepartureFilter(val label: String) { ALL("Todas"), TRAIN("Comboio"), URBAN("Urbano"), COACH("Expresso") }

private fun Departure.matches(filter: DepartureFilter) = when (filter) {
    DepartureFilter.ALL -> true
    DepartureFilter.TRAIN -> mode == TransportMode.TRAIN
    DepartureFilter.URBAN -> company == Companies.covilhaMobilidade
    DepartureFilter.COACH -> mode == TransportMode.BUS && company.intercity
}

/** Minuto atual do dia, atualizado a cada 15 s. */
@Composable
fun rememberNowMinute(): Int {
    val now by produceState(currentMinute()) {
        while (true) {
            delay(15_000)
            value = currentMinute()
        }
    }
    return now
}

private fun currentMinute() = LocalTime.now().let { it.hour * 60 + it.minute }

/** As próximas partidas a mostrar no Início: um comboio, um urbano e um expresso. */
fun nextByType(all: List<Departure>, now: Int): List<Departure> =
    listOf(DepartureFilter.TRAIN, DepartureFilter.URBAN, DepartureFilter.COACH)
        .mapNotNull { f -> all.filter { it.matches(f) }.minByOrNull { it.minutesFrom(now) } }
        .sortedBy { it.minutesFrom(now) }

@Composable
fun DepartureRow(departure: Departure, now: Int) {
    val company = departure.company
    val title = when {
        departure.mode == TransportMode.TRAIN -> "CP · ${departure.line}"
        company == Companies.covilhaMobilidade -> "Urbano · linha ${departure.line}"
        else -> company.name
    }
    val icon = when {
        departure.mode == TransportMode.TRAIN -> Icons.Filled.Train
        company.intercity -> Icons.Filled.DirectionsBusFilled
        else -> Icons.Filled.DirectionsBus
    }
    val wait = departure.minutesFrom(now)
    Row(
        Modifier.fillMaxWidth().padding(bottom = 9.dp).clip(RoundedCornerShape(18.dp)).background(Soft)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Ink), contentAlignment = Alignment.Center) {
            Icon(icon, company.kind, Modifier.size(22.dp), tint = Paper)
        }
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(
                "${departure.stop} → ${departure.destination}", color = Muted, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.size(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                if (wait < 60) "$wait min" else formatClock(departure.minuteOfDay),
                fontWeight = FontWeight.Bold, fontSize = 16.sp,
            )
            Text(if (departure.minuteOfDay < now) "amanhã" else "partida", color = Muted, fontSize = 12.sp)
        }
    }
}

/** "Ver todas": o resto das partidas de hoje, com filtro por tipo de transporte. */
@Composable
fun DeparturesScreen(departures: List<Departure>, onBack: () -> Unit) {
    var filter by remember { mutableStateOf(DepartureFilter.ALL) }
    val now = rememberNowMinute()
    val filtered = departures.filter { it.matches(filter) }
    val today = filtered.filter { it.minuteOfDay >= now }
    // Se hoje já não houver partidas, mostram-se as primeiras de amanhã.
    val shown = today.ifEmpty { filtered.take(20) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Próximas partidas", onBack)
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DepartureFilter.entries.forEach { f ->
                Pill(f.label, Modifier.weight(1f), selected = filter == f, horizontalPadding = 4.dp, fontSize = 14.sp) { filter = f }
            }
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp),
        ) {
            if (shown.isEmpty()) item { Text("Sem partidas para este tipo de transporte.", color = Muted) }
            items(shown) { DepartureRow(it, now) }
            item { Text("Horários programados. Sem informação em tempo real.", color = Muted, fontSize = 13.sp) }
        }
    }
}
