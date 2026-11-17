package com.covilhadesloca.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.Coordinates
import com.covilhadesloca.data.Place
import com.covilhadesloca.data.PlaceCatalog
import com.covilhadesloca.ui.BackButton
import com.covilhadesloca.ui.Field
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.PrimaryButton
import com.covilhadesloca.ui.Soft
import com.covilhadesloca.ui.StripedBox

/**
 * Escolher local no mapa. Placeholder até o SDK do Robalo estar integrado: arrastar "move o mapa"
 * (as coordenadas mudam) e o pino fica ao centro. Quando houver mapa real, só `center` e o
 * geocoding inverso mudam — o resto do ecrã (cartão em baixo, confirmar) fica igual.
 */
@Composable
fun MapPickerScreen(
    field: Field,
    initial: Coordinates?,
    onBack: () -> Unit,
    onConfirm: (Place) -> Unit,
) {
    var center by remember { mutableStateOf(initial ?: PlaceCatalog.covilhaCenter) }
    val place = PlaceCatalog.reverseGeocode(center)
    val title = if (field == Field.ORIGIN) "Definir a origem" else "Definir o destino"

    Box(Modifier.fillMaxSize()) {
        StripedBox(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    // ~1 px = 0,00001 grau (aprox. 1 m); arrastar para a direita move o mapa, logo o pino vai para oeste.
                    center = Coordinates(center.lat + drag.y * 0.00001, center.lng - drag.x * 0.00001)
                }
            },
        ) {
            Box(Modifier.align(Alignment.Center).padding(bottom = 140.dp)) {
                Icon(Icons.Filled.LocationOn, "Pino", Modifier.size(72.dp).offset(y = (-36).dp), tint = Ink)
            }
            Text(
                "MAPA · arrastar para mover o pino (Robalo)",
                Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 90.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Paper)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                fontSize = 14.sp, fontWeight = FontWeight.Medium,
            )
        }
        BackButton(onBack, Modifier.statusBarsPadding().padding(16.dp))

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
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
                    Text(place.name, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    if (place.subtitle.isNotBlank()) Text(place.subtitle, color = Muted, textAlign = TextAlign.Start)
                }
            }
            Spacer(Modifier.height(14.dp))
            PrimaryButton("Confirmar local") { onConfirm(place) }
        }
    }
}
