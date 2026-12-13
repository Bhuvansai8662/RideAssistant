// Screen 1: "Check Your Earbuds".
// Shows whether Bluetooth, the earbuds and the mic are ready (real values from EarbudsMonitor),
// tells the user what to fix if something is missing, and enables Continue when all is ready.
package com.rideassistant.ui.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.rideassistant.bluetooth.EarbudsState
import com.rideassistant.ui.components.GlassButton
import com.rideassistant.ui.components.GlassCard
import com.rideassistant.ui.components.GlassIconCircle
import com.rideassistant.ui.theme.GlassBorderDim
import com.rideassistant.ui.theme.GlowBlue
import com.rideassistant.ui.theme.RideText
import com.rideassistant.ui.theme.SuccessGreen
import com.rideassistant.ui.theme.TextPrimary
import com.rideassistant.ui.theme.WarningOrange

@Composable
fun ConnectScreen(
    state: EarbudsState,
    onAllowPermissions: () -> Unit,
    onContinue: () -> Unit,
) {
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
            EarbudsCheckCard(state)
            Spacer(Modifier.height(16.dp))
            FixHint(state = state, onAllowPermissions = onAllowPermissions)
        }

        Spacer(Modifier.height(16.dp))
        GlassButton(text = "Continue", onClick = onContinue, enabled = state.allReady)

        // Escape hatch so the app can still be tried without earbuds (e.g. when testing at a desk)
        if (!state.allReady) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Skip for now",
                style = RideText.Caption.copy(textDecoration = TextDecoration.Underline),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clickable(onClick = onContinue)
                    .padding(6.dp),
            )
        }

        Spacer(Modifier.height(12.dp))
        PageDots(currentPage = 0, pageCount = 3, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(16.dp))
    }
}

/** Round logo at the top: a microphone on a glass circle. */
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
private fun EarbudsCheckCard(state: EarbudsState) {
    GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 32.dp) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EarbudsIllustration()
            Spacer(Modifier.height(14.dp))
            Text("Check Your Earbuds", style = RideText.CardTitle)
            Spacer(Modifier.height(16.dp))

            StatusRow(Icons.Rounded.Bluetooth, "Bluetooth", ok = state.bluetoothOn)
            RowDivider()
            StatusRow(
                icon = Icons.Rounded.Headphones,
                label = if (state.earbudsConnected) "Earbuds Connected" else "Earbuds Not Connected",
                ok = state.earbudsConnected,
                detail = state.earbudsName,
            )
            RowDivider()
            StatusRow(
                icon = Icons.Rounded.Mic,
                label = if (state.micReady) "Mic Ready" else "Mic Not Allowed",
                ok = state.micReady,
            )
        }
    }
}

/**
 * Tells the user the one most important thing to fix next. Shows nothing when all is ready.
 * Order matters: the microphone permission comes first because without it nothing else works.
 */
@Composable
private fun FixHint(state: EarbudsState, onAllowPermissions: () -> Unit) {
    when {
        !state.micReady -> {
            HintText("Allow microphone access so I can hear you.")
            Spacer(Modifier.height(10.dp))
            GlassCard(
                modifier = Modifier.height(44.dp),
                cornerRadius = 22.dp,
                onClick = onAllowPermissions,
            ) {
                Text(
                    "Allow access",
                    style = RideText.Body,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp),
                )
            }
        }

        !state.bluetoothOn && !state.earbudsConnected ->
            HintText("Turn on Bluetooth and connect your earbuds.")

        !state.earbudsConnected ->
            HintText("Connect your earbuds in your phone's Bluetooth settings.")
    }
}

@Composable
private fun HintText(text: String) {
    Text(text, style = RideText.Caption, textAlign = TextAlign.Center)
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

/** One line: [icon]  label (+ small detail) ............ [green tick or orange cross] */
@Composable
private fun StatusRow(icon: ImageVector, label: String, ok: Boolean, detail: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIconCircle(icon = icon, contentDescription = null, size = 36.dp, iconSize = 18.dp)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = RideText.Body)
            if (detail != null) Text(detail, style = RideText.Caption)
        }
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (ok) SuccessGreen else WarningOrange),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (ok) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = if (ok) "Ready" else "Not ready",
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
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
