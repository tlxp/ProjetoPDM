package com.covilhadesloca.ui.screens

import com.covilhadesloca.ui.OnAccent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.Place
import com.covilhadesloca.data.PlaceCatalog
import com.covilhadesloca.data.RecentSearch
import com.covilhadesloca.data.TripMode
import com.covilhadesloca.ui.Accent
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
import com.covilhadesloca.ui.placeIcon

@OptIn(ExperimentalLayoutApi::class)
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

    // Abre com o teclado no primeiro campo vazio.
    LaunchedEffect(Unit) {
        if (vm.origin == null) originFocus.requestFocus() else if (vm.destination == null) destFocus.requestFocus()
    }

    // Mantém os campos de texto alinhados com o estado do ViewModel (atalhos, mapa, recentes, trocar).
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
    val typing = query.isNotBlank() && !activeChosen
    // Moradas e ruas reais (OpenStreetMap), com debounce: o Nominatim limita a 1 pedido/s.
    var remote by remember { mutableStateOf<List<Place>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(query, typing) {
        remote = emptyList()
        searching = typing // só desliga quando a pesquisa acaba (uma nova pesquisa cancela esta)
        if (!typing) return@LaunchedEffect
        kotlinx.coroutines.delay(700)
        remote = com.covilhadesloca.map.Geocoder.search(query)
        searching = false
    }
    val local = if (typing) PlaceCatalog.search(query) else emptyList()
    val matches: List<Place> = local + remote.filter { r -> local.none { it.name == r.name } }

    // Destinos/origens sugeridos conforme o campo ativo e o modo.
    val suggested: List<Place> = when {
        active == Field.DESTINATION -> PlaceCatalog.covilhaPlaces.filter {
            it.name in listOf(
                "Covilhã · Terminal Rodoviário", "Covilhã · Estação CP", "UBI", "Praça do Município",
                "Jardim Público", "Hospital", "Serra Shopping", "Shopping Sporting",
            )
        }
        vm.tripMode == TripMode.ARRIVE -> PlaceCatalog.cities.take(8)
        else -> PlaceCatalog.covilhaPlaces.take(8)
    }
    val suggestedTitle = when {
        active == Field.DESTINATION -> "Destinos sugeridos"
        vm.tripMode == TripMode.ARRIVE -> "De onde vens?"
        else -> "Locais da cidade"
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTitle("Planear viagem", onBack)

        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(
                if (vm.departure == null) "Partir agora" else "Partir às ${formatDeparture(vm.departure)}",
                leading = Icons.Outlined.Schedule, trailing = Icons.Filled.KeyboardArrowDown,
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

        // Campos origem / destino
        Spacer(Modifier.height(16.dp))
        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Soft)
                    .padding(vertical = 6.dp),
            ) {
                PlaceField(
                    value = originText,
                    placeholder = if (vm.tripMode == TripMode.ARRIVE) "De onde vens?" else "Origem",
                    bubbleColor = Ink,
                    icon = Icons.Filled.NearMe,
                    focusRequester = originFocus,
                    onFocus = { active = Field.ORIGIN },
                    onChange = {
                        originText = it
                        if (vm.origin?.name != it) vm.setPlace(Field.ORIGIN, null)
                    },
                    onClear = { originText = ""; vm.setPlace(Field.ORIGIN, null); originFocus.requestFocus() },
                )
                // pontinhos a ligar a origem ao destino
                Column(Modifier.padding(start = 34.dp)) {
                    repeat(3) {
                        Box(Modifier.padding(vertical = 1.5.dp).size(3.dp).clip(CircleShape).background(LineGrey))
                    }
                }
                PlaceField(
                    value = destText,
                    placeholder = "Para onde vais?",
                    bubbleColor = Accent,
                    icon = Icons.Filled.Place,
                    focusRequester = destFocus,
                    onFocus = { active = Field.DESTINATION },
                    onChange = {
                        destText = it
                        if (vm.destination?.name != it) vm.setPlace(Field.DESTINATION, null)
                    },
                    onClear = { destText = ""; vm.setPlace(Field.DESTINATION, null); destFocus.requestFocus() },
                )
            }
            Spacer(Modifier.size(10.dp))
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Soft)
                    .clickable { vm.swap(); originText = vm.origin?.name ?: ""; destText = vm.destination?.name ?: "" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.SwapVert, "Trocar origem e destino") }
        }

        if (!typing) {
            Spacer(Modifier.height(14.dp))
            FlowRow(
                Modifier.padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Pill("Terminal", leading = Icons.Filled.DirectionsBus, horizontalPadding = 12.dp, fontSize = 15.sp) { choose(PlaceCatalog.busTerminal) }
                Pill("Estação", leading = Icons.Filled.Train, horizontalPadding = 12.dp, fontSize = 15.sp) { choose(PlaceCatalog.trainStation) }
                Pill("No mapa", leading = Icons.Outlined.LocationOn, horizontalPadding = 12.dp, fontSize = 15.sp) { onPickOnMap(active) }
            }
        }

        // Conteúdo: sugestões enquanto escreve; senão recentes + sugeridos
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp)) {
            if (typing) {
                items(matches) { place -> PlaceRow(place, icon = placeIcon(place)) { choose(place) } }
                if (searching) {
                    item {
                        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = Muted, strokeWidth = 2.dp)
                            Spacer(Modifier.size(12.dp))
                            Text("A procurar…", color = Muted)
                        }
                    }
                } else if (matches.isEmpty()) {
                    item { Text("Nenhum local encontrado.", color = Muted, modifier = Modifier.padding(20.dp)) }
                }
            } else {
                if (vm.recents.isNotEmpty()) {
                    item { SectionTitle("Recentes") }
                    items(vm.recents.take(4)) { r ->
                        RecentRow(r) { vm.openRecent(r); onSearch() }
                    }
                }
                item { SectionTitle(suggestedTitle) }
                items(suggested.chunked(2)) { pair ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { place -> PlaceCard(place, Modifier.weight(1f)) { choose(place) } }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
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
private fun SectionTitle(text: String) {
    Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 10.dp))
}

@Composable
private fun PlaceField(
    value: String,
    placeholder: String,
    bubbleColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    focusRequester: FocusRequester,
    onFocus: () -> Unit,
    onChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(bubbleColor), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(21.dp), tint = if (bubbleColor == Accent) OnAccent else Paper)
        }
        Spacer(Modifier.size(14.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, color = LineGrey, fontSize = 19.sp)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(fontSize = 19.sp, color = Ink, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(Ink),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { if (it.isFocused) onFocus() },
            )
        }
        if (value.isNotEmpty()) {
            Box(Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClear), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, "Limpar", Modifier.size(18.dp), tint = Muted)
            }
        }
    }
}

/** Cartão de local sugerido (grelha de 2 colunas, como as companhias no Início). */
@Composable
private fun PlaceCard(place: Place, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Soft)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Paper), contentAlignment = Alignment.Center) {
            Icon(placeIcon(place), null, Modifier.size(20.dp), tint = Accent)
        }
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                place.name.removePrefix("Covilhã · "), fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp,
            )
        }
    }
}

@Composable
private fun PlaceRow(place: Place, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Soft), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = Ink)
        }
        Spacer(Modifier.size(14.dp))
        Column {
            Text(place.name, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            if (place.subtitle.isNotBlank()) Text(place.subtitle, color = Muted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun RecentRow(r: RecentSearch, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Soft), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Schedule, null, Modifier.size(22.dp), tint = Ink)
        }
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(r.destination.name, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("de ${r.origin.name}", color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
