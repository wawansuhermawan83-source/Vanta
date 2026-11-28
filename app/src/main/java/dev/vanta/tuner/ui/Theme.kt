package dev.vanta.tuner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class VColors(
    val bg: Color,
    val surface: Color,
    val panel: Color,
    val line: Color,
    val lineStrong: Color,
    val fg: Color,
    val dim: Color,
    val faint: Color,
    val inverse: Color,
    val inverseFg: Color
)

val Noir = VColors(
    bg = Color(0xFF000000),
    surface = Color(0xFF070707),
    panel = Color(0xFF0B0B0B),
    line = Color(0xFF1E1E1E),
    lineStrong = Color(0xFF3A3A3A),
    fg = Color(0xFFF4F4F4),
    dim = Color(0xFF9A9A9A),
    faint = Color(0xFF5E5E5E),
    inverse = Color(0xFFF4F4F4),
    inverseFg = Color(0xFF050505)
)

val Paper = VColors(
    bg = Color(0xFFF2F0EB),
    surface = Color(0xFFFAF9F6),
    panel = Color(0xFFF7F5F0),
    line = Color(0xFFD6D2C8),
    lineStrong = Color(0xFF8F8A7E),
    fg = Color(0xFF0C0C0C),
    dim = Color(0xFF5E5B54),
    faint = Color(0xFF8E8A80),
    inverse = Color(0xFF0C0C0C),
    inverseFg = Color(0xFFF7F5F0)
)

val LocalV = staticCompositionLocalOf { Noir }

/** Derived from the real display so the same Compose tree fits phones and tablets. */
data class UiScale(val text: Float, val pad: Float, val compact: Boolean)
val LocalUiScale = staticCompositionLocalOf { UiScale(1f, 1f, false) }

val VType = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 54.sp,
        letterSpacing = (-2).sp,
        lineHeight = 56.sp
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 40.sp,
        letterSpacing = (-1.4).sp,
        lineHeight = 44.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        letterSpacing = (-0.6).sp,
        lineHeight = 28.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 19.sp,
        letterSpacing = (-0.3).sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        letterSpacing = (-0.1).sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 1.2.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        letterSpacing = 1.1.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Normal,
        fontSize = 9.sp,
        letterSpacing = 1.2.sp
    )
)

@Composable
fun VantaTheme(paper: Boolean, content: @Composable () -> Unit) {
    val c = if (paper) Paper else Noir
    val scheme = if (paper) {
        lightColorScheme(
            primary = c.fg, onPrimary = c.inverseFg, background = c.bg, onBackground = c.fg,
            surface = c.surface, onSurface = c.fg, surfaceVariant = c.panel, onSurfaceVariant = c.dim,
            outline = c.line, error = c.fg
        )
    } else {
        darkColorScheme(
            primary = c.fg, onPrimary = c.inverseFg, background = c.bg, onBackground = c.fg,
            surface = c.surface, onSurface = c.fg, surfaceVariant = c.panel, onSurfaceVariant = c.dim,
            outline = c.line, error = c.fg
        )
    }
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val width = config.screenWidthDp
    val base = when {
        width < 360 -> 0.88f
        width < 420 -> 0.96f
        width > 720 -> 1.14f
        else -> 1f
    }
    val scale = UiScale(
        text = base * config.fontScale.coerceIn(0.85f, 1.3f),
        pad = base.coerceIn(0.88f, 1.12f),
        compact = width < 380
    )
    CompositionLocalProvider(LocalV provides c, LocalUiScale provides scale) {
        MaterialTheme(colorScheme = scheme, typography = VType) {
            Box(Modifier.fillMaxSize().background(c.bg)) { content() }
        }
    }
}

@Composable
fun GridBackdrop(modifier: Modifier = Modifier) {
    val c = LocalV.current
    Row(modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(28) {
            Box(Modifier.weight(1f).size(width = 1.dp, height = 6.dp).background(if (it % 4 == 0) c.lineStrong else c.line))
        }
    }
}
