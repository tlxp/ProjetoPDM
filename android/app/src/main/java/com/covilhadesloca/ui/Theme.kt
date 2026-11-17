package com.covilhadesloca.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF1B1B1B)
val Paper = Color(0xFFFFFFFF)
val Soft = Color(0xFFF3F3F5)
val SoftDark = Color(0xFFE4E4E8)
val Muted = Color(0xFF666666)
val LineGrey = Color(0xFF9A9A9A)

@Composable
fun CovilhaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Ink,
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
