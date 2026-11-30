package com.nxthub.wabridge.presentation.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.nxthub.wabridge.domain.model.ThemePref

val Emerald = Color(0xFF0B8F73)
val Indigo = Color(0xFF4B6BFB)
val BrandGradient = Brush.linearGradient(listOf(Color(0xFF0FAE88), Color(0xFF0E8FA3), Color(0xFF2F6FE0)))
val SoftGradient = Brush.linearGradient(listOf(Color(0xFFCBF3E6), Color(0xFFDCE4FF)))

private val LightColors = lightColorScheme(
    primary = Emerald,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC9F2E5),
    onPrimaryContainer = Color(0xFF00382C),
    secondary = Indigo,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE4FF),
    onSecondaryContainer = Color(0xFF0B1F6B),
    tertiary = Color(0xFF8A5CF5),
    background = Color(0xFFE6F7F1),
    onBackground = Color(0xFF0F1D1A),
    surface = Color.White,
    onSurface = Color(0xFF0F1D1A),
    surfaceVariant = Color(0xFFE0EEEA),
    onSurfaceVariant = Color(0xFF3F4945),
    outline = Color(0xFF6F7975),
    outlineVariant = Color(0xFFC5D6D0),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surfaceContainerHigh = Color(0xFFF1F8F5),
    surfaceContainerHighest = Color(0xFFEAF3F0)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF52DDBB),
    onPrimary = Color(0xFF00382C),
    primaryContainer = Color(0xFF005143),
    onPrimaryContainer = Color(0xFFB5F2E1),
    secondary = Color(0xFFB4C2FF),
    onSecondary = Color(0xFF1B2D8C),
    secondaryContainer = Color(0xFF2C3FA6),
    onSecondaryContainer = Color(0xFFDCE1FF),
    tertiary = Color(0xFFD0BCFF),
    background = Color(0xFF07151B),
    onBackground = Color(0xFFE0ECE8),
    surface = Color(0xFF10242B),
    onSurface = Color(0xFFE0ECE8),
    surfaceVariant = Color(0xFF1D3239),
    onSurfaceVariant = Color(0xFFBFC9C5),
    outline = Color(0xFF899390),
    outlineVariant = Color(0xFF3F4945),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceContainerHigh = Color(0xFF1A2F36),
    surfaceContainerHighest = Color(0xFF223940)
)

private val AppTypography = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 27.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun WABridgeTheme(themePref: String, content: @Composable () -> Unit) {
    val dark = when (themePref) {
        ThemePref.DARK -> true
        ThemePref.SYSTEM -> isSystemInDarkTheme()
        else -> false
    }
    val colors = if (dark) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // Match the top and bottom of the glass background so the system bars blend in.
            window.statusBarColor = (if (dark) Color(0xFF06141A) else Color(0xFFDDF7EF)).toArgb()
            window.navigationBarColor = (if (dark) Color(0xFF110D27) else Color(0xFFF1EAFD)).toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = colors, typography = AppTypography, shapes = AppShapes, content = content)
}
