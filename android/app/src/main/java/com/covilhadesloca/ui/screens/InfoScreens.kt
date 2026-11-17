package com.covilhadesloca.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.Place
import com.covilhadesloca.data.PlaceCatalog
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Soft
import androidx.compose.foundation.background

/** "Paragens" — para já lista os terminais principais; ligar às paragens reais (API Covilhã Mobilidade) depois. */
@Composable
fun StopsScreen(onSelect: (Place) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("Paragens", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("Toca num local para planear uma viagem até lá.", color = Muted)
        Spacer(Modifier.height(16.dp))
        listOf(PlaceCatalog.busTerminal, PlaceCatalog.trainStation).forEach { place ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Soft)
                    .clickable { onSelect(place) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.LocationOn, null, Modifier.size(30.dp))
                Spacer(Modifier.size(14.dp))
                Column {
                    Text(place.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(place.subtitle, color = Muted)
                }
            }
        }
    }
}

@Composable
fun HelpScreen() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("Como chegar à Covilhã", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        GuideBlock(
            "Comboio (CP)",
            "Linha da Beira Baixa: Lisboa e Guarda ligam à Covilhã com Intercidades e Regionais. " +
                "A estação fica fora do centro; há autocarro urbano para a cidade.",
        )
        GuideBlock(
            "Rede Expressos",
            "Lisboa (Sete Rios) – Covilhã em cerca de 3 h 25 min, com partidas aproximadamente de 3 em 3 horas. " +
                "Chega à Central de Camionagem.",
        )
        GuideBlock(
            "FlixBus",
            "Porto e Viseu ligam à Covilhã com poucas partidas por dia. Convém confirmar o horário do dia.",
        )
        GuideBlock(
            "Dentro da cidade",
            "Rede urbana Covilhã Mobilidade (Transdev), bilhete simples a cerca de 1,50 €. " +
                "O centro é bastante inclinado: confirma o tempo a pé antes de decidir.",
        )
        Text("Os preços e horários são estimativas. Sem informação em tempo real.", color = Muted, fontSize = 14.sp)
    }
}

@Composable
private fun GuideBlock(title: String, text: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Soft)
            .padding(16.dp),
    ) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 19.sp)
        Spacer(Modifier.height(4.dp))
        Text(text, color = Muted, fontSize = 16.sp)
    }
}
