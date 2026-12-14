package com.dntasks.locked.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LockedDarkColors = darkColorScheme(
    primary = Color(0xFFFF6D00),
    onPrimary = Color(0xFF141414),
    secondary = Color(0xFF38BDF8),
    background = Color(0xFF0B0F17),
    surface = Color(0xFF131A26),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFE2E8F0),
    error = Color(0xFFEF4444)
)

@Composable
fun LockedTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LockedDarkColors,
        content = content
    )
}
