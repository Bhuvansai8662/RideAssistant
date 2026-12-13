// The "frosted glass" panel used for cards, buttons and tiles.
// Look: see-through white fill (brighter at the top) with a thin shiny border.
package com.rideassistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rideassistant.ui.theme.GlassBorderBright
import com.rideassistant.ui.theme.GlassBorderDim
import com.rideassistant.ui.theme.GlassFillBottom
import com.rideassistant.ui.theme.GlassFillTop

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val clickModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(GlassFillTop, GlassFillBottom)))
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(GlassBorderBright, GlassBorderDim)),
                shape = shape,
            )
            .then(clickModifier),
        content = content,
    )
}
