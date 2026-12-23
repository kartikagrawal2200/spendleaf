package com.kapex.spend

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

val BrandGreenDark = Color(0xFF0B7A5E)
val BrandGreenBright = Color(0xFF2EC07A)

const val THEME_SYSTEM = 0
const val THEME_LIGHT = 1
const val THEME_DARK = 2
const val THEME_WHITE = 3

fun themeModeLabel(mode: Int): String = when (mode) {
    THEME_WHITE -> "White"
    THEME_LIGHT -> "Light green"
    THEME_DARK -> "Dark"
    else -> "System default"
}

/**
 * Default theme: clean pure white background, near-black text, green accent only on main buttons.
 */
private val WhiteColors = lightColorScheme(
    primary = BrandGreenDark,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF0F4F2),
    onPrimaryContainer = Color(0xFF121212),
    secondary = BrandGreenDark,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF2F2F2),
    onSecondaryContainer = Color(0xFF121212),
    tertiary = Color(0xFF3E6373),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF121212),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF121212),
    surfaceVariant = Color(0xFFF0F0F0),
    onSurfaceVariant = Color(0xFF4B504E),
    surfaceContainer = Color(0xFFF6F6F6),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEEEEEE),
    outline = Color(0xFF9EA4A1),
    outlineVariant = Color(0xFFE0E2E1),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF)
)

private val LightColors = lightColorScheme(
    primary = BrandGreenDark,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCFF3E6),
    onPrimaryContainer = Color(0xFF00281D),
    secondary = BrandGreenBright,
    onSecondary = Color(0xFF003820),
    secondaryContainer = Color(0xFFD6F7E5),
    onSecondaryContainer = Color(0xFF042919),
    tertiary = Color(0xFF3E6373),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF5F9F7),
    onBackground = Color(0xFF141D19),
    surface = Color(0xFFF5F9F7),
    onSurface = Color(0xFF141D19),
    surfaceVariant = Color(0xFFE3ECE7),
    onSurfaceVariant = Color(0xFF3E4A44),
    surfaceContainer = Color(0xFFECF3EF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    outline = Color(0xFF707D76),
    outlineVariant = Color(0xFFC1CEC7),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF)
)

private val DarkColors = darkColorScheme(
    primary = BrandGreenBright,
    onPrimary = Color(0xFF003822),
    primaryContainer = BrandGreenDark,
    onPrimaryContainer = Color(0xFFE0FFF3),
    secondary = Color(0xFF73DFAA),
    onSecondary = Color(0xFF003822),
    secondaryContainer = Color(0xFF174A35),
    onSecondaryContainer = Color(0xFFC7F7DE),
    tertiary = Color(0xFFA6CCE0),
    onTertiary = Color(0xFF083545),
    background = Color(0xFF0E1512),
    onBackground = Color(0xFFE2EAE5),
    surface = Color(0xFF0E1512),
    onSurface = Color(0xFFE2EAE5),
    surfaceVariant = Color(0xFF23302A),
    onSurfaceVariant = Color(0xFFBBC9C1),
    surfaceContainer = Color(0xFF18221D),
    surfaceContainerLow = Color(0xFF141D19),
    outline = Color(0xFF85948C),
    outlineVariant = Color(0xFF394840),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

private val SpendLeafTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.Bold
    ),
    headlineMedium = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 17.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleSmall = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.3.sp
    ),
    labelSmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    )
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun KapexTheme(mode: Int, content: @Composable () -> Unit) {
    val dark = when (mode) {
        THEME_WHITE, THEME_LIGHT -> false
        THEME_DARK -> true
        else -> isSystemInDarkTheme()
    }
    val scheme = when (mode) {
        THEME_WHITE -> WhiteColors
        THEME_LIGHT -> LightColors
        THEME_DARK -> DarkColors
        else -> if (dark) DarkColors else LightColors
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity() ?: return@SideEffect
            val window = activity.window ?: return@SideEffect
            window.statusBarColor = scheme.background.toArgb()
            window.navigationBarColor = scheme.background.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = SpendLeafTypography,
        content = content
    )
}
