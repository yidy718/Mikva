package dev.yidy.mikva.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MikvaBlue = Color(0xFF1B4F72)
private val MikvaBlueLight = Color(0xFF2E86C1)
private val MikvaTeal = Color(0xFF148F77)
private val MikvaSurface = Color(0xFFF8FAFC)

private val LightColors = lightColorScheme(
    primary = MikvaBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EAF8),
    onPrimaryContainer = Color(0xFF0E2F44),
    secondary = MikvaTeal,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1F2EB),
    onSecondaryContainer = Color(0xFF0B4F42),
    background = MikvaSurface,
    surface = Color.White,
    surfaceVariant = Color(0xFFEDF2F7),
    onSurfaceVariant = Color(0xFF475569),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FB3D5),
    onPrimary = Color(0xFF0A2538),
    primaryContainer = MikvaBlue,
    onPrimaryContainer = Color(0xFFD6EAF8),
    secondary = Color(0xFF76D7C4),
    onSecondary = Color(0xFF073B30),
    secondaryContainer = Color(0xFF115E50),
    onSecondaryContainer = Color(0xFFD1F2EB),
    background = Color(0xFF0F172A),
    surface = Color(0xFF1E293B),
    surfaceVariant = Color(0xFF334155),
    onSurfaceVariant = Color(0xFFCBD5E1),
)

@Composable
fun MikvaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
