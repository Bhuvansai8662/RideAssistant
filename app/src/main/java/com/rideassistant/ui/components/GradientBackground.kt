// The dark navy-to-violet background with soft glowing blobs, shared by all screens.
package com.rideassistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.rideassistant.ui.theme.GlowBlue
import com.rideassistant.ui.theme.GlowViolet
import com.rideassistant.ui.theme.NightBlue
import com.rideassistant.ui.theme.NightDeep
import com.rideassistant.ui.theme.NightViolet

@Composable
fun GradientBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(NightDeep, NightBlue, NightViolet)))
            .drawBehind {
                // Blue glow near the top-left
                val topLeft = Offset(size.width * 0.1f, size.height * 0.15f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(GlowBlue.copy(alpha = 0.45f), Color.Transparent),
                        center = topLeft,
                        radius = size.width * 0.9f,
                    ),
                    radius = size.width * 0.9f,
                    center = topLeft,
                )
                // Violet glow near the bottom-right
                val bottomRight = Offset(size.width * 0.95f, size.height * 0.85f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(GlowViolet.copy(alpha = 0.5f), Color.Transparent),
                        center = bottomRight,
                        radius = size.width * 0.9f,
                    ),
                    radius = size.width * 0.9f,
                    center = bottomRight,
                )
            },
        content = content,
    )
}
