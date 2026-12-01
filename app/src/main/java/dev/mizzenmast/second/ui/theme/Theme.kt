package dev.mizzenmast.second.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mizzenmast.second.data.ThemeMode

/*
 * Second's identity is lime-on-ink. In dark mode the lime is the fill; in
 * light mode it flips — ink fills, lime is the mark on top of it. Keeping the
 * same two colours in both modes is what stops the light theme from looking
 * like a different app.
 */

private val Lime = Color(0xFFD6FF3F)
private val Ink = Color(0xFF0B0E10)

private val DarkColors = darkColorScheme(
    primary = Lime,
    onPrimary = Color(0xFF10130D),
    primaryContainer = Color(0xFF232B10),
    onPrimaryContainer = Lime,
    secondary = Color(0xFFB9C3CC),
    onSecondary = Ink,
    background = Ink,
    onBackground = Color(0xFFF2F4F5),
    surface = Color(0xFF14181B),
    onSurface = Color(0xFFF2F4F5),
    surfaceVariant = Color(0xFF1C2226),
    onSurfaceVariant = Color(0xFF8E969F),
    surfaceContainerHigh = Color(0xFF1C2226),
    outline = Color(0xFF2A3136),
    outlineVariant = Color(0xFF20262A),
    error = Color(0xFFFF7A6B),
    onError = Ink,
    scrim = Color(0xFF000000)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF16191B),
    onPrimary = Lime,
    primaryContainer = Color(0xFFE9F7B8),
    onPrimaryContainer = Color(0xFF2C3300),
    secondary = Color(0xFF4A5157),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF7F7F3),
    onBackground = Color(0xFF14171A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14171A),
    surfaceVariant = Color(0xFFEFF0EB),
    onSurfaceVariant = Color(0xFF5B6167),
    surfaceContainerHigh = Color(0xFFEFF0EB),
    outline = Color(0xFFDCDED8),
    outlineVariant = Color(0xFFE7E8E3),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    scrim = Color(0xFF000000)
)

/**
 * The only radii in the app. Screens use MaterialTheme.shapes.X, never a
 * literal dp, so two things that do the same job can't drift apart.
 *
 *   extraSmall  8  small tiles inside a card (monogram, theme segments)
 *   small      12  text fields, list rows inside sheets
 *   medium     16  FAB, snackbars, the busy pill
 *   large      20  cards and settings groups
 *   extraLarge 28  sheets, dialogs, the search bar (a pill at 56dp height)
 *
 * Buttons stay fully rounded (Material default). Nesting rule: a shape inside
 * a container with inset p uses a radius no larger than container - p, which
 * is why tiles inside a 20dp card are 8dp, not 20.
 */
val SecondShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * Tighter tracking than stock Material, and a tabular monospace face for the
 * codes themselves so the digits never shift width as they change.
 */
private val SecondTypography = Typography().let { base ->
    base.copy(
        displaySmall = base.displaySmall.copy(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        ),
        headlineMedium = base.headlineMedium.copy(letterSpacing = (-0.8).sp),
        headlineSmall = base.headlineSmall.copy(letterSpacing = (-0.5).sp),
        titleLarge = base.titleLarge.copy(letterSpacing = (-0.4).sp),
        titleMedium = base.titleMedium.copy(letterSpacing = (-0.1).sp),
        labelMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.4.sp
        )
    )
}

@Composable
fun SecondTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        dark -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SecondTypography,
        shapes = SecondShapes,
        content = content
    )
}
