package com.peppe.atmlive.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight

val AtmOrange = Color(0xFFE35205)

private val LightColors = lightColorScheme(
    primary = Color(0xFFA33E00),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBCC),
    onPrimaryContainer = Color(0xFF360F00),
    secondary = Color(0xFF77574A),
    secondaryContainer = Color(0xFFFFDBCF),
    tertiary = Color(0xFF6A5E2F),
    tertiaryContainer = Color(0xFFF3E2A7),
    background = Color(0xFFFFF8F6),
    surface = Color(0xFFFFF8F6),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB595),
    onPrimary = Color(0xFF581E00),
    primaryContainer = Color(0xFF7C2E00),
    onPrimaryContainer = Color(0xFFFFDBCC),
    secondary = Color(0xFFE7BEAD),
    secondaryContainer = Color(0xFF5D4034),
    tertiary = Color(0xFFD6C68D),
    tertiaryContainer = Color(0xFF524619),
    background = Color(0xFF1A110E),
    surface = Color(0xFF1A110E),
)

@Composable
fun AtmTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    val base = Typography()
    val typography = base.copy(
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
