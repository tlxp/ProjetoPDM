package com.covilhadesloca.ui.screens

import com.covilhadesloca.ui.OnAccent
import com.covilhadesloca.ui.HeroStart
import com.covilhadesloca.ui.LogoBackground
import com.covilhadesloca.ui.LogoInk
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.covilhadesloca.data.Companies
import com.covilhadesloca.data.Company
import com.covilhadesloca.data.TripMode
import com.covilhadesloca.ui.Accent
import com.covilhadesloca.ui.AppViewModel
import com.covilhadesloca.ui.AccentDark
import com.covilhadesloca.ui.LogoCircle
import com.covilhadesloca.ui.Field
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.Soft
import com.covilhadesloca.ui.TimeDialog
import com.covilhadesloca.ui.formatDeparture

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
    val now = rememberNowMinute()
    val context = LocalContext.current
    var showTime by remember { mutableStateOf(false) }
    var selectedCompany by remember { mutableStateOf<Company?>(null) }

    fun useCurrentLocation() {
        fun apply(loc: Location) {
            vm.setPlace(Field.ORIGIN, vm.currentLocationPlace(loc.latitude, loc.longitude))
            onSearch()
        }
        val last = lastKnownLocation(context)
        if (last != null) return apply(last)
        // Sem posi��o em cache (comum em telem�veis sem Google): pede uma leitura nova.
        requestFreshLocation(context, onFix = ::apply, onFail = onLocationDenied)
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) useCurrentLocation() else onLocationDenied()
    }

    fun onLocationClick() {
        val granted = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) useCurrentLocation() else permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(50)).clickable { onLocationClick() }.padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.NearMe, null, Modifier.size(22.dp), tint = Accent)
                Spacer(Modifier.size(8.dp))
                Text("Localização atual", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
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
                    .clickable { showTime = true }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp))
                Text(formatDeparture(vm.departure), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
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
                    Modifier.width(80.dp).clip(RoundedCornerShape(16.dp)).clickable { selectedCompany = company }.padding(vertical = 4.dp),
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

    if (showTime) {
        TimeDialog(
            initial = vm.departure,
            onNow = { vm.updateDeparture(null); showTime = false },
            onConfirm = { vm.updateDeparture(it); showTime = false },
            onDismiss = { showTime = false },
        )
    }

    selectedCompany?.let { CompanySheet(it) { selectedCompany = null } }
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

@SuppressLint("MissingPermission")
private fun lastKnownLocation(context: Context): Location? {
    val granted = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (!granted) return null
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    return lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
}

/** Pede uma leitura nova a todos os fornecedores ativos; o primeiro resultado ganha, 15 s de limite. */
@SuppressLint("MissingPermission")
private fun requestFreshLocation(context: Context, onFix: (Location) -> Unit, onFail: () -> Unit) {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val providers = lm.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER }
    if (providers.isEmpty()) return onFail()
    val handler = Handler(Looper.getMainLooper())
    val signal = CancellationSignal()
    var done = false
    var pending = providers.size
    fun finish(loc: Location?) {
        if (done) return
        if (loc == null && --pending > 0) return
        done = true
        signal.cancel()
        handler.removeCallbacksAndMessages(null)
        if (loc != null) onFix(loc) else onFail()
    }
    handler.postDelayed({ pending = 1; finish(null) }, 15_000)
    providers.forEach {
        LocationManagerCompat.getCurrentLocation(lm, it, signal, ContextCompat.getMainExecutor(context)) { loc -> finish(loc) }
    }
}
