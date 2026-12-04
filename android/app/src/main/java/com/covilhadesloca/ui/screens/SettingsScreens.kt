package com.covilhadesloca.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings as SystemSettings
import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.covilhadesloca.data.SortBy
import com.covilhadesloca.data.ThemeMode
import com.covilhadesloca.ui.Accent
import com.covilhadesloca.ui.AppViewModel
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.OnAccent
import com.covilhadesloca.ui.Pill
import com.covilhadesloca.ui.ScreenTitle
import com.covilhadesloca.ui.Soft
import com.covilhadesloca.ui.SoftDark
import com.covilhadesloca.ui.rememberNotificationGate

private fun sortLabel(s: SortBy) = when (s) {
    SortBy.DURATION -> "Mais rápido"
    SortBy.PRICE -> "Mais barato"
    SortBy.ARRIVAL -> "Chegada mais cedo"
}

// ======================================================================================
// DEFINIÇÕES
// ======================================================================================

@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit, onOpenNotifications: () -> Unit) {
    val context = LocalContext.current
    val settings = vm.settings
    var sortDialog by remember { mutableStateOf(false) }
    var clearDialog by remember { mutableStateOf(false) }
    var aboutDialog by remember { mutableStateOf(false) }

    fun locationGranted() =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var location by remember { mutableStateOf(locationGranted()) }
    // Volta a verificar ao regressar das definições do Android.
    LifecycleResumeEffect(Unit) {
        location = locationGranted()
        onPauseOrDispose { }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle("Definições", onBack)
        Column(Modifier.padding(horizontal = 20.dp)) {
            Label("APARÊNCIA")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.DarkMode, null, Modifier.size(20.dp))
                Spacer(Modifier.size(9.dp))
                Text("Tema da aplicação", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Soft).padding(4.dp)) {
                ThemeMode.entries.forEach { mode ->
                    val selected = settings.theme == mode
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(50))
                            .background(if (selected) Accent else Soft)
                            .clickable { settings.theme = mode }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(mode.label, color = if (selected) OnAccent else Muted, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Label("PREFERÊNCIAS DE VIAGEM")
            LinkRow(Icons.Outlined.SwapHoriz, "Ordenar resultados por", sortLabel(settings.defaultSort)) { sortDialog = true }
            SwitchRow(
                Icons.Outlined.DirectionsWalk, "Menos a pé", "Preferir rotas com menos caminhada",
                settings.lessWalking,
            ) { settings.lessWalking = it }

            Label("GERAL")
            LinkRow(Icons.Outlined.Notifications, "Notificações", "Lembretes e avisos", onOpenNotifications)
            LinkRow(
                Icons.Outlined.LocationOn, "Localização",
                if (location) "Permitida durante a utilização" else "Não permitida",
            ) {
                context.startActivity(
                    Intent(
                        SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    ),
                )
            }
            LinkRow(Icons.Outlined.Delete, "Limpar histórico", "Apagar pesquisas recentes") {
                if (vm.recents.isEmpty()) {
                    Toast.makeText(context, "O histórico já está vazio.", Toast.LENGTH_SHORT).show()
                } else {
                    clearDialog = true
                }
            }
            LinkRow(Icons.Outlined.Info, "Sobre a app", "Versão 0.1 · fontes dos dados") { aboutDialog = true }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (sortDialog) {
        AlertDialog(
            onDismissRequest = { sortDialog = false },
            title = { Text("Ordenar resultados por") },
            text = {
                Column {
                    SortBy.entries.forEach { s ->
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.changeDefaultSort(s); sortDialog = false },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(settings.defaultSort == s, onClick = { vm.changeDefaultSort(s); sortDialog = false })
                            Text(sortLabel(s), fontSize = 16.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ sortDialog = false }) { Text("Fechar") } },
        )
    }
    if (clearDialog) {
        AlertDialog(
            onDismissRequest = { clearDialog = false },
            title = { Text("Limpar histórico?") },
            text = { Text("As pesquisas recentes são apagadas deste telemóvel.") },
            confirmButton = { TextButton({ vm.clearHistory(); clearDialog = false }) { Text("Apagar") } },
            dismissButton = { TextButton({ clearDialog = false }) { Text("Cancelar") } },
        )
    }
    if (aboutDialog) {
        AlertDialog(
            onDismissRequest = { aboutDialog = false },
            title = { Text("Covilhã Desloca 0.1") },
            text = {
                Text(
                    "Trabalho de grupo de PDM para chegar à Covilhã e andar na cidade.\n\n" +
                        "Horários: CP (GTFS), Covilhã Mobilidade e FlixBus, calculados pelo motor de rotas do grupo.\n" +
                        "Dados gerados em ${vm.dataVersion.ifBlank { "—" }}.\n\n" +
                        "Preços estimados. Sem informação em tempo real. Os logótipos pertencem às respetivas companhias.",
                )
            },
            confirmButton = { TextButton({ aboutDialog = false }) { Text("Fechar") } },
        )
    }
}

// ======================================================================================
// NOTIFICAÇÕES
// ======================================================================================

@Composable
fun NotificationsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val settings = vm.settings
    val gate = rememberNotificationGate()
    LifecycleResumeEffect(Unit) {
        vm.refreshReminders()
        onPauseOrDispose { }
    }

    /** Ligar um aviso pede primeiro a permissão; desligar é imediato. */
    fun toggle(enabled: Boolean, set: (Boolean) -> Unit) {
        if (enabled) gate { set(true); vm.notificationSettingsChanged() }
        else { set(false); vm.notificationSettingsChanged() }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle("Notificações", onBack)
        Column(Modifier.padding(horizontal = 20.dp)) {
            Label("PRÓXIMOS LEMBRETES")
            // Um cartão por viagem, com o próximo aviso.
            val upcoming = vm.reminders.distinctBy { it.tripKey }
            if (upcoming.isEmpty()) {
                Text(
                    "Sem lembretes. No detalhe de uma rota toca em «Avisar-me desta viagem».",
                    color = Muted, fontSize = 14.sp,
                )
            }
            upcoming.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 9.dp).clip(RoundedCornerShape(18.dp)).background(Soft).padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Notifications, null, Modifier.size(22.dp), tint = OnAccent)
                    }
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("${whenText(r.at)} · ${r.text}", color = Muted, fontSize = 13.sp)
                    }
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).clickable { vm.removeTrip(r.tripKey) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Close, "Cancelar avisos desta viagem", Modifier.size(19.dp), tint = Muted) }
                }
            }

            Label("AVISAR-ME")
            SwitchRow(Icons.Outlined.Schedule, "Antes de partir", "Lembrete para a viagem escolhida", settings.notifyBefore) {
                toggle(it) { v -> settings.notifyBefore = v }
            }
            if (settings.notifyBefore) {
                Text("Quanto tempo antes?", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5 to "5 min", 15 to "15 min", 30 to "30 min", 60 to "1 h").forEach { (minutes, label) ->
                        Pill(label, Modifier.weight(1f), selected = settings.leadMinutes == minutes, horizontalPadding = 4.dp, fontSize = 14.sp) {
                            settings.leadMinutes = minutes
                            vm.notificationSettingsChanged()
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            SwitchRow(Icons.Outlined.SwapHoriz, "Transbordo", "Antes da hora de mudar de transporte", settings.notifyTransfer) {
                toggle(it) { v -> settings.notifyTransfer = v }
            }
            SwitchRow(Icons.Outlined.LocationOn, "Chegada ao destino", "5 min antes da hora de chegada", settings.notifyArrival) {
                toggle(it) { v -> settings.notifyArrival = v }
            }
            SwitchRow(Icons.Outlined.DirectionsBus, "Último transporte do dia", "No percurso da última pesquisa", settings.notifyLastService) {
                toggle(it) { v -> settings.notifyLastService = v }
            }
            SwitchRow(Icons.Outlined.Info, "Horários atualizados", "Quando a app recebe horários novos", settings.notifyUpdates) {
                toggle(it) { v -> settings.notifyUpdates = v }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "Os avisos usam os horários programados. Atrasos e cancelamentos em tempo real não estão incluídos.",
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Soft).padding(14.dp),
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun whenText(at: Long): String {
    val time = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault())
    val day = if (time.toLocalDate() == java.time.LocalDate.now()) "hoje" else "amanhã"
    return "$day %02d:%02d".format(time.hour, time.minute)
}

// ---- Componentes comuns ---------------------------------------------------------------

@Composable
private fun Label(text: String) {
    Text(
        text, color = Muted, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.5.sp,
        modifier = Modifier.padding(top = 22.dp, bottom = 10.dp),
    )
}

@Composable
private fun RowShell(icon: ImageVector, title: String, subtitle: String, modifier: Modifier, trailing: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(Soft), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = Ink)
        }
        Spacer(Modifier.size(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(subtitle, color = Muted, fontSize = 13.sp)
        }
        trailing()
    }
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    RowShell(icon, title, subtitle, Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Muted)
    }
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    RowShell(icon, title, subtitle, Modifier) {
        Switch(
            checked, onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnAccent, checkedTrackColor = Accent,
                uncheckedThumbColor = OnAccent, uncheckedTrackColor = SoftDark, uncheckedBorderColor = SoftDark,
            ),
        )
    }
}
