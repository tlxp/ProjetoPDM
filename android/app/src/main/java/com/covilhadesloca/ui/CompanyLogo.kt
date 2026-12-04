package com.covilhadesloca.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.covilhadesloca.data.Company

/**
 * Logótipo oficial da companhia (res/drawable/company_*.png), mantendo a proporção.
 * Se o ficheiro não existir, mostra um selo com as iniciais na cor da marca.
 */
@Composable
fun CompanyLogo(company: Company, baseHeight: Dp = 40.dp, modifier: Modifier = Modifier) {
    // O ícone da Covilhã Mobilidade é quadrado; precisa de mais altura para ter o mesmo peso visual.
    val height = if (company.square) baseHeight * 1.5f else baseHeight
    val context = LocalContext.current
    val resId = context.resources.getIdentifier(company.resName, "drawable", context.packageName)
    if (resId != 0) {
        val painter = painterResource(resId)
        val size = painter.intrinsicSize
        val ratio = if (size.height > 0f) size.width / size.height else 1f
        Image(
            painter, company.name,
            modifier.height(height).aspectRatio(ratio),
            contentScale = ContentScale.Fit,
        )
    } else {
        Box(
            modifier.size(height).clip(RoundedCornerShape(height / 4)).background(Color(company.brandColor)),
            contentAlignment = Alignment.Center,
        ) {
            Text(company.short, color = OnAccent, fontWeight = FontWeight.ExtraBold, fontSize = (height.value * 0.36f).sp)
        }
    }
}

/** Logótipo sobre um cartão branco arredondado (para usar em fundos coloridos ou cinzentos). */
@Composable
fun LogoTile(company: Company, height: Dp = 32.dp, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(LogoBackground).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { CompanyLogo(company, height) }
}

/** Logótipo oficial dentro de um círculo branco pequeno e individual. */
@Composable
fun LogoCircle(company: Company, size: Dp = 64.dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val resId = context.resources.getIdentifier(company.resName, "drawable", context.packageName)
    Box(
        modifier
            .size(size)
            .shadow(2.dp, CircleShape)
            .clip(CircleShape)
            .background(LogoBackground)
            .border(1.dp, LogoBorder, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (resId != 0) {
            val painter = painterResource(resId)
            val s = painter.intrinsicSize
            val ratio = if (s.height > 0f) s.width / s.height else 1f
            Image(
                painter, company.name,
                Modifier.fillMaxWidth(if (company.square) 0.62f else 0.8f).aspectRatio(ratio),
                contentScale = ContentScale.Fit,
            )
        } else {
            Text(company.short, color = LogoInk, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.3f).sp)
        }
    }
}
