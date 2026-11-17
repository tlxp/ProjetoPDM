package com.covilhadesloca.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
 * Logótipo da companhia. Se existir um ficheiro res/drawable/<resName>.png (ou .webp/.xml),
 * usa-o; senão desenha um selo com as iniciais na cor da marca.
 */
@Composable
fun CompanyLogo(company: Company, size: Dp = 64.dp) {
    val context = LocalContext.current
    val resId = context.resources.getIdentifier(company.resName, "drawable", context.packageName)
    val shape = RoundedCornerShape(size / 4)
    Box(
        Modifier.size(size).clip(shape).background(if (resId != 0) Paper else Color(company.brandColor)),
        contentAlignment = Alignment.Center,
    ) {
        if (resId != 0) {
            Image(
                painterResource(resId), company.name,
                Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
            )
        } else {
            val onBrand = if (company.name == "FlixBus") Ink else Paper
            Text(company.short, color = onBrand, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.36f).sp)
        }
    }
}
