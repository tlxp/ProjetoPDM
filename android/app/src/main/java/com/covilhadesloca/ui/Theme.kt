package com.covilhadesloca.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Tema ativo. As cores abaixo leem este estado, por isso a app redesenha-se quando muda. */
object ThemeState {
    var dark by mutableStateOf(false)
}

private fun themed(light: Long, dark: Long) = Color(if (ThemeState.dark) dark else light)

val Ink: Color get() = themed(0xFF111111, 0xFFF3F3F3)       // texto principal
val Paper: Color get() = themed(0xFFFFFFFF, 0xFF121212)     // fundo
val Soft: Color get() = themed(0xFFF3F3F3, 0xFF222222)      // superfícies
val SoftDark: Color get() = themed(0xFFE3E3E3, 0xFF333333)
val Muted: Color get() = themed(0xFF5E5E5E, 0xFFABABAB)
val LineGrey: Color get() = themed(0xFF9E9E9E, 0xFF707070)
val AccentSoft: Color get() = themed(0xFFFBE3E3, 0xFF3A1C1C)
val HeroStart: Color get() = themed(0xFF111111, 0xFF2A2A2A) // início do gradiente dos cartões de guia

// Cores iguais nos dois temas
val Accent = Color(0xFFD62828)     // vermelho: ação principal e destaques
val AccentDark = Color(0xFF8E1B1B)
val OnAccent = Color(0xFFFFFFFF)   // texto/ícones sobre vermelho ou sobre os gradientes
val LogoBackground = Color(0xFFFFFFFF) // os logótipos oficiais precisam sempre de fundo branco
val LogoBorder = Color(0xFFE3E3E3)
val LogoInk = Color(0xFF111111)

@Composable
fun CovilhaTheme(content: @Composable () -> Unit) {
    val base = if (ThemeState.dark) darkColorScheme() else lightColorScheme()
    MaterialTheme(
        colorScheme = base.copy(
            primary = Accent,
            onPrimary = OnAccent,
            primaryContainer = AccentSoft,
            onPrimaryContainer = Ink,
            background = Paper,
            onBackground = Ink,
            surface = Paper,
            onSurface = Ink,
            surfaceVariant = Soft,
            onSurfaceVariant = Muted,
            surfaceContainer = Soft,
            surfaceContainerHigh = Soft,
            surfaceContainerHighest = SoftDark,
            outline = LineGrey,
        ),
        content = content,
    )
}
