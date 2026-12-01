package com.projectfinance.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF176A51), onPrimary = Color.White,
    primaryContainer = Color(0xFFD8EFE2), onPrimaryContainer = Color(0xFF103C2D),
    secondary = Color(0xFF53634A), tertiary = Color(0xFF65548F),
    background = Color(0xFFF6F8F5), surface = Color(0xFFF6F8F5),
    surfaceContainerLow = Color(0xFFFFFFFF), surfaceContainer = Color(0xFFEDF2EC)
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF98D4B5), onPrimary = Color(0xFF003825),
    primaryContainer = Color(0xFF204D39), onPrimaryContainer = Color(0xFFD8EFE2),
    secondary = Color(0xFFBBCDB0), tertiary = Color(0xFFD0BDED),
    background = Color(0xFF111C16), surface = Color(0xFF111C16),
    surfaceContainerLow = Color(0xFF1A2820), surfaceContainer = Color(0xFF23332A)
)

@Composable
fun FinanceTheme(theme: String, content: @Composable () -> Unit) {
    val dark = when (theme) { "Dark" -> true; "Light" -> false; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
