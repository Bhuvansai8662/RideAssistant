// Two small glass controls:
//  - GlassButton:     wide pill button with a label and an arrow ("Continue >")
//  - GlassIconCircle: round glass badge holding one icon (back, settings, list icons...)
package com.rideassistant.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rideassistant.ui.theme.RideText
import com.rideassistant.ui.theme.TextPrimary

@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showArrow: Boolean = true,
    enabled: Boolean = true,
) {
    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .alpha(if (enabled) 1f else 0.45f),   // dimmed when it cannot be pressed
        cornerRadius = 29.dp,
        onClick = if (enabled) onClick else null,
    ) {
        Text(text = text, style = RideText.Button, modifier = Modifier.align(Alignment.Center))
        if (showArrow) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = TextPrimary,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 18.dp)
                    .size(26.dp),
            )
        }
    }
}

@Composable
fun GlassIconCircle(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    tint: androidx.compose.ui.graphics.Color = TextPrimary,
    onClick: (() -> Unit)? = null,
) {
    GlassCard(
        modifier = modifier.size(size),
        cornerRadius = size / 2,
        onClick = onClick,
    ) {
        Box(modifier = Modifier.align(Alignment.Center)) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}
