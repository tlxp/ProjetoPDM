package com.covilhadesloca.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.Coordinates
import com.covilhadesloca.data.Place
import com.covilhadesloca.data.PlaceCatalog
import com.covilhadesloca.data.TripMode
import com.covilhadesloca.map.BaseMap
import com.covilhadesloca.map.Geocoder
import com.covilhadesloca.map.LocationService
import com.covilhadesloca.map.MapHandle
import com.covilhadesloca.map.MapInsets
import com.covilhadesloca.map.MapRoundButton
import com.covilhadesloca.map.rememberLocationPermission
import com.covilhadesloca.map.rememberUserLocation
import com.covilhadesloca.ui.BackButton
import com.covilhadesloca.ui.Field
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.PrimaryButton
import com.covilhadesloca.ui.Soft
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Centro aproximado de Portugal continental, para escolher a cidade de origem ao "chegar à Covilhã". */
private val PortugalCenter = Coordinates(39.75, -8.1)

/**
 * Escolher local no mapa: o pino fica fixo no centro da área visível (acima do cartão) e o mapa
 * move-se por baixo. Quando o mapa pára, as coordenadas do pino passam pelo geocoding inverso.
 */
@Composable
fun MapPickerScreen(
    field: Field,
    initial: Coordinates?,
    tripMode: TripMode,
    onBack: () -> Unit,
    onConfirm: (Place) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val title = if (field == Field.ORIGIN) "Definir a origem" else "Definir o destino"

    var map by remember { mutableStateOf<MapHandle?>(null) }
    var cardHeightPx by remember { mutableIntStateOf(0) }
    var center by remember { mutableStateOf<Coordinates?>(null) }
    var place by remember { mutableStateOf<Place?>(null) }
    var moving by remember { mutableStateOf(false) }

    val permission = rememberLocationPermission { granted ->
        if (granted) scope.launch {
            LocationService.current(context)?.let { map?.moveTo(it, 16.0, MapInsets(bottom = cardHeightPx)) }
        }
    }
    val userLocation = rememberUserLocation(permission.granted)
    LaunchedEffect(map, userLocation) { map?.showUserLocation(userLocation) }

    // Câmara inicial + ouvir o mapa (só depois de saber a altura do cartão, para o pino ficar certo)
    LaunchedEffect(map, cardHeightPx > 0) {
        val m = map ?: return@LaunchedEffect
        if (cardHeightPx == 0) return@LaunchedEffect
        val insets = MapInsets(bottom = cardHeightPx)
        when {
            initial != null -> m.moveTo(initial, 16.0, insets, animate = false)
            tripMode == TripMode.ARRIVE && field == Field.ORIGIN -> m.moveTo(PortugalCenter, 6.3, insets, animate = false)
            else -> m.moveTo(PlaceCatalog.covilhaCenter, 14.0, insets, animate = false)
        }
        fun pin() = m.coordinatesAt(m.width / 2f, (m.height - cardHeightPx) / 2f)
        m.map.addOnCameraMoveStartedListener { moving = true }
        m.map.addOnCameraIdleListener {
            moving = false
            center = pin()
        }
        center = pin()
    }

    // Geocoding inverso com debounce (o Nominatim aceita no máximo 1 pedido por segundo)
    LaunchedEffect(center) {
        val c = center ?: return@LaunchedEffect
        place = null
        delay(600)
        place = Geocoder.reverse(c)
    }

    Box(Modifier.fillMaxSize()) {
        BaseMap(Modifier.fillMaxSize()) { map = it }

        // Pino: a ponta fica exatamente no centro da área do mapa acima do cartão
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Filled.LocationOn, "Pino",
                    Modifier.size(56.dp).offset(y = if (moving) (-36).dp else (-28).dp),
                    tint = Ink,
                )
            }
            Spacer(Modifier.height(with(LocalDensity.current) { cardHeightPx.toDp() }))
        }

        BackButton(onBack, Modifier.statusBarsPadding().padding(16.dp))
        MapRoundButton(
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp),
        ) {
            if (permission.granted) {
                scope.launch { LocationService.current(context)?.let { map?.moveTo(it, 16.0, MapInsets(bottom = cardHeightPx)) } }
            } else {
                permission.request()
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { cardHeightPx = it.height }
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(Paper)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(width = 48.dp, height = 5.dp).clip(RoundedCornerShape(50)).background(Muted.copy(alpha = 0.5f)))
            Spacer(Modifier.height(14.dp))
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("Arrasta o mapa para mover o pino", color = Muted)
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Soft).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(20.dp).background(Ink))
                Spacer(Modifier.size(14.dp))
                Column {
                    val p = place
                    if (p == null || moving) {
                        Text("A procurar morada…", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Muted)
                    } else {
                        Text(p.name, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (p.subtitle.isNotBlank()) {
                            Text(p.subtitle, color = Muted, textAlign = TextAlign.Start, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            PrimaryButton("Confirmar local", enabled = place != null && !moving) { place?.let(onConfirm) }
        }
    }
}
