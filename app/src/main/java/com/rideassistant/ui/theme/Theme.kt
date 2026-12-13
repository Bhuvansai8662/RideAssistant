// Wraps the whole app so every screen uses the same dark theme.
package com.rideassistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val RideColorScheme = darkColorScheme(
    primary = GlowBlue,
    secondary = GlowViolet,
    background = NightDeep,
    surface = NightBlue,
    onPrimary = TextPrimary,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
)

@Composable
fun RideAssistantTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = RideColorScheme, content = content)
}
