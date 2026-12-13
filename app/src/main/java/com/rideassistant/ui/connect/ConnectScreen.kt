// Screen 1: "Check Your Earbuds".
// Shows whether Bluetooth, the earbuds and the mic are ready, then lets you continue.
// For now the three checks are sample values; real detection comes with the bluetooth/ package.
package com.rideassistant.ui.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rideassistant.ui.components.GlassButton
import com.rideassistant.ui.components.GlassCard
import com.rideassistant.ui.components.GlassIconCircle
import com.rideassistant.ui.theme.GlassBorderDim
import com.rideassistant.ui.theme.GlowBlue
import com.rideassistant.ui.theme.RideText
import com.rideassistant.ui.theme.SuccessGreen
import com.rideassistant.ui.theme.TextPrimary

@Composable
fun ConnectScreen(onContinue: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        // Scrollable content (scrolls only on very small phones)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(28.dp))
            AppLogo()
            Spacer(Modifier.height(14.dp))
            Text("Ride Assistant", style = RideText.ScreenTitle, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text("Your hands-free riding companion", style = RideText.Caption, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            EarbudsCheckCard()
        }

        Spacer(Modifier.height(16.dp))
        GlassButton(text = "Continue", onClick = onContinue)
        Spacer(Modifier.height(18.dp))
        PageDots(currentPage = 0, pageCount = 3, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(16.dp))
    }
}

/** Round logo at the top: a microphone inside a glowing ring. */
@Composable
private fun AppLogo() {
    GlassIconCircle(
        icon = Icons.Rounded.Mic,
        contentDescription = "Ride Assistant logo",
        size = 72.dp,
        iconSize = 38.dp,
    )
}

/** The big glass card with the earbuds picture and the three checks. */
@Composable
private fun EarbudsCheckCard() {
    GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 32.dp) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EarbudsIllustration()
            Spacer(Modifier.height(14.dp))
            Text("Check Your Earbuds", style = RideText.CardTitle)
            Spacer(Modifier.height(16.dp))

            StatusRow(Icons.Rounded.Bluetooth, "Bluetooth", ok = true)
            RowDivider()
            StatusRow(Icons.Rounded.Headphones, "Earbuds Connected", ok = true)
            RowDivider()
            StatusRow(Icons.Rounded.Mic, "Mic Ready", ok = true)
        }
    }
}

/**
 * Picture of the earbuds. It is a glowing circle with a headphones icon for now.
 * To use a real photo later, replace the body of this function with an Image(...).
 */
@Composable
private fun EarbudsIllustration() {
    Box(
        modifier = Modifier
            .size(112.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(listOf(GlowBlue.copy(alpha = 0.55f), Color.Transparent)),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Headphones,
            contentDescription = "Earbuds",
            tint = TextPrimary,
            modifier = Modifier.size(64.dp),
        )
    }
}

/** One line: [icon]  label ............ [green tick] */
@Composable
private fun StatusRow(icon: ImageVector, label: String, ok: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIconCircle(icon = icon, contentDescription = null, size = 36.dp, iconSize = 18.dp)
        Spacer(Modifier.width(14.dp))
        Text(label, style = RideText.Body, modifier = Modifier.weight(1f))
        if (ok) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(SuccessGreen),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Ready",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun RowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(GlassBorderDim),
    )
}

/** The little dots at the bottom showing which step you are on. */
@Composable
private fun PageDots(currentPage: Int, pageCount: Int, modifier: Modifier = Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        repeat(pageCount) { index ->
            val active = index == currentPage
            Box(
                modifier = Modifier
                    .height(8.dp)
                    .width(if (active) 24.dp else 8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = if (active) 0.9f else 0.35f)),
            )
        }
    }
}
