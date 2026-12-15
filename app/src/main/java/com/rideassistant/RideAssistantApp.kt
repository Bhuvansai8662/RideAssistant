// The app's "traffic controller": decides which of the 3 screens is showing
// and holds the values they share (wake word and quick contacts).
package com.rideassistant

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rideassistant.bluetooth.EarbudsMonitor
import com.rideassistant.data.QuickContact
import com.rideassistant.data.SettingsStore
import com.rideassistant.service.RidePhase
import com.rideassistant.service.RideService
import com.rideassistant.service.RideState
import com.rideassistant.ui.components.GradientBackground
import com.rideassistant.ui.connect.ConnectScreen
import com.rideassistant.ui.customize.CustomizeScreen
import com.rideassistant.ui.ride.RideScreen
import com.rideassistant.ui.theme.RideAssistantTheme
import com.rideassistant.ui.theme.RideText
import com.rideassistant.ui.theme.TextSecondary

/** The three screens, in the order the user goes through them. */
enum class Screen { Connect, Customize, Ride }

/**
 * Lets the contact list survive screen rotation and the app being paused in the background.
 * It stores the list as plain text pairs: name, number, name, number...
 */
private val contactsSaver = listSaver<SnapshotStateList<QuickContact>, String>(
    save = { list -> list.flatMap { listOf(it.name, it.number) } },
    restore = { flat ->
        mutableStateListOf<QuickContact>().apply {
            flat.chunked(2).forEach { add(QuickContact(it[0], it[1])) }
        }
    },
)

@Composable
fun RideAssistantApp(
    earbudsMonitor: EarbudsMonitor,
    onAllowPermissions: () -> Unit,
    onStartRide: () -> Unit,
    onStopRide: () -> Unit,
) {
    val context = LocalContext.current

    // Wake word and contacts are saved on the phone, so they are still there next time.
    val store = remember { SettingsStore(context) }
    val versionName = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    var screen by rememberSaveable { mutableStateOf(Screen.Connect) }
    var wakeWord by rememberSaveable { mutableStateOf(store.wakeWord) }
    var earbudsMic by rememberSaveable { mutableStateOf(store.earbudsMic) }
    val contacts = rememberSaveable(saver = contactsSaver) {
        mutableStateListOf<QuickContact>().apply { addAll(store.quickContacts) }
    }

    RideAssistantTheme {
        GradientBackground {
            // Phone's Back button goes one screen back instead of closing the app
            BackHandler(enabled = screen != Screen.Connect) {
                screen = when (screen) {
                    Screen.Ride -> {
                        onStopRide()
                        Screen.Customize
                    }
                    else -> Screen.Connect
                }
            }

            when (screen) {
                Screen.Connect -> ConnectScreen(
                    state = earbudsMonitor.state,
                    onAllowPermissions = onAllowPermissions,
                    onContinue = { screen = Screen.Customize },
                )

                Screen.Customize -> CustomizeScreen(
                    wakeWord = wakeWord,
                    onWakeWordChange = {
                        wakeWord = it
                        store.wakeWord = it
                    },
                    earbudsMic = earbudsMic,
                    onEarbudsMicChange = {
                        earbudsMic = it
                        store.earbudsMic = it
                    },
                    contacts = contacts,
                    onAddContact = {
                        contacts.add(it)
                        store.quickContacts = contacts.toList()
                    },
                    onRemoveContact = {
                        contacts.remove(it)
                        store.quickContacts = contacts.toList()
                    },
                    onBack = { screen = Screen.Connect },
                    onSaveAndContinue = {
                        store.wakeWord = wakeWord
                        store.quickContacts = contacts.toList()
                        onStartRide()
                        screen = Screen.Ride
                    },
                )

                Screen.Ride -> RideScreen(
                    wakeWord = wakeWord,
                    phase = RideState.phase,
                    message = RideState.message,
                    heard = RideState.heard,
                    micLevel = RideState.micLevel,
                    hearing = RideState.hearing,
                    // Tap the orb (or "Hey Ride") to talk without saying the wake word.
                    // If Ride Mode is off, a tap switches it on. Holding the orb switches it off.
                    onTalk = {
                        if (RideState.phase == RidePhase.Stopped) onStartRide() else RideService.talk(context)
                    },
                    onStopRide = onStopRide,
                    // The power button: off -> on, on -> off
                    onToggleRide = { if (RideState.phase == RidePhase.Stopped) onStartRide() else onStopRide() },
                    // The settings button reopens Customize, so the wake word can be changed any time
                    onOpenSettings = {
                        onStopRide()
                        screen = Screen.Customize
                    },
                    // The other tiles get real actions in the next steps
                    onQuickAction = { notAvailableYet(context, it) },
                )
            }

            // Tiny version label at the bottom, so it is always clear which build is installed
            Text(
                text = "v$versionName",
                style = RideText.Caption.copy(fontSize = 10.sp, color = TextSecondary.copy(alpha = 0.5f)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 4.dp),
            )
        }
    }
}

private fun notAvailableYet(context: android.content.Context, name: String) {
    Toast.makeText(context, "$name is coming soon", Toast.LENGTH_SHORT).show()
}
