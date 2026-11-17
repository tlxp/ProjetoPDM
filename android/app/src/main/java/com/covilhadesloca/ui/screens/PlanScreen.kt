package com.covilhadesloca.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.Place
import com.covilhadesloca.data.PlaceCatalog
import com.covilhadesloca.data.TripMode
import com.covilhadesloca.ui.AppViewModel
import com.covilhadesloca.ui.Field
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.LineGrey
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.Pill
import com.covilhadesloca.ui.PrimaryButton
import com.covilhadesloca.ui.ScreenTitle
import com.covilhadesloca.ui.Soft
import com.covilhadesloca.ui.TimeDialog
import com.covilhadesloca.ui.formatDeparture

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PlanScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onPickOnMap: (Field) -> Unit,
    onSearch: () -> Unit,
) {
    var active by remember { mutableStateOf(if (vm.origin == null) Field.ORIGIN else Field.DESTINATION) }
    var originText by remember { mutableStateOf(vm.origin?.name ?: "") }
    var destText by remember { mutableStateOf(vm.destination?.name ?: "") }
    var showTime by remember { mutableStateOf(false) }
    var modeMenu by remember { mutableStateOf(false) }
    val originFocus = remember { FocusRequester() }
    val destFocus = remember { FocusRequester() }

    // Mantém os campos de texto alinhados com o estado do ViewModel (atalhos, mapa, trocar).
    val originName = vm.origin?.name
    val destName = vm.destination?.name
    if (originName != null && originName != originText) originText = originName
    if (destName != null && destName != destText) destText = destName

    fun choose(place: Place) {
        vm.setPlace(active, place)
        if (active == Field.ORIGIN) {
            originText = place.name
            if (vm.destination == null) { active = Field.DESTINATION; destFocus.requestFocus() }
        } else {
            destText = place.name
            if (vm.origin == null) { active = Field.ORIGIN; originFocus.requestFocus() }
        }
    }

    val query = if (active == Field.ORIGIN) originText else destText
    val activeChosen = if (active == Field.ORIGIN) vm.origin?.name == originText else vm.destination?.name == destText
    val suggestions: List<Place> = when {
        query.isBlank() || activeChosen -> emptyList()
        else -> PlaceCatalog.search(query)
    }
    val recentPlaces = vm.recents.flatMap { listOf(it.origin, it.destination) }
        .filter { it.name != "Localização atual" }.distinctBy { it.name }.take(5)

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTitle("Planear a viagem", onBack)

        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Pill(
                if (vm.departure == null) "Partir agora" else "Partir às ${formatDeparture(vm.departure)}",
                trailing = Icons.Filled.KeyboardArrowDown,
            ) { showTime = true }
            Box {
                Pill(
                    if (vm.tripMode == TripMode.ARRIVE) "Chegar à Covilhã" else "Dentro da Covilhã",
                    trailing = Icons.Filled.KeyboardArrowDown,
                ) { modeMenu = true }
                DropdownMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }) {
                    DropdownMenuItem(text = { Text("Chegar à Covilhã") }, onClick = {
                        vm.changeTripMode(TripMode.ARRIVE); originText = ""; destText = ""; modeMenu = false
                    })
                    DropdownMenuItem(text = { Text("Dentro da Covilhã") }, onClick = {
                        vm.changeTripMode(TripMode.WITHIN); originText = ""; destText = ""; modeMenu = false
                    })
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Soft),
            ) {
                PlaceField(
                    value = originText,
                    placeholder = if (vm.tripMode == TripMode.ARRIVE) "Escolher cidade de origem" else "Origem",
                    marker = { Box(Modifier.size(22.dp).border(5.dp, Ink, CircleShape)) },
                    focusRequester = originFocus,
                    onFocus = { active = Field.ORIGIN },
                    onChange = {
                        originText = it
                        if (vm.origin?.name != it) vm.setPlace(Field.ORIGIN, null)
                    },
                )
                HorizontalDivider(color = Paper, thickness = 2.dp)
                PlaceField(
                    value = destText,
                    placeholder = "Para onde?",
                    marker = { Box(Modifier.size(20.dp).background(Ink)) },
                    focusRequester = destFocus,
                    onFocus = { active = Field.DESTINATION },
                    onChange = {
                        destText = it
                        if (vm.destination?.name != it) vm.setPlace(Field.DESTINATION, null)
                    },
                )
            }
            Spacer(Modifier.size(12.dp))
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(Soft)
                    .clickable { vm.swap(); originText = vm.origin?.name ?: ""; destText = vm.destination?.name ?: "" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.SwapVert, "Trocar origem e destino") }
        }

        Spacer(Modifier.height(14.dp))
        FlowRow(
            Modifier.padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Pill("Camionagem") { choose(PlaceCatalog.busTerminal) }
            Pill("Comboio") { choose(PlaceCatalog.trainStation) }
            Pill("Escolher no mapa", leading = Icons.Outlined.LocationOn) { onPickOnMap(active) }
        }

        Spacer(Modifier.height(18.dp))
        val listTitle = if (suggestions.isNotEmpty()) "Sugestões" else "Recentes"
        val items = if (suggestions.isNotEmpty()) suggestions else if (query.isBlank()) recentPlaces else emptyList()
        if (items.isNotEmpty()) {
            Text(listTitle, color = Muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        }
        LazyColumn(Modifier.weight(1f)) {
            items(items) { place ->
                Row(
                    Modifier.fillMaxWidth().clickable { choose(place) }.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (suggestions.isNotEmpty()) Icons.Outlined.LocationOn else Icons.Outlined.Schedule,
                        null, Modifier.size(28.dp),
                    )
                    Spacer(Modifier.size(16.dp))
                    Column {
                        Text(place.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        if (place.subtitle.isNotBlank()) Text(place.subtitle, color = Muted)
                    }
                }
                HorizontalDivider(color = Soft)
            }
        }

        if (vm.origin != null && vm.destination != null) {
            PrimaryButton("Ver rotas", Modifier.padding(20.dp)) { onSearch() }
        }
    }

    if (showTime) {
        TimeDialog(
            initial = vm.departure,
            onNow = { vm.updateDeparture(null); showTime = false },
            onConfirm = { vm.updateDeparture(it); showTime = false },
            onDismiss = { showTime = false },
        )
    }
}

@Composable
private fun PlaceField(
    value: String,
    placeholder: String,
    marker: @Composable () -> Unit,
    focusRequester: FocusRequester,
    onFocus: () -> Unit,
    onChange: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        marker()
        Spacer(Modifier.size(16.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, color = LineGrey, fontSize = 20.sp)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(fontSize = 20.sp, color = Ink, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(Ink),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { if (it.isFocused) onFocus() },
            )
        }
    }
}
