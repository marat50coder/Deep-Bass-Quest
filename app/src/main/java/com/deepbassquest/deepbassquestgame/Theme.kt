package com.deepbassquest.deepbassquestgame

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DeepBassColors = darkColorScheme(
    primary = Color(0xFFFFC43D),
    onPrimary = Color(0xFF3A2200),
    secondary = Color(0xFF35D6DC),
    onSecondary = Color(0xFF002B30),
    background = Color(0xFF021C30),
    surface = Color(0xFF073653),
    onSurface = Color.White,
    error = Color(0xFFFF705D)
)

@Composable
fun DeepBassTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DeepBassColors, content = content)
}
