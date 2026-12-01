package com.example.mieititoli

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold)
)

val Bricolage = FontFamily(
    Font(R.font.bricolage_semibold, FontWeight.SemiBold),
    Font(R.font.bricolage_extrabold, FontWeight.ExtraBold)
)

data class ColoriExtra(val film: Color, val libro: Color, val serie: Color, val stella: Color) {
    fun di(tipo: Tipo) = when (tipo) {
        Tipo.FILM -> film
        Tipo.LIBRO -> libro
        Tipo.SERIE -> serie
    }
}

private val ExtraChiari = ColoriExtra(Color(0xFFC93F52), Color(0xFF23877C), Color(0xFFC77F00), Color(0xFFD99A00))
private val ExtraScuri = ColoriExtra(Color(0xFFE06A7A), Color(0xFF4CB4A8), Color(0xFFE7A63C), Color(0xFFF2C14E))
val LocalColoriExtra = staticCompositionLocalOf { ExtraChiari }

private val Chiaro = lightColorScheme(
    primary = Color(0xFF3949AB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE2E6F8),
    onPrimaryContainer = Color(0xFF3949AB),
    secondaryContainer = Color(0xFFE2E6F8),
    onSecondaryContainer = Color(0xFF3949AB),
    background = Color.White,
    onBackground = Color(0xFF1B1E2B),
    surface = Color.White,
    onSurface = Color(0xFF1B1E2B),
    surfaceVariant = Color(0xFFF3F4F9),
    onSurfaceVariant = Color(0xFF616679),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF7F8FB),
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFF3F4F9),
    outline = Color(0xFFCDD1DE),
    outlineVariant = Color(0xFFE1E4EE),
    error = Color(0xFFB3261E)
)

private val Scuro = darkColorScheme(
    primary = Color(0xFF9AA8FF),
    onPrimary = Color(0xFF151B44),
    primaryContainer = Color(0xFF283062),
    onPrimaryContainer = Color(0xFF9AA8FF),
    secondaryContainer = Color(0xFF283062),
    onSecondaryContainer = Color(0xFF9AA8FF),
    background = Color(0xFF171A25),
    onBackground = Color(0xFFE8EAF2),
    surface = Color(0xFF171A25),
    onSurface = Color(0xFFE8EAF2),
    surfaceVariant = Color(0xFF212534),
    onSurfaceVariant = Color(0xFF9CA1B5),
    surfaceContainerLowest = Color(0xFF12141D),
    surfaceContainerLow = Color(0xFF171A25),
    surfaceContainer = Color(0xFF1B1E2A),
    surfaceContainerHigh = Color(0xFF1E2230),
    surfaceContainerHighest = Color(0xFF212534),
    outline = Color(0xFF3A3F52),
    outlineVariant = Color(0xFF2A2E3E),
    error = Color(0xFFF2B8B5)
)

private val base = Typography()
private val TipografiaApp = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = Figtree),
    displayMedium = base.displayMedium.copy(fontFamily = Figtree),
    displaySmall = base.displaySmall.copy(fontFamily = Figtree),
    headlineLarge = base.headlineLarge.copy(fontFamily = Figtree),
    headlineMedium = base.headlineMedium.copy(fontFamily = Figtree),
    headlineSmall = base.headlineSmall.copy(fontFamily = Figtree),
    titleLarge = base.titleLarge.copy(fontFamily = Figtree),
    titleMedium = base.titleMedium.copy(fontFamily = Figtree),
    titleSmall = base.titleSmall.copy(fontFamily = Figtree),
    bodyLarge = base.bodyLarge.copy(fontFamily = Figtree),
    bodyMedium = base.bodyMedium.copy(fontFamily = Figtree),
    bodySmall = base.bodySmall.copy(fontFamily = Figtree),
    labelLarge = base.labelLarge.copy(fontFamily = Figtree),
    labelMedium = base.labelMedium.copy(fontFamily = Figtree),
    labelSmall = base.labelSmall.copy(fontFamily = Figtree)
)

@Composable
fun TemaApp(content: @Composable () -> Unit) {
    val scuro = isSystemInDarkTheme()
    CompositionLocalProvider(LocalColoriExtra provides if (scuro) ExtraScuri else ExtraChiari) {
        MaterialTheme(
            colorScheme = if (scuro) Scuro else Chiaro,
            typography = TipografiaApp,
            content = content
        )
    }
}
