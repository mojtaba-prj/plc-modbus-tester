package com.mojtabaprj.plcmodbus.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val ConnectedGreen = Color(0xFF5EEA8C)
val InputOffRed = Color(0xFFFF5A5A)
val DisconnectedGray = Color(0xFF7C8B94)
val WarningAmber = Color(0xFFFFC167)
val LedOffColor = Color(0xFF2A353D)

private val PlcColorScheme = darkColorScheme(
    primary = Color(0xFF5DD9E8),
    onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58),
    onPrimaryContainer = Color(0xFFB8F1F7),
    secondary = WarningAmber,
    onSecondary = Color(0xFF422C00),
    secondaryContainer = Color(0xFF5C4100),
    onSecondaryContainer = Color(0xFFFFDEA5),
    tertiary = Color(0xFF9ED0FF),
    background = Color(0xFF0E1216),
    onBackground = Color(0xFFE2E8EC),
    surface = Color(0xFF12181D),
    onSurface = Color(0xFFE2E8EC),
    surfaceVariant = Color(0xFF1B242B),
    onSurfaceVariant = Color(0xFFB0BCC4),
    outline = Color(0xFF3C4A53),
    outlineVariant = Color(0xFF2A363E),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF5C0000),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val PlcTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 11.sp,
        lineHeight = 15.sp,
    ),
)

@Composable
fun PlcTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PlcColorScheme,
        typography = PlcTypography,
        content = content,
    )
}
