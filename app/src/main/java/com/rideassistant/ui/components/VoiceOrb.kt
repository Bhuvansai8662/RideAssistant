// The big glowing orb on the Ride screen.
// It gently pulses, and five white bars in the middle move like a sound wave
// while the assistant is listening.
package com.rideassistant.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rideassistant.ui.theme.GlowViolet

// How long each bar takes to move up and down. Different values make the wave look natural.
private val BarDurationsMs = listOf(700, 520, 880, 600, 760)

@Composable
fun VoiceOrb(
    modifier: Modifier = Modifier,
    diameter: Dp = 220.dp,
    listening: Boolean = true,
) {
    val transition = rememberInfiniteTransition(label = "orb")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (listening) 1.06f else 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )

    Box(modifier = modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(diameter).scale(pulse)) {
            val outerRadius = this.size.minDimension / 2
            val bodyRadius = outerRadius * 0.74f

            // 1) Soft violet glow around the orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GlowViolet.copy(alpha = 0.55f), Color.Transparent),
                    radius = outerRadius,
                ),
                radius = outerRadius,
            )

            // 2) The orb body: light on the top-left, deep violet on the bottom-right
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFD9E4FF),
                        Color(0xFF7C9BFF),
                        Color(0xFF6C3FE0),
                        Color(0xFF3B1E9E),
                    ),
                    center = Offset(center.x - bodyRadius * 0.3f, center.y - bodyRadius * 0.4f),
                    radius = bodyRadius * 1.6f,
                ),
                radius = bodyRadius,
            )

            // 3) Thin bright rim for the glossy edge
            drawCircle(
                color = Color.White.copy(alpha = 0.35f),
                radius = bodyRadius,
                style = Stroke(width = 2.dp.toPx()),
            )
        }

        WaveformBars(active = listening)
    }
}

@Composable
private fun WaveformBars(active: Boolean) {
    val transition = rememberInfiniteTransition(label = "bars")

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarDurationsMs.forEachIndexed { index, durationMs ->
            val level by transition.animateFloat(
                initialValue = 0.3f,
                targetValue = if (active) 1f else 0.3f,
                animationSpec = infiniteRepeatable(tween(durationMs, easing = LinearEasing), RepeatMode.Reverse),
                label = "bar$index",
            )
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height((18 + 34 * level).dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White),
            )
        }
    }
}
