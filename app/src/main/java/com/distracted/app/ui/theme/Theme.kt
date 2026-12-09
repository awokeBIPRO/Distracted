package com.distracted.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val ObsidianBg = Color(0xFF0B0E14)
val SlateSurface = Color(0xFF131926)
val SlateSurfaceElevated = Color(0xFF1B2336)
val SlateOutline = Color(0xFF2B354B)

val ShieldRed = Color(0xFFEF4444)
val ShieldRedContainer = Color(0xFF3A161B)
val GuardEmerald = Color(0xFF10B981)
val GuardEmeraldContainer = Color(0xFF0E2E24)
val WarnAmber = Color(0xFFF59E0B)
val WarnAmberContainer = Color(0xFF33250B)
val FocusIndigo = Color(0xFF6366F1)
val FocusIndigoContainer = Color(0xFF1E2247)

val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

private val DistractedDarkScheme = darkColorScheme(
    primary = ShieldRed,
    onPrimary = Color.White,
    primaryContainer = ShieldRedContainer,
    onPrimaryContainer = Color(0xFFFECACA),
    secondary = FocusIndigo,
    onSecondary = Color.White,
    secondaryContainer = FocusIndigoContainer,
    onSecondaryContainer = Color(0xFFE0E7FF),
    tertiary = GuardEmerald,
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = GuardEmeraldContainer,
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = SlateOutline,
    error = ShieldRed,
    onError = Color.White
)

@Composable
fun DistractedTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DistractedDarkScheme,
        content = content
    )
}
