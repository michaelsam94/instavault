package app.instavault.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.instavault.designsystem.R

val PlexSans = FontFamily(
    Font(R.font.ibm_plex_sans_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_semibold, FontWeight.SemiBold),
)

val PlexSansArabic = FontFamily(
    Font(R.font.ibm_plex_sans_arabic_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_arabic_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_arabic_semibold, FontWeight.SemiBold),
)

val PlexMono = FontFamily(
    Font(R.font.ibm_plex_mono_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_mono_medium, FontWeight.Medium),
)

fun appTypography(arabic: Boolean): Typography {
    val family = if (arabic) PlexSansArabic else PlexSans
    fun style(
        weight: FontWeight,
        size: Int,
        line: Int,
        letter: Float = 0f,
        tabular: Boolean = false,
    ) = TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = if (arabic) 0.sp else letter.sp,
        fontFeatureSettings = if (tabular) "tnum" else null,
    )
    return Typography(
        displayLarge = style(FontWeight.SemiBold, 57, 64, -0.25f, tabular = true),
        displayMedium = style(FontWeight.SemiBold, 45, 52, tabular = true),
        headlineLarge = style(FontWeight.SemiBold, 32, 40),
        headlineMedium = style(FontWeight.Medium, 28, 36),
        titleLarge = style(FontWeight.SemiBold, 22, 28),
        titleMedium = style(FontWeight.Medium, 16, 24, 0.15f),
        bodyLarge = style(FontWeight.Normal, 16, 24, 0.5f),
        bodyMedium = style(FontWeight.Normal, 14, 20, 0.25f),
        labelLarge = style(FontWeight.Medium, 14, 20, 0.1f),
        labelSmall = style(FontWeight.Medium, 11, 16, 0.5f),
    )
}

val MonoIban = TextStyle(
    fontFamily = PlexMono,
    fontSize = 15.sp,
    lineHeight = 22.sp,
    letterSpacing = 0.5.sp,
)
