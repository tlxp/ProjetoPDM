package com.covilhadesloca.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.RouteOption
import com.covilhadesloca.data.TransportMode
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

@Composable
fun BackButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Soft)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = Ink)
    }
}

/** Botão em forma de pílula (filtros, chips de ação). */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leading: ImageVector? = null,
    trailing: ImageVector? = null,
    horizontalPadding: Dp = 18.dp,
    fontSize: TextUnit = 16.sp,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .clip(shape)
            .background(if (selected) Accent else Soft)
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        val tint = if (selected) Paper else Ink
        if (leading != null) Icon(leading, null, Modifier.size(18.dp), tint = tint)
        Text(text, color = tint, fontWeight = FontWeight.SemiBold, fontSize = fontSize, maxLines = 1)
        if (trailing != null) Icon(trailing, null, Modifier.size(18.dp), tint = tint)
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (enabled) Accent else LineGrey)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Paper, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}

/** Caixa pequena com texto (chips de operador/etiquetas). */
@Composable
fun OperatorChip(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Paper)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(text, fontWeight = FontWeight.Medium, fontSize = 15.sp)
    }
}

@Composable
fun Badge(text: String, color: Color = Accent) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(text, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Paper, maxLines = 1, softWrap = false)
    }
}

@Composable
fun ScreenTitle(title: String, onBack: () -> Unit, subtitle: String? = null) {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        BackButton(onBack)
        Spacer(Modifier.size(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, color = Muted)
        }
    }
}

/** Placeholder de mapa com o padrão listrado dos wireframes. Substituir pelo SDK do Robalo. */
@Composable
fun StripedBox(modifier: Modifier = Modifier, content: @Composable () -> Unit = {}) {
    Box(modifier.background(Color(0xFFF0F0F0))) {
        Canvas(Modifier.fillMaxSize()) {
            val step = 38f
            var x = -size.height
            while (x < size.width) {
                drawLine(
                    SoftDark,
                    Offset(x, size.height),
                    Offset(x + size.height, 0f),
                    strokeWidth = 18f,
                )
                x += step
            }
        }
        content()
    }
}

/**
 * Desenha o trajeto (linhas dos troços + paragens) numa caixa. Enquanto o SDK de mapas do Robalo
 * não está integrado, serve de pré-visualização real dos dados `legs[].path`.
 */
@Composable
fun RouteSketch(option: RouteOption, modifier: Modifier = Modifier) {
    Box(modifier.background(Color(0xFFF0F0F0))) {
        Canvas(Modifier.fillMaxSize()) {
            val points = option.legs.flatMap { it.path }
            if (points.isEmpty()) return@Canvas
            val minLat = points.minOf { it.lat }
            val maxLat = points.maxOf { it.lat }
            val minLng = points.minOf { it.lng }
            val maxLng = points.maxOf { it.lng }
            val lngScale = cos(Math.toRadians((minLat + maxLat) / 2))
            val w = max((maxLng - minLng) * lngScale, 1e-4)
            val h = max(maxLat - minLat, 1e-4)
            val pad = 40f
            val scale = min((size.width - 2 * pad) / w, (size.height - 2 * pad) / h).toFloat()
            val offX = (size.width - (w * scale).toFloat()) / 2
            val offY = (size.height - (h * scale).toFloat()) / 2
            fun project(lat: Double, lng: Double) = Offset(
                offX + ((lng - minLng) * lngScale * scale).toFloat(),
                offY + ((maxLat - lat) * scale).toFloat(),
            )
            option.legs.forEach { leg ->
                val pts = leg.path.map { project(it.lat, it.lng) }
                val walk = leg.mode == TransportMode.WALK
                pts.zipWithNext().forEach { (a, b) ->
                    drawLine(
                        Ink, a, b, strokeWidth = if (walk) 6f else 10f, cap = StrokeCap.Round,
                        pathEffect = if (walk) PathEffect.dashPathEffect(floatArrayOf(14f, 14f)) else null,
                    )
                }
            }
            val stops = option.legs.map { it.path.first() } + option.legs.last().path.last()
            stops.forEachIndexed { i, c ->
                val p = project(c.lat, c.lng)
                val end = i == 0 || i == stops.lastIndex
                drawCircle(Ink, if (end) 18f else 13f, p)
                drawCircle(Paper, if (end) 8f else 6f, p)
            }
        }
    }
}
