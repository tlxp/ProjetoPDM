package com.covilhadesloca.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF111111)       // preto
val Paper = Color(0xFFFFFFFF)
val Soft = Color(0xFFF3F3F3)      // superfícies (cinzento neutro)
val SoftDark = Color(0xFFE3E3E3)
val Muted = Color(0xFF5E5E5E)
val LineGrey = Color(0xFF9E9E9E)

val Accent = Color(0xFFD62828)    // vermelho: ação principal e destaques
val AccentSoft = Color(0xFFFBE3E3)
val AccentDark = Color(0xFF8E1B1B)

@Composable
fun CovilhaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Accent,
            onPrimary = Paper,
            background = Paper,
            onBackground = Ink,
            surface = Paper,
            onSurface = Ink,
            surfaceVariant = Soft,
            onSurfaceVariant = Muted,
            outline = Ink,
        ),
        content = content,
    )
}
