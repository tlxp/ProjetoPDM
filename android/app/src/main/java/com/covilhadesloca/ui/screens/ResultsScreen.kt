package com.covilhadesloca.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.covilhadesloca.ui.SoftDark
import com.covilhadesloca.ui.OnAccent
import androidx.compose.ui.draw.scale
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.covilhadesloca.ui.Accent
import com.covilhadesloca.ui.LegChip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.RouteOption
import com.covilhadesloca.data.SortBy
import com.covilhadesloca.ui.AppViewModel
import com.covilhadesloca.ui.Badge
import com.covilhadesloca.ui.BackButton
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.OperatorChip
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.Pill
import com.covilhadesloca.ui.PrimaryButton
import com.covilhadesloca.ui.ResultsState
import com.covilhadesloca.ui.Soft
import com.covilhadesloca.ui.LineGrey
import com.covilhadesloca.ui.badgesFor
import com.covilhadesloca.ui.formatDeparture
import com.covilhadesloca.ui.formatDuration
import com.covilhadesloca.ui.formatPrice
import com.covilhadesloca.ui.formatTransfers
import com.covilhadesloca.ui.legChipLabel
import com.covilhadesloca.ui.sortOptions

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResultsScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenRoute: (RouteOption) -> Unit,
    onRetry: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${vm.origin?.name ?: "—"} → ${vm.destination?.name ?: "—"}",
                    fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 2,
                )
                val day = "Hoje · " + if (vm.departure == null) "Partir agora" else "Partir às ${formatDeparture(vm.departure)}"
                Text(day, color = Muted)
            }
            Text(
                "Editar",
                Modifier.clickable(onClick = onEdit).padding(8.dp),
                fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
            )
        }

        when (val state = vm.results) {
            ResultsState.Loading, ResultsState.Idle -> LoadingState()
            ResultsState.Empty -> StateMessage(
                Icons.Outlined.HelpOutline, "Não encontrámos rotas", "Tenta outra hora ou outro destino.",
                "Alterar pesquisa", onEdit,
            )
            ResultsState.Error -> StateMessage(
                Icons.Outlined.ErrorOutline, "Sem ligação", "Verifica a Internet e tenta outra vez.",
                "Tentar de novo", onRetry,
            )
            is ResultsState.Success -> {
                val badges = badgesFor(state.options)
                Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Mais rápido", Modifier.weight(1f), horizontalPadding = 6.dp, fontSize = 15.sp, selected = vm.sortBy == SortBy.DURATION) { vm.changeSort(SortBy.DURATION) }
                    Pill("Mais barato", Modifier.weight(1f), horizontalPadding = 6.dp, fontSize = 15.sp, selected = vm.sortBy == SortBy.PRICE) { vm.changeSort(SortBy.PRICE) }
                    Pill("Mais cedo", Modifier.weight(1f), horizontalPadding = 6.dp, fontSize = 15.sp, selected = vm.sortBy == SortBy.ARRIVAL) { vm.changeSort(SortBy.ARRIVAL) }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // "Menos a pé" muda a ordem da lista (a caminhada conta primeiro), por isso fica à vista aqui.
                    ToggleChip("Menos a pé", vm.settings.lessWalking, Modifier.weight(1f)) { vm.settings.lessWalking = it }
                    ToggleChip("Tempo a pé", vm.settings.showWalkTime, Modifier.weight(1f)) { vm.settings.showWalkTime = it }
                }
                Spacer(Modifier.height(6.dp))
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(sortOptions(state.options, vm.sortBy, vm.settings.lessWalking), key = { it.id }) { option ->
                        RouteCard(option, badges[option.id].orEmpty(), vm.settings.showWalkTime) { onOpenRoute(option) }
                    }
                }
                Text(
                    "Horários programados. Sem informação em tempo real.",
                    Modifier.padding(20.dp), color = Muted, fontSize = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun ToggleChip(label: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Switch(
            checked, onChange,
            modifier = Modifier.scale(0.8f),
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnAccent, checkedTrackColor = Accent,
                uncheckedThumbColor = OnAccent, uncheckedTrackColor = SoftDark, uncheckedBorderColor = SoftDark,
            ),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RouteCard(option: RouteOption, badges: List<String>, showWalkTime: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Soft)
            .clickable(onClick = onClick)
            .padding(20.dp),
    ) {
        if (badges.isNotEmpty()) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                badges.forEach { Badge(it, Ink) }
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${option.departureTime} → ${option.arrivalTime}", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            if (!option.isWalkOnly) Text(formatPrice(option.priceEuros), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Text("${formatDuration(option.durationMinutes)} · ${formatTransfers(option.transfers)}", color = Muted, fontSize = 16.sp)
        Spacer(Modifier.height(14.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            option.legs.forEach { LegChip(it, showWalkTime = showWalkTime) }
        }
    }
}

// ---- Estados (wireframe 6) -----------------------------------------------------------

@Composable
private fun LoadingState() {
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("A calcular as melhores rotas...", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        repeat(3) {
            Box(
                Modifier.fillMaxWidth().height(110.dp)
                    .clip(RoundedCornerShape(20.dp)).background(Soft),
            )
        }
    }
}

@Composable
fun StateMessage(icon: ImageVector, title: String, text: String, button: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Top) {
        Box(
            Modifier.size(80.dp).clip(CircleShape).background(Soft),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(36.dp)) }
        Spacer(Modifier.height(20.dp))
        Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(text, color = Muted, fontSize = 18.sp)
        Spacer(Modifier.height(32.dp))
        PrimaryButton(button, onClick = onClick)
    }
}

@Composable
fun LocationDeniedScreen(onBack: () -> Unit, onChooseManually: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(16.dp)) { BackButton(onBack) }
        StateMessage(
            Icons.Outlined.LocationOn, "Localização desativada",
            "Podes escolher o ponto de partida manualmente.", "Escolher manualmente", onChooseManually,
        )
    }
}
