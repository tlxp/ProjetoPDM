package com.covilhadesloca.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.BusLine
import com.covilhadesloca.data.BusNetwork
import com.covilhadesloca.data.BusStop
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.PrimaryButton
import com.covilhadesloca.ui.Soft

/**
 * Painel de uma paragem da Covilhã Mobilidade: nome, linhas e "ir para aqui" / "partir daqui".
 * Tocar numa linha chama [onShowLine] (o ecrã desenha essa linha no mapa).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StopSheet(
    stop: BusStop,
    onDismiss: () -> Unit,
    onGoTo: () -> Unit,
    onStartFrom: () -> Unit,
    onShowLine: (BusLine) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Paper,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text("PARAGEM · COVILHÃ MOBILIDADE", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(4.dp))
            Text(stop.name, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Text("Linhas", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text("Toca numa linha para a ver no mapa", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                stop.lines.forEach { code ->
                    val line = BusNetwork.lines[code]
                    LineBadge(code, if (line == null) Modifier else Modifier.clickable { onShowLine(line) })
                }
            }
            stop.lines.mapNotNull { BusNetwork.lines[it] }.takeIf { it.isNotEmpty() }?.let { lines ->
                Spacer(Modifier.height(10.dp))
                lines.forEach { line ->
                    Text(
                        "${line.code} · ${line.name}",
                        Modifier.fillMaxWidth().clickable { onShowLine(line) }.padding(vertical = 3.dp),
                        color = Muted, fontSize = 14.sp,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Ir para aqui", onClick = onGoTo)
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Soft)
                    .clickable(onClick = onStartFrom),
                contentAlignment = Alignment.Center,
            ) { Text("Partir daqui", color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
        }
    }
}

fun lineColor(code: String): Color = BusNetwork.lines[code]?.colorHex?.let { hex ->
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
} ?: Ink

@Composable
fun LineBadge(code: String, modifier: Modifier = Modifier) {
    val color = lineColor(code)
    Box(
        modifier.clip(RoundedCornerShape(8.dp)).background(color).padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) { Text(code, color = if (color.luminance() > 0.5f) Ink else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
}

/** Cartão por cima do mapa enquanto uma linha está desenhada: código, nome, nº de paragens e fechar. */
@Composable
fun LineChip(line: BusLine, stopCount: Int, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .shadow(6.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(Paper)
            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineBadge(line.code)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(line.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$stopCount paragens", color = Muted, fontSize = 13.sp)
        }
        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Fechar linha") }
    }
}
