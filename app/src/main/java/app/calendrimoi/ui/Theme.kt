package app.calendrimoi.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/** Noms courts des couleurs du thème (voir Kit.kt), pour les écrans. */
@Immutable
data class MvColors(
    val accent: Color,
    val onAccent: Color,
    val background: Color,
    val card: Color,
    val field: Color,
    val separator: Color,
    val text: Color,
    val textSecondary: Color,
    val good: Color,
    val bad: Color,
    val warn: Color,
)

private val CalType = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em),
    headlineSmall = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
    titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.012).em),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, letterSpacing = (-0.012).em),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = (-0.01).em),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

/** [mode] : 0 = système, 1 = clair, 2 = sombre. */
@Composable
fun CalendrimoiTheme(mode: Int = 0, content: @Composable () -> Unit) {
    val dark = when (mode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = if (dark) CalDark else CalLight, typography = CalType, content = content)
}

object Palette {
    /** Suit le thème du moment, y compris celui, un cran plus clair, des fenêtres en sombre. */
    val colors: MvColors @Composable get() {
        val c = MaterialTheme.colorScheme
        return remember(c) {
            val dark = c.onSurface == Color.White
            MvColors(
                accent = c.primary, onAccent = c.onPrimary, background = c.background, card = c.surfaceContainerLowest, field = c.surfaceContainerHigh,
                separator = c.outlineVariant, text = c.onSurface, textSecondary = c.onSurfaceVariant,
                good = if (dark) Color(0xFF4CD083) else Color(0xFF1F7F3B), bad = c.error, warn = if (dark) Color(0xFFFFB340) else Color(0xFFB36200),
            )
        }
    }
}
