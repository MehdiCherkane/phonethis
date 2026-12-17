package dev.phonethis.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

private val LightColors = lightColorScheme(
    primary = Color(0xFFC2410C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE2D0),
    onPrimaryContainer = Color(0xFF4A1800),
    secondary = Color(0xFF8A4B1F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFE6D2),
    onSecondaryContainer = Color(0xFF351D08),
    tertiary = Color(0xFF2E6B61),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFB4EFE2),
    onTertiaryContainer = Color(0xFF00201B),
    background = Color(0xFFFFF7F2),
    onBackground = Color(0xFF241A15),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF241A15),
    surfaceVariant = Color(0xFFF6E7DB),
    onSurfaceVariant = Color(0xFF65554B),
    outline = Color(0xFF8D7B70),
    outlineVariant = Color(0xFFDBC8BA),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surfaceTint = Color(0xFFC2410C),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB68A),
    onPrimary = Color(0xFF4C1B00),
    primaryContainer = Color(0xFF6D310A),
    onPrimaryContainer = Color(0xFFFFDBC8),
    secondary = Color(0xFFE7BFA6),
    onSecondary = Color(0xFF442B1A),
    secondaryContainer = Color(0xFF5D3F2B),
    onSecondaryContainer = Color(0xFFFFDCC5),
    tertiary = Color(0xFF99D0C4),
    onTertiary = Color(0xFF003730),
    tertiaryContainer = Color(0xFF145047),
    onTertiaryContainer = Color(0xFFB5F0E4),
    background = Color(0xFF1A120E),
    onBackground = Color(0xFFF0E0D7),
    surface = Color(0xFF221914),
    onSurface = Color(0xFFF0E0D7),
    surfaceVariant = Color(0xFF4D3F36),
    onSurfaceVariant = Color(0xFFD4C3B8),
    outline = Color(0xFF9C8C81),
    outlineVariant = Color(0xFF51433A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceTint = Color(0xFFFFB68A),
)

private val PhoneThisTypography = Typography().let { base ->
    base.copy(
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun PhoneThisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = PhoneThisTypography,
        content = content,
    )
}
