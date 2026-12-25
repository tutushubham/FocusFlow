package com.tutushubham.keeportoss.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.tutushubham.designsystem.DsTheme
import io.github.tutushubham.prefs.ThemeMode

private val Blue = Color(0xFF2060DF)

private val LightColors =
    lightColorScheme(
        primary = Blue,
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD8E4FF),
        onPrimaryContainer = Color(0xFF001B3D),
        secondary = Color(0xFF535F70),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFDCE3EE),
        onSecondaryContainer = Color(0xFF101C2B),
        background = Color(0xFFF6F6F8),
        onBackground = Color(0xFF1A1C1E),
        surface = Color.White,
        onSurface = Color(0xFF1A1C1E),
        surfaceVariant = Color(0xFFE1E4EA),
        onSurfaceVariant = Color(0xFF43474E),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF3F5F9),
        surfaceContainer = Color(0xFFEDF0F5),
        surfaceContainerHigh = Color(0xFFE7EBF1),
        surfaceContainerHighest = Color(0xFFE1E5EC),
        outline = Color(0xFF73777F),
        outlineVariant = Color(0xFFC3C7CF),
    )

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFFADC6FF),
        onPrimary = Color(0xFF002E69),
        primaryContainer = Color(0xFF003E8C),
        onPrimaryContainer = Color(0xFFD8E4FF),
        secondary = Color(0xFFBAC8DB),
        onSecondary = Color(0xFF233240),
        secondaryContainer = Color(0xFF334155),
        onSecondaryContainer = Color(0xFFDCE3EE),
        background = Color(0xFF111621),
        onBackground = Color(0xFFF1F5F9),
        surface = Color(0xFF0F172A),
        onSurface = Color(0xFFF1F5F9),
        surfaceVariant = Color(0xFF1E293B),
        onSurfaceVariant = Color(0xFF94A3B8),
        surfaceContainerLowest = Color(0xFF0B1120),
        surfaceContainerLow = Color(0xFF141C2E),
        surfaceContainer = Color(0xFF182236),
        surfaceContainerHigh = Color(0xFF1E293B),
        surfaceContainerHighest = Color(0xFF253247),
        outline = Color(0xFF8691A3),
        outlineVariant = Color(0xFF3B475A),
    )

private val AppShapes =
    Shapes(
        extraSmall = RoundedCornerShape(4.dp),
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(8.dp),
        large = RoundedCornerShape(12.dp),
    )

/** Whether this choice is dark right now; "same as phone" follows the phone. */
@Composable
fun ThemeMode.isDark(): Boolean =
    when (this) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

@Composable
fun AppTheme(
    themeMode: ThemeMode = ThemeMode.System,
    content: @Composable () -> Unit,
) {
    val dark = themeMode.isDark()
    DsTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        darkTheme = dark,
        shapes = AppShapes,
        content = content,
    )
}
