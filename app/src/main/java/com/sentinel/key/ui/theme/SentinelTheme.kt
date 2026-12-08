package com.sentinel.key.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object SentinelPalette {
    val VoidBg = Color(0xFF050709)
    val Chassis = Color(0xFF0B0F14)
    val TelemetryWell = Color(0xFF070A0E)
    val Elevated = Color(0xFF111822)

    val BorderSubtle = Color(0xFF1A232E)
    val ReticleBracket = Color(0xFF2D3F52)

    val Cyan = Color(0xFF00E5C3)
    val CyanDim = Color(0xFF0B3A34)
    val Amber = Color(0xFFF5A623)
    val AmberDim = Color(0xFF3A290D)
    val Crimson = Color(0xFFFF3B4E)
    val CrimsonDim = Color(0xFF3D1017)

    val TextPrimary = Color(0xFFEDF2F7)
    val TextSecondary = Color(0xFF8B9BB4)
    val TextMuted = Color(0xFF4A586E)
}

object SentinelTypeStyles {
    val HudHeader = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        letterSpacing = 1.6.sp,
        color = SentinelPalette.TextPrimary
    )

    val MonoCode = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        letterSpacing = 4.sp,
        fontFeatureSettings = "tnum",
        color = SentinelPalette.TextPrimary
    )

    val MonoTelemetry = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.6.sp,
        fontFeatureSettings = "tnum",
        color = SentinelPalette.TextSecondary
    )

    val MonoBadge = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        letterSpacing = 1.1.sp,
        fontFeatureSettings = "tnum"
    )
}

private val SentinelDarkScheme = darkColorScheme(
    primary = SentinelPalette.Cyan,
    onPrimary = SentinelPalette.VoidBg,
    secondary = SentinelPalette.Amber,
    onSecondary = SentinelPalette.VoidBg,
    error = SentinelPalette.Crimson,
    onError = SentinelPalette.TextPrimary,
    background = SentinelPalette.VoidBg,
    onBackground = SentinelPalette.TextPrimary,
    surface = SentinelPalette.Chassis,
    onSurface = SentinelPalette.TextPrimary,
    surfaceVariant = SentinelPalette.Elevated,
    onSurfaceVariant = SentinelPalette.TextSecondary,
    outline = SentinelPalette.BorderSubtle
)

private val SentinelTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        letterSpacing = 2.sp,
        color = SentinelPalette.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        letterSpacing = 1.4.sp,
        color = SentinelPalette.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = SentinelPalette.TextSecondary
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 1.2.sp,
        fontFeatureSettings = "tnum",
        color = SentinelPalette.TextSecondary
    )
)

@Composable
fun SentinelKeyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SentinelDarkScheme,
        typography = SentinelTypography,
        content = content
    )
}
