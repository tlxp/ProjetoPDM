package com.covilhadesloca.ui.screens

import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.material3.SheetValue
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.covilhadesloca.data.BusLine
import com.covilhadesloca.data.BusNetwork
import com.covilhadesloca.data.BusStop
import com.covilhadesloca.data.Companies
import com.covilhadesloca.data.Company
import com.covilhadesloca.data.Place
import com.covilhadesloca.data.PlaceCatalog
import com.covilhadesloca.data.TripMode
import com.covilhadesloca.map.BaseMap
import com.covilhadesloca.map.LocationService
import com.covilhadesloca.map.MapHandle
import com.covilhadesloca.map.MapInsets
import com.covilhadesloca.map.MapRoundButton
import com.covilhadesloca.map.rememberLocationPermission
import com.covilhadesloca.map.rememberUserLocation
import com.covilhadesloca.ui.Accent
import com.covilhadesloca.ui.AccentDark
import com.covilhadesloca.ui.AppViewModel
import com.covilhadesloca.ui.CompanyLogo
import com.covilhadesloca.ui.Field
import com.covilhadesloca.ui.HeroStart
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.LogoBackground
import com.covilhadesloca.ui.LogoCircle
import com.covilhadesloca.ui.LogoInk
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.OnAccent
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.Soft
import com.covilhadesloca.ui.TimeDialog
import com.covilhadesloca.ui.formatDeparture
import kotlinx.coroutines.launch

private enum class LocationAction { USE_AS_ORIGIN, CENTER_MAP }

/**
 * Início ao estilo Uber: mapa em ecrã inteiro por trás e o conteúdo do início num painel que se
 * arrasta para cima. Fechado, o painel mostra só o topo (localização, título, modo, pesquisa).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: AppViewModel,
    onSearch: () -> Unit,
    onOpenRecent: () -> Unit,
    onOpenGuide: () -> Unit,
    onLocationDenied: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenDepartures: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var showTime by remember { mutableStateOf(false) }
    var selectedCompany by remember { mutableStateOf<Company?>(null) }
    var selectedStop by remember { mutableStateOf<BusStop?>(null) }
    var shownLine by remember { mutableStateOf<BusLine?>(null) } // linha desenhada no mapa (informativo)

    var map by remember { mutableStateOf<MapHandle?>(null) }
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val peek = if (headerHeightPx == 0) 300.dp else with(density) { headerHeightPx.toDp() } + SheetHandleHeight
    val peekPx = with(density) { peek.roundToPx() }
    val mapInsets = with(density) {
        MapInsets(left = 40.dp.roundToPx(), top = 56.dp.roundToPx(), right = 40.dp.roundToPx(), bottom = peekPx + 32.dp.roundToPx())
    }

    // ---------- Localização ----------
    var locating by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<LocationAction?>(null) }

    fun useCurrentLocationAsOrigin() {
        if (locating) return
        locating = true
        scope.launch {
            val c = LocationService.current(context)
            locating = false
            if (c == null) {
                onLocationDenied()
            } else {
                vm.setPlace(Field.ORIGIN, vm.currentLocationPlace(c.lat, c.lng))
                onSearch()
            }
        }
    }

    fun centerOnUser() {
        scope.launch { LocationService.current(context)?.let { map?.moveTo(it, 15.0, mapInsets) } }
    }

    val permission = rememberLocationPermission { granted ->
        when (pending) {
            LocationAction.USE_AS_ORIGIN -> if (granted) useCurrentLocationAsOrigin() else onLocationDenied()
            LocationAction.CENTER_MAP -> if (granted) centerOnUser()
            null -> Unit
        }
        pending = null
    }
    val userLocation = rememberUserLocation(permission.granted)

    fun onLocationClick() {
        if (permission.granted) useCurrentLocationAsOrigin() else {
            pending = LocationAction.USE_AS_ORIGIN
            permission.request()
        }
    }

    fun onCenterClick() {
        if (permission.granted) centerOnUser() else {
            pending = LocationAction.CENTER_MAP
            permission.request()
        }
    }

    // ---------- Mapa ----------
    var firstCamera by remember { mutableStateOf(true) }
    LaunchedEffect(map, vm.tripMode, peekPx) {
        val m = map ?: return@LaunchedEffect
        if (vm.tripMode == TripMode.ARRIVE) {
            // Vista do país: as cidades de onde se vem + a Covilhã
            m.showPlaces(listOf(Place("Covilhã", "", PlaceCatalog.covilhaCenter)))
            m.fit(PlaceCatalog.cities.map { it.coordinates } + PlaceCatalog.covilhaCenter, mapInsets, animate = !firstCamera)
        } else {
            // Covilhã inteira (zoom out), com os terminais e as paragens da rede urbana
            m.showPlaces(listOf(PlaceCatalog.busTerminal, PlaceCatalog.trainStation))
            m.fit(PlaceCatalog.covilhaPlaces.map { it.coordinates }, mapInsets, animate = !firstCamera)
        }
        firstCamera = false
    }
    // Paragens: nenhuma ao "chegar"; todas "dentro"; ou só as da linha escolhida, na cor dela
    LaunchedEffect(vm.tripMode) { if (vm.tripMode == TripMode.ARRIVE) shownLine = null }
    LaunchedEffect(map, vm.tripMode, shownLine) {
        val m = map ?: return@LaunchedEffect
        val line = shownLine
        m.showBusLine(line)
        when {
            vm.tripMode == TripMode.ARRIVE -> m.showBusStops(emptyList())
            line != null -> m.showBusStops(BusNetwork.stopsOf(line), line.colorHex)
            else -> m.showBusStops(BusNetwork.stops)
        }
    }
    LaunchedEffect(map, shownLine) {
        val line = shownLine ?: return@LaunchedEffect
        map?.fit(line.path, mapInsets.copy(top = with(density) { 110.dp.roundToPx() }))
    }
    LaunchedEffect(map, userLocation) { map?.showUserLocation(userLocation) }
    LaunchedEffect(map) {
        val m = map ?: return@LaunchedEffect
        m.map.addOnMapClickListener { latLng ->
            val stop = m.busStopIdAt(latLng)?.let { BusNetwork.byId(it) } ?: return@addOnMapClickListener false
            selectedStop = stop
            true
        }
    }

    // skipHiddenState = false: o painel pode ser arrastado até desaparecer, deixando o mapa todo visível.
    val sheetState = rememberStandardBottomSheetState(initialValue = SheetValue.PartiallyExpanded, skipHiddenState = false)
    val scaffoldState = rememberBottomSheetScaffoldState(sheetState)
    val sheetHidden = sheetState.currentValue == SheetValue.Hidden

    // O scaffold acaba SheetHandleHeight acima do fundo: escondido, o painel deixa à vista só a pega, que se arrasta
    // a seguir ao dedo. clipToBounds: o resto do painel não pode desenhar por cima da barra de navegação.
    Box(Modifier.fillMaxSize().clipToBounds()) {
    BaseMap(Modifier.fillMaxSize()) { map = it }
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(SheetHandleHeight).background(Paper)) // tapa o mapa sob o painel
    BottomSheetScaffold(
        modifier = Modifier.padding(bottom = SheetHandleHeight),
        scaffoldState = scaffoldState,
        sheetPeekHeight = peek - SheetHandleHeight,
        sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        sheetContainerColor = Paper,
        sheetShadowElevation = 16.dp,
        sheetDragHandle = { SheetHandle() },
        containerColor = Color.Transparent,
        sheetContent = {
            HomeSheetContent(
                vm = vm,
                locating = locating,
                onHeaderMeasured = { headerHeightPx = it },
                onLocationClick = ::onLocationClick,
                onSearch = onSearch,
                onShowTime = { showTime = true },
                onOpenRecent = onOpenRecent,
                onSelectCompany = { selectedCompany = it },
                onOpenGuide = onOpenGuide,
                onOpenSettings = onOpenSettings,
                onOpenNotifications = onOpenNotifications,
                onOpenDepartures = onOpenDepartures,
            )
        },
    ) { _ ->
        Box(Modifier.fillMaxSize()) {
            shownLine?.let { line ->
                LineChip(
                    line, BusNetwork.stopsOf(line).size,
                    onClose = { shownLine = null },
                    modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
                )
            }
            MapRoundButton(
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = (if (sheetHidden) 0.dp else peek - SheetHandleHeight) + 16.dp),
                onClick = ::onCenterClick,
            )
        }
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

    selectedCompany?.let { CompanySheet(it) { selectedCompany = null } }

    selectedStop?.let { stop ->
        StopSheet(
            stop,
            onDismiss = { selectedStop = null },
            onGoTo = { vm.setPlace(Field.DESTINATION, stop.toPlace()); selectedStop = null; onSearch() },
            onStartFrom = { vm.setPlace(Field.ORIGIN, stop.toPlace()); selectedStop = null; onSearch() },
            onShowLine = { shownLine = it; selectedStop = null },
        )
    }
}

private val SheetHandleHeight = 24.dp

@Composable
private fun SheetHandle() {
    Box(Modifier.fillMaxWidth().height(SheetHandleHeight), contentAlignment = Alignment.Center) {
        Box(Modifier.size(width = 48.dp, height = 5.dp).clip(RoundedCornerShape(50)).background(Muted.copy(alpha = 0.5f)))
    }
}

/** O conteúdo do início (Afonso), dentro do painel deslizante. */
@Composable
private fun HomeSheetContent(
    vm: AppViewModel,
    locating: Boolean,
    onHeaderMeasured: (Int) -> Unit,
    onLocationClick: () -> Unit,
    onSearch: () -> Unit,
    onShowTime: () -> Unit,
    onOpenRecent: () -> Unit,
    onSelectCompany: (Company) -> Unit,
    onOpenGuide: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenDepartures: () -> Unit,
) {
    val now = rememberNowMinute()
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Column(Modifier.fillMaxWidth().onSizeChanged { onHeaderMeasured(it.height) }) {
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(50)).clickable { onLocationClick() }.padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.NearMe, null, Modifier.size(22.dp), tint = Accent)
                Spacer(Modifier.size(8.dp))
                Text(if (locating) "A obter localização…" else "Localização atual", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Filled.KeyboardArrowDown, null, tint = Muted)
            }
            TopButton(Icons.Outlined.Notifications, "Notificações", dot = vm.reminders.isNotEmpty(), onClick = onOpenNotifications)
            Spacer(Modifier.size(9.dp))
            TopButton(Icons.Outlined.Settings, "Definições", onClick = onOpenSettings)
        }
        Spacer(Modifier.height(12.dp))

        Text(
            if (vm.tripMode == TripMode.ARRIVE) "Como chegar à Covilhã?" else "Para onde vais na Covilhã?",
            fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp,
        )
        Spacer(Modifier.height(16.dp))

        ModeToggle(vm.tripMode, vm::changeTripMode)
        Spacer(Modifier.height(14.dp))

        // Barra de pesquisa
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Soft)
                .clickable { onSearch() }
                .padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, null, Modifier.size(26.dp))
            Spacer(Modifier.size(12.dp))
            Text(
                if (vm.tripMode == TripMode.ARRIVE) "De onde vens?" else "Para onde vais?",
                color = Muted, fontSize = 19.sp, modifier = Modifier.weight(1f),
            )
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Paper)
                    .clickable { onShowTime() }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp))
                Text(formatDeparture(vm.departure), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }

        }

        // Pesquisa recente
        vm.recents.firstOrNull()?.let { r ->
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { vm.openRecent(r); onOpenRecent() }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Soft),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Schedule, null, Modifier.size(22.dp)) }
                Spacer(Modifier.size(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Pesquisa recente", color = Muted, fontSize = 13.sp)
                    Text(
                        "${r.origin.name} → ${r.destination.name}",
                        fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Muted)
            }
        }

        // Companhias (as que o motor de rotas usa)
        Spacer(Modifier.height(28.dp))
        Text("Companhias", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Companies.all.forEach { company ->
                Column(
                    Modifier.width(80.dp).clip(RoundedCornerShape(16.dp)).clickable { onSelectCompany(company) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LogoCircle(company, 68.dp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        company.name, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium, maxLines = 2,
                    )
                }
            }
        }

        // Guia
        Spacer(Modifier.height(28.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(HeroStart, AccentDark)))
                .padding(22.dp),
        ) {
            Text("GUIA", color = OnAccent.copy(alpha = 0.6f), fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(6.dp))
            Text("Como chegar à Covilhã", color = OnAccent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("Comboio, Rede Expressos ou FlixBus: o que escolher e onde sair.", color = OnAccent.copy(alpha = 0.75f))
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(LogoBackground)
                    .clickable(onClick = onOpenGuide)
                    .padding(horizontal = 22.dp, vertical = 11.dp),
            ) { Text("Ver guia", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = LogoInk) }
        }

        // Próximas partidas (horários programados)
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Próximas partidas", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                "Ver todas",
                Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onOpenDepartures).padding(8.dp),
                color = Accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            )
        }
        Spacer(Modifier.height(10.dp))
        val next = nextByType(vm.departuresBoard, now)
        if (next.isEmpty()) {
            Text("A carregar os horários…", color = Muted)
        }
        next.forEach { DepartureRow(it, now) }
        Text("Horários programados. Sem informação em tempo real.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(24.dp))
    }

}

@Composable
private fun TopButton(icon: ImageVector, label: String, dot: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(Soft).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(22.dp))
        if (dot) {
            Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(9.dp).clip(CircleShape).background(Accent))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompanySheet(company: Company, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Paper) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoCircle(company, 60.dp)
                Spacer(Modifier.size(16.dp))
                Column {
                    Text(company.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(company.kind, color = Muted)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(company.description, fontSize = 16.sp, lineHeight = 22.sp)
        }
    }
}

@Composable
fun ModeToggle(mode: TripMode, onChange: (TripMode) -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(Modifier.fillMaxWidth().clip(shape).background(Soft).padding(4.dp)) {
        listOf(TripMode.ARRIVE to "Chegar à Covilhã", TripMode.WITHIN to "Dentro da Covilhã").forEach { (m, label) ->
            val selected = m == mode
            Box(
                Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(if (selected) Accent else Soft)
                    .clickable { onChange(m) }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (selected) OnAccent else Muted,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

