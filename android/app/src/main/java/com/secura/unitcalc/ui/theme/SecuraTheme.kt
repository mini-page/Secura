package com.secura.unitcalc.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.secura.unitcalc.R
import java.io.File

object SecuraColors {
    val Indigo = Color(0xFF575992)
    val IndigoDark = Color(0xFF8184CC)
    val IndigoTonalLight = Color(0xFFE7E8F6)
    val OnIndigoTonalLight = Color(0xFF282A52)
    val IndigoTonalDark = Color(0xFF262849)
    val OnIndigoTonalDark = Color(0xFFE4E6FF)

    val LightBg = Color(0xFFF6F7FC)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceAlt = Color(0xFFECEDF7)

    val DarkBg = Color(0xFF0E1117)
    val DarkSurface = Color(0xFF161B23)
    val DarkSurfaceAlt = Color(0xFF1E2431)

    val FolderDark = Color(0xFF1A1E28)
    val FolderAccentBlue = Color(0xFF2F80ED)

    val Emerald = Color(0xFF00995D)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFEF4444)
    val TerminalBg = Color(0xFF111827)

    val AccentSwatches = listOf(
        0xFF575992L to "Indigo",
        0xFF00995DL to "Emerald",
        0xFFD81B48L to "Crimson",
        0xFF7C3AEDL to "Violet",
        0xFFD97706L to "Amber",
        0xFF0D9488L to "Teal"
    )
}

val RammettoOneFamily = FontFamily(
    Font(R.font.rammetto_one_regular, FontWeight.Normal),
    Font(R.font.rammetto_one_regular, FontWeight.Medium),
    Font(R.font.rammetto_one_regular, FontWeight.SemiBold),
    Font(R.font.rammetto_one_regular, FontWeight.Bold)
)

val GoogleSansRoundedFamily = FontFamily(
    Font(R.font.google_sans_rounded_bold, FontWeight.Normal),
    Font(R.font.google_sans_rounded_bold, FontWeight.Medium),
    Font(R.font.google_sans_rounded_bold, FontWeight.SemiBold),
    Font(R.font.google_sans_rounded_bold, FontWeight.Bold)
)

val LocalSecuraDisplayFont = staticCompositionLocalOf { RammettoOneFamily }

private fun buildTypography(displayFamily: FontFamily, uiFamily: FontFamily): Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = displayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 36.sp,
        lineHeight = 44.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = displayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 25.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = uiFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = uiFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = uiFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp
    )
)

fun contrastOnColor(bg: Color): Color =
    if (bg.luminance() > 0.45f) Color(0xFF151822) else Color.White

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun SecuraUnitCalcTheme(
    themeMode: String = "system", // light | dark | system
    accentHex: Long = 0xFF575992L,
    fontChoice: String = "classic", // classic | google_sans | system | custom
    customFontPath: String? = null,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity() ?: return@SideEffect
            val window = activity.window
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }

    val baseAccent = Color(accentHex)
    val darkAccent = remember(accentHex) {
        Color(
            red = (baseAccent.red + 0.16f).coerceIn(0f, 1f),
            green = (baseAccent.green + 0.16f).coerceIn(0f, 1f),
            blue = (baseAccent.blue + 0.18f).coerceIn(0f, 1f),
            alpha = 1f
        )
    }

    val (displayFamily, uiFamily) = remember(fontChoice, customFontPath) {
        when (fontChoice) {
            "google_sans" -> GoogleSansRoundedFamily to GoogleSansRoundedFamily
            "system" -> FontFamily.Default to FontFamily.Default
            "custom" -> {
                val f = customFontPath?.let { File(it) }
                val custom = if (f != null && f.exists()) {
                    runCatching { FontFamily(Typeface.createFromFile(f)) }.getOrElse { GoogleSansRoundedFamily }
                } else GoogleSansRoundedFamily
                custom to custom
            }
            else -> RammettoOneFamily to GoogleSansRoundedFamily
        }
    }

    val lightScheme = lightColorScheme(
        primary = baseAccent,
        onPrimary = contrastOnColor(baseAccent),
        primaryContainer = baseAccent.copy(alpha = 0.13f),
        onPrimaryContainer = baseAccent,
        secondary = SecuraColors.Emerald,
        onSecondary = Color.White,
        secondaryContainer = baseAccent.copy(alpha = 0.10f),
        onSecondaryContainer = Color(0xFF1E2040),
        background = SecuraColors.LightBg,
        onBackground = Color(0xFF151822),
        surface = SecuraColors.LightSurface,
        onSurface = Color(0xFF151822),
        surfaceVariant = SecuraColors.LightSurfaceAlt,
        onSurfaceVariant = Color(0xFF5A6274),
        outlineVariant = Color(0xFFDCDFE9),
        error = SecuraColors.Rose,
        errorContainer = Color(0xFFFEE2E2),
        onErrorContainer = Color(0xFF991B1B),
        inverseSurface = Color(0xFF1F2430),
        inverseOnSurface = Color(0xFFF3F4F6)
    )

    val darkScheme = darkColorScheme(
        primary = darkAccent,
        onPrimary = contrastOnColor(darkAccent),
        primaryContainer = darkAccent.copy(alpha = 0.22f),
        onPrimaryContainer = Color(0xFFE4E6FF),
        secondary = SecuraColors.Emerald,
        onSecondary = Color(0xFF072219),
        secondaryContainer = darkAccent.copy(alpha = 0.18f),
        onSecondaryContainer = Color(0xFFDDE0FA),
        background = SecuraColors.DarkBg,
        onBackground = Color(0xFFF3F4F6),
        surface = SecuraColors.DarkSurface,
        onSurface = Color(0xFFF3F4F6),
        surfaceVariant = SecuraColors.DarkSurfaceAlt,
        onSurfaceVariant = Color(0xFF9CA3AF),
        outlineVariant = Color(0xFF2D3342),
        error = SecuraColors.Rose,
        errorContainer = Color(0xFF5C1922),
        onErrorContainer = Color(0xFFFECACA),
        inverseSurface = Color(0xFFEAECEF),
        inverseOnSurface = Color(0xFF151822)
    )

    val activeScheme = if (isDark) darkScheme else lightScheme
    CompositionLocalProvider(
        LocalSecuraDisplayFont provides displayFamily,
        LocalContentColor provides activeScheme.onBackground
    ) {
        MaterialTheme(
            colorScheme = activeScheme,
            typography = remember(displayFamily, uiFamily) { buildTypography(displayFamily, uiFamily) },
            content = content
        )
    }
}

@Composable
fun brandTitleFontFamily(fontChoice: String = "classic", customFontPath: String? = null): FontFamily {
    return remember(fontChoice, customFontPath) {
        when (fontChoice) {
            "google_sans" -> GoogleSansRoundedFamily
            "system" -> FontFamily.Default
            "custom" -> {
                val f = customFontPath?.let { File(it) }
                if (f != null && f.exists()) {
                    runCatching { FontFamily(Typeface.createFromFile(f)) }.getOrElse { RammettoOneFamily }
                } else {
                    RammettoOneFamily
                }
            }
            else -> RammettoOneFamily
        }
    }
}

/**
 * Custom classic Secura Folder-with-Shield-Keyhole emblem inspired by the original UI.
 */
@Composable
fun SecuraLockerEmblem(size: Dp = 84.dp, modifier: Modifier = Modifier) {
    val isDark = MaterialTheme.colorScheme.background.red < 0.2f
    val folderColor = if (isDark) Color(0xFF282D3D) else SecuraColors.FolderDark
    val shieldColor = if (isDark) Color(0xFFF3F4F6) else Color.White
    val keyholeColor = folderColor

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        drawRoundRect(
            color = SecuraColors.FolderAccentBlue,
            topLeft = Offset(w * 0.36f, h * 0.14f),
            size = Size(w * 0.56f, h * 0.24f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
        )
        drawRoundRect(
            color = folderColor,
            topLeft = Offset(w * 0.06f, h * 0.12f),
            size = Size(w * 0.38f, h * 0.26f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
        )
        drawRoundRect(
            color = folderColor,
            topLeft = Offset(w * 0.06f, h * 0.22f),
            size = Size(w * 0.88f, h * 0.64f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
        )

        val shield = Path().apply {
            val cx = w * 0.50f
            val top = h * 0.35f
            val bottom = h * 0.75f
            val hw = w * 0.19f
            moveTo(cx, top)
            lineTo(cx + hw, top + h * 0.055f)
            lineTo(cx + hw * 0.92f, h * 0.56f)
            cubicTo(cx + hw * 0.8f, h * 0.67f, cx + hw * 0.25f, h * 0.72f, cx, bottom)
            cubicTo(cx - hw * 0.25f, h * 0.72f, cx - hw * 0.8f, h * 0.67f, cx - hw * 0.92f, h * 0.56f)
            lineTo(cx - hw, top + h * 0.055f)
            close()
        }
        drawPath(shield, color = shieldColor)

        drawCircle(
            color = keyholeColor,
            radius = w * 0.042f,
            center = Offset(w * 0.50f, h * 0.50f)
        )
        drawRoundRect(
            color = keyholeColor,
            topLeft = Offset(w * 0.476f, h * 0.515f),
            size = Size(w * 0.048f, h * 0.095f),
            cornerRadius = CornerRadius(w * 0.02f, w * 0.02f)
        )
    }
}
