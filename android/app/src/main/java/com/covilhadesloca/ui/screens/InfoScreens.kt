package com.covilhadesloca.ui.screens

import com.covilhadesloca.ui.OnAccent
import com.covilhadesloca.ui.HeroStart
import com.covilhadesloca.ui.LogoBackground
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Work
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.Companies
import com.covilhadesloca.data.Company
import com.covilhadesloca.data.Place
import com.covilhadesloca.data.PlaceCatalog
import com.covilhadesloca.ui.Accent
import com.covilhadesloca.ui.AccentDark
import com.covilhadesloca.ui.LogoCircle
import com.covilhadesloca.ui.CompanyLogo
import com.covilhadesloca.ui.Ink
import com.covilhadesloca.ui.LineGrey
import com.covilhadesloca.ui.Muted
import com.covilhadesloca.ui.Paper
import com.covilhadesloca.ui.Soft

// ======================================================================================
// PARAGENS
// ======================================================================================

private data class StopGroup(val title: String, val icon: ImageVector, val color: Color, val places: List<Place>)

private fun stopGroups(): List<StopGroup> {
    val all = PlaceCatalog.covilhaPlaces
    fun named(vararg names: String) = all.filter { p -> names.any { p.name.startsWith(it) } }
    return listOf(
        StopGroup("Terminais", Icons.Filled.DirectionsBus, Color(0xFF0BA5E0), listOf(PlaceCatalog.busTerminal, PlaceCatalog.trainStation)),
        StopGroup("Universidade (UBI)", Icons.Filled.School, Color(0xFF7C3AED), named("UBI")),
        StopGroup("Centro da cidade", Icons.Filled.LocationCity, Color(0xFFEA7A0C), named("Praça do Município", "Mercado", "Biblioteca")),
        StopGroup("Jardins e lazer", Icons.Filled.Park, Color(0xFF16A34A), named("Jardim", "Estádio", "Pousada")),
        StopGroup("Compras", Icons.Filled.ShoppingBag, Color(0xFFDB2777), named("Shopping", "Serra Shopping")),
        StopGroup("Saúde", Icons.Filled.LocalHospital, Color(0xFFE0242E), named("Hospital")),
        StopGroup("Zonas de trabalho", Icons.Filled.Work, Color(0xFF5B6779), named("Parque Industrial")),
        StopGroup("Freguesias", Icons.Filled.Place, Color(0xFF0D9488), named("Tortosendo", "Boidobra")),
    )
}

/** Companhias que servem cada terminal (o resto da rede urbana não está listado por paragem). */
private fun companiesAt(place: Place): List<Company> = when (place.name) {
    PlaceCatalog.busTerminal.name -> listOf(Companies.redeExpressos, Companies.flixbus, Companies.covilhaMobilidade)
    PlaceCatalog.trainStation.name -> listOf(Companies.cp, Companies.covilhaMobilidade)
    else -> emptyList()
}

@Composable
fun StopsScreen(onSelect: (Place) -> Unit) {
    var query by remember { mutableStateOf("") }
    val matches = remember(query) { PlaceCatalog.search(query).map { it.name }.toSet() }
    val groups = stopGroups()
        .map { g -> if (query.isBlank()) g else g.copy(places = g.places.filter { it.name in matches }) }
        .filter { it.places.isNotEmpty() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(20.dp))
        Text("Paragens e locais", fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Escolhe um sítio da Covilhã para planear a viagem até lá.", color = Muted, fontSize = 16.sp)
        Spacer(Modifier.height(16.dp))

        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Soft).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, null, tint = Muted)
            Spacer(Modifier.size(12.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Procurar local…", color = LineGrey, fontSize = 17.sp)
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = TextStyle(fontSize = 17.sp, color = Ink),
                    cursorBrush = SolidColor(Ink), modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (groups.isEmpty()) {
            Spacer(Modifier.height(32.dp))
            Text("Nenhum local encontrado.", color = Muted, fontSize = 17.sp)
        }

        groups.forEach { group ->
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(group.color), contentAlignment = Alignment.Center) {
                    Icon(group.icon, null, Modifier.size(18.dp), tint = OnAccent)
                }
                Spacer(Modifier.size(10.dp))
                Text(group.title, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            group.places.forEach { place -> StopCard(place, group, onSelect) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StopCard(place: Place, group: StopGroup, onSelect: (Place) -> Unit) {
    val companies = companiesAt(place)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Soft)
            .clickable { onSelect(place) }
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val icon = if (place.name == PlaceCatalog.trainStation.name) Icons.Filled.Train else group.icon
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(group.color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = group.color) }
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f)) {
                Text(place.name, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                if (place.subtitle.isNotBlank()) Text(place.subtitle, color = Muted, fontSize = 14.sp)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Muted)
        }
        if (companies.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                companies.forEach { c ->
                    Box(
                        Modifier.clip(RoundedCornerShape(10.dp)).background(LogoBackground).padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) { CompanyLogo(c, 18.dp) }
                }
            }
        }
    }
}

// ======================================================================================
// AJUDA
// ======================================================================================

private data class Faq(val question: String, val answer: String)

private val faqs = listOf(
    Faq(
        "Os horários são em tempo real?",
        "Não. Mostramos os horários programados das companhias. Atrasos e cancelamentos não aparecem.",
    ),
    Faq(
        "Os preços são exatos?",
        "São estimativas. O bilhete urbano ronda 1,50 € e os interurbanos e o comboio dependem da distância. Confirma sempre o preço na companhia antes de comprar.",
    ),
    Faq(
        "A estação de comboios fica longe do centro?",
        "Fica fora do centro. Por isso a app propõe autocarro urbano ou ir a pé a partir da estação, consoante o destino.",
    ),
    Faq(
        "Como escolho um local no mapa?",
        "Em Planear a viagem toca em «Escolher no mapa», arrasta o mapa para mover o pino e confirma o local.",
    ),
    Faq(
        "Porque não encontra rotas?",
        "Por agora só estão cobertas a Covilhã e as cidades ligadas por comboio e autocarro expresso. Tenta outra hora ou outro destino.",
    ),
)

@Composable
fun HelpScreen() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(20.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(HeroStart, AccentDark)))
                .padding(22.dp),
        ) {
            Text("AJUDA", color = OnAccent.copy(alpha = 0.7f), fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(6.dp))
            Text("Chegar e andar na Covilhã", color = OnAccent, fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 31.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                "Comboio, autocarro expresso ou rede urbana: o que escolher, onde sair e quanto custa, mais ou menos.",
                color = OnAccent.copy(alpha = 0.85f), fontSize = 16.sp,
            )
        }

        SectionTitle("Como chegar à Covilhã")
        TransportHelp(
            Companies.cp,
            "Linha da Beira Baixa, com Intercidades e Regionais desde Lisboa, Guarda e Castelo Branco.",
            listOf("Estação fora do centro", "Mais confortável em viagens longas"),
        )
        TransportHelp(
            Companies.redeExpressos,
            "Lisboa (Sete Rios) – Covilhã em cerca de 3 h 25 min, com partidas de cerca de 3 em 3 horas.",
            listOf("Chega à Central de Camionagem", "Mais barato que o comboio"),
        )
        TransportHelp(
            Companies.flixbus,
            "Liga o Porto e Viseu à Covilhã, com poucas partidas por dia.",
            listOf("Poucas partidas: confirma o dia", "Chega à Central de Camionagem"),
        )

        SectionTitle("Dentro da cidade")
        TransportHelp(
            Companies.covilhaMobilidade,
            "Rede urbana com 16 linhas (operada pela Transdev), incluindo a Serra Shuttle. Bilhete simples a cerca de 1,50 €.",
            listOf("O centro é inclinado: vê o tempo a pé", "Transbordos contam como uma só viagem"),
        )

        SectionTitle("Perguntas frequentes")
        faqs.forEach { FaqItem(it) }

        Spacer(Modifier.height(16.dp))
        Text("Preços e horários são estimativas. Sem informação em tempo real.", color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Spacer(Modifier.height(26.dp))
    Text(text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun TransportHelp(company: Company, text: String, tips: List<String>) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Soft)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoCircle(company, 56.dp)
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f)) {
                Text(company.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(company.kind, color = Muted, fontSize = 14.sp)
            }
            val icon = if (company.mode == com.covilhadesloca.data.TransportMode.TRAIN) Icons.Filled.Train else Icons.Filled.DirectionsBus
            Box(Modifier.size(36.dp).clip(CircleShape).background(Ink), contentAlignment = Alignment.Center) {
                Icon(icon, company.kind, Modifier.size(20.dp), tint = Paper)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(text, fontSize = 16.sp, lineHeight = 22.sp)
        Spacer(Modifier.height(10.dp))
        tips.forEach { tip ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(Accent))
                Spacer(Modifier.size(10.dp))
                Text(tip, fontSize = 14.sp, color = Ink)
            }
        }
    }
}

@Composable
private fun FaqItem(faq: Faq) {
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Soft)
            .clickable { open = !open }
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(faq.question, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = Accent)
        }
        AnimatedVisibility(open) {
            Text(faq.answer, Modifier.padding(top = 8.dp), color = Muted, fontSize = 15.sp, lineHeight = 21.sp)
        }
    }
}
