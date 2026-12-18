package com.akashtv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import com.akashtv.R

object AkashColors {
    val Navy = Color(0xFF0B1026)
    val Background = Color(0xFF060914)
    val Surface = Color(0xFF121833)
    val SurfaceHigh = Color(0xFF1C2347)
    val SurfaceFocused = Color(0xFF2A3363)
    val Accent = Color(0xFF38BDF8)
    val Violet = Color(0xFF6D4AFF)
    val Dawn = Color(0xFFFFB547)
    val TextPrimary = Color(0xFFF5F7FF)
    val TextSecondary = Color(0xFFB9C0DA)
    val TextMuted = Color(0xFF7E87AA)
    val Imdb = Color(0xFFF5C518)
    val Live = Color(0xFFFF5A5F)
    val Progress = Accent
    val ProgressTrack = Color(0x40FFFFFF)
    val Scrim = Color(0xCC000000)
}

private fun inter(weight: Int) = Font(
    R.font.inter,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

private fun bengali(weight: Int) = Font(
    R.font.noto_sans_bengali,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700), inter(800))
val NotoBengali = FontFamily(bengali(400), bengali(500), bengali(600), bengali(700))

/** Text with Bengali letters needs the Bengali font. Fire OS does not always ship one. */
fun familyFor(text: String?): FontFamily =
    if (text != null && text.any { it in 'ঀ'..'৿' }) NotoBengali else Inter

private val tvTypography = Typography(
    displayLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.ExtraBold, fontSize = 56.sp, lineHeight = 62.sp),
    displayMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 50.sp),
    displaySmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp),
    headlineLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp),
    headlineMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp),
)

private val colorScheme = darkColorScheme(
    primary = AkashColors.Accent,
    onPrimary = AkashColors.Navy,
    secondary = AkashColors.Violet,
    onSecondary = Color.White,
    tertiary = AkashColors.Dawn,
    background = AkashColors.Background,
    onBackground = AkashColors.TextPrimary,
    surface = AkashColors.Surface,
    onSurface = AkashColors.TextPrimary,
    surfaceVariant = AkashColors.SurfaceHigh,
    onSurfaceVariant = AkashColors.TextSecondary,
    border = Color.White,
    inverseSurface = Color.White,
    inverseOnSurface = AkashColors.Navy,
)

/** Shared sizes. The UI is laid out for a 960 x 540 dp TV screen. */
object Dimens {
    val ScreenPadH = 58.dp
    val ScreenPadV = 28.dp
    val SidebarCollapsed = 76.dp
    val SidebarExpanded = 248.dp
    val RowGap = 26.dp
    val CardGap = 14.dp
    val PosterW = 132.dp
    val PosterH = 198.dp
    val LandscapeW = 236.dp
    val LandscapeH = 133.dp
    val CardRadius = 8.dp
    const val FocusScale = 1.08f
}

/** Pre-darkened gradients over backdrops. No live blur on the stick. */
object Scrims {
    val Left = Brush.horizontalGradient(
        0f to AkashColors.Background,
        0.32f to AkashColors.Background.copy(alpha = 0.86f),
        0.62f to AkashColors.Background.copy(alpha = 0.25f),
        1f to Color.Transparent,
    )
    val Bottom = Brush.verticalGradient(
        0f to Color.Transparent,
        0.55f to AkashColors.Background.copy(alpha = 0.55f),
        1f to AkashColors.Background,
    )
}

val LocalReduceMotion = staticCompositionLocalOf { false }

@Composable
fun AkashTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colorScheme, typography = tvTypography) {
        CompositionLocalProvider(content = content)
    }
}
