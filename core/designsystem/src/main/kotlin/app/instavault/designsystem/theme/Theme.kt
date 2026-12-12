package app.instavault.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = Brand400,
    onPrimary = OnPrimaryLabel,
    primaryContainer = Brand100,
    onPrimaryContainer = Brand900,
    secondary = Brand600,
    onSecondary = OnPrimaryLabel,
    background = Neutral50,
    onBackground = Neutral900,
    surface = Neutral100,
    onSurface = Neutral900,
    surfaceVariant = Brand50,
    onSurfaceVariant = Neutral600,
    outline = Neutral200,
    outlineVariant = Neutral200,
    error = SemanticError,
    onError = OnPrimaryLabel,
)

private val DarkColors = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = Brand900,
    onPrimaryContainer = Brand100,
    secondary = DarkPrimary,
    onSecondary = DarkOnPrimary,
    background = DarkBackground,
    onBackground = Neutral50,
    surface = DarkSurface,
    onSurface = Neutral50,
    surfaceVariant = DarkSurfaceHi,
    onSurfaceVariant = Neutral200,
    outline = DarkOutline,
    outlineVariant = DarkOutline,
    error = SemanticError,
    onError = OnPrimaryLabel,
)

@Composable
fun InstaVaultTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val dynamic = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dynamic.withFixedBrand(darkTheme)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    val arabic = LocalConfiguration.current.locales[0].language == "ar"
    MaterialTheme(
        colorScheme = scheme,
        typography = appTypography(arabic),
        shapes = AppShapes,
        content = content,
    )
}

private fun ColorScheme.withFixedBrand(darkTheme: Boolean): ColorScheme = copy(
    primary = if (darkTheme) DarkPrimary else Brand400,
    onPrimary = if (darkTheme) DarkOnPrimary else OnPrimaryLabel,
    error = SemanticError,
)
