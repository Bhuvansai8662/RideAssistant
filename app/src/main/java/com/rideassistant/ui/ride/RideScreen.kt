// Screen 3: "Ride Mode".
// Glowing voice orb in the middle, and six quick-action tiles underneath.
// The status text shows what the background service is really doing (see service/RideState).
// The power button (top left) switches Ride Mode on and off. Tap the orb (or the wake word text) to talk right away.
package com.rideassistant.ui.ride

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.WbCloudy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rideassistant.service.RidePhase
import com.rideassistant.ui.components.GlassCard
import com.rideassistant.ui.components.GlassIconCircle
import com.rideassistant.ui.components.VoiceOrb
import com.rideassistant.ui.theme.GlowBlue
import com.rideassistant.ui.theme.GlowViolet
import com.rideassistant.ui.theme.RideText
import com.rideassistant.ui.theme.SuccessGreen
import com.rideassistant.ui.theme.TextPrimary
import com.rideassistant.ui.theme.TextSecondary

/** One quick-action tile: an icon and a label. */
private data class QuickAction(val icon: ImageVector, val label: String)

// The six tiles, in reading order (two rows of three).
private val quickActions = listOf(
    QuickAction(Icons.Rounded.Navigation, "Navigate"),
    QuickAction(Icons.Rounded.Call, "Call Contact"),
    QuickAction(Icons.Rounded.MusicNote, "Music"),
    QuickAction(Icons.Rounded.WbCloudy, "Weather"),
    QuickAction(Icons.Rounded.TwoWheeler, "Ride Info"),
    QuickAction(Icons.AutoMirrored.Rounded.FormatListBulleted, "Quick Note"),
)

@Composable
fun RideScreen(
    wakeWord: String,
    phase: RidePhase,
    message: String,
    heard: String,
    micLevel: Float = 0f,
    hearing: String = "",
    onTalk: () -> Unit,
    onStopRide: () -> Unit,
    onToggleRide: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onQuickAction: (String) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        TopBar(phase = phase, onToggleRide = onToggleRide, onOpenSettings = onOpenSettings)

        // The orb and greeting take all the free space and stay centered in it
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Tap = talk now (same as saying the wake word). Hold = switch Ride Mode off.
            VoiceOrb(
                modifier = Modifier.clip(CircleShape).combinedClickable(onClick = onTalk, onLongClick = onStopRide),
                diameter = 230.dp,
                listening = phase == RidePhase.Listening || phase == RidePhase.AwaitingCommand,
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = wakeWord,
                style = RideText.Display,
                textAlign = TextAlign.Center,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onTalk),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitleFor(phase, message),
                style = RideText.Caption,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            if (phase != RidePhase.Stopped) {
                // Proof that the phone hears you: a small level bar and the words it picks up
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.15f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(micLevel.coerceIn(0.03f, 1f))
                            .background(SuccessGreen),
                    )
                }
                if (hearing.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Hearing: $hearing",
                        style = RideText.Caption.copy(color = TextSecondary.copy(alpha = 0.6f)),
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (heard.isNotBlank() && phase != RidePhase.Stopped) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "You said: \"$heard\"",
                    style = RideText.Caption.copy(color = TextSecondary.copy(alpha = 0.7f)),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }

        QuickActionGrid(onQuickAction = onQuickAction)
        Spacer(Modifier.height(24.dp))
    }
}

/** The line under the wake word: the assistant's latest message, or a helpful default. */
private fun subtitleFor(phase: RidePhase, message: String): String = when {
    phase == RidePhase.Stopped -> message.ifBlank { "Ride Mode is off.\nTap the power button to start" }
    message.isNotBlank() -> message
    else -> "How can I help you?\nTap the orb to talk, power button to turn off"
}

private fun statusFor(phase: RidePhase): Pair<String, Color> = when (phase) {
    RidePhase.Stopped -> "Not listening" to TextSecondary
    RidePhase.Listening -> "Listening" to SuccessGreen
    RidePhase.AwaitingCommand -> "Say your command" to GlowBlue
    RidePhase.Speaking -> "Speaking" to GlowViolet
}

/** Top row: menu button, "Ride Mode / status" in the middle, settings button. */
@Composable
private fun TopBar(phase: RidePhase, onToggleRide: () -> Unit, onOpenSettings: () -> Unit) {
    val (statusText, statusColor) = statusFor(phase)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The ON / OFF switch: green when Ride Mode is on, grey when it is off. One tap changes it.
        val on = phase != RidePhase.Stopped
        GlassIconCircle(
            Icons.Rounded.PowerSettingsNew,
            if (on) "Ride Mode is on. Tap to turn off" else "Ride Mode is off. Tap to turn on",
            size = 52.dp,
            iconSize = 28.dp,
            tint = if (on) SuccessGreen else TextSecondary,
            onClick = onToggleRide,
        )
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Ride Mode", style = RideText.CardTitle)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Spacer(Modifier.width(6.dp))
                Text(statusText, style = RideText.Caption)
            }
        }
        GlassIconCircle(Icons.Rounded.Settings, "Settings", onClick = onOpenSettings)
    }
}

/** Two rows of three glass tiles. */
@Composable
private fun QuickActionGrid(onQuickAction: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        quickActions.chunked(3).forEach { rowActions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowActions.forEach { action ->
                    ActionTile(
                        action = action,
                        onClick = { onQuickAction(action.label) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionTile(action: QuickAction, onClick: () -> Unit, modifier: Modifier = Modifier) {
    GlassCard(
        modifier = modifier.height(88.dp),
        cornerRadius = 22.dp,
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = action.icon,
                contentDescription = null,
                tint = TextPrimary,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(action.label, style = RideText.Caption.copy(color = TextPrimary), textAlign = TextAlign.Center)
        }
    }
}
