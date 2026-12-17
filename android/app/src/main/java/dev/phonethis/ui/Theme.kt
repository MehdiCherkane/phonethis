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
    primary = Color(0xFFFF5A1F),
    onPrimary = Color(0xFF111318),
    primaryContainer = Color(0xFFFFDCCB),
    onPrimaryContainer = Color(0xFF3A1205),
    secondary = Color(0xFF4B5160),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4E7EC),
    onSecondaryContainer = Color(0xFF111318),
    tertiary = Color(0xFF8A4B1F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE6D2),
    onTertiaryContainer = Color(0xFF351D08),
    background = Color(0xFFF4F5F7),
    onBackground = Color(0xFF111318),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111318),
    surfaceVariant = Color(0xFFE4E7EC),
    onSurfaceVariant = Color(0xFF4B5160),
    outline = Color(0xFF8B909C),
    outlineVariant = Color(0xFFD7DBE2),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surfaceTint = Color(0xFFFF5A1F),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFF7A45),
    onPrimary = Color(0xFF1A0D05),
    primaryContainer = Color(0xFF6B2A0B),
    onPrimaryContainer = Color(0xFFFFDBC8),
    secondary = Color(0xFFC3C7D1),
    onSecondary = Color(0xFF1A1C21),
    secondaryContainer = Color(0xFF2A2D34),
    onSecondaryContainer = Color(0xFFE4E7EC),
    tertiary = Color(0xFFE7BFA6),
    onTertiary = Color(0xFF442B1A),
    tertiaryContainer = Color(0xFF5D3F2B),
    onTertiaryContainer = Color(0xFFFFDCC5),
    background = Color(0xFF0B0C0F),
    onBackground = Color(0xFFEEF0F4),
    surface = Color(0xFF15171C),
    onSurface = Color(0xFFEEF0F4),
    surfaceVariant = Color(0xFF23262D),
    onSurfaceVariant = Color(0xFFB9BEC8),
    outline = Color(0xFF8B909C),
    outlineVariant = Color(0xFF3A3E46),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceTint = Color(0xFFFF7A45),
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
