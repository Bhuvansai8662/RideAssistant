// The app's "traffic controller": decides which of the 3 screens is showing
// and holds the values they share (wake word and quick contacts).
package com.rideassistant

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.platform.LocalContext
import com.rideassistant.bluetooth.EarbudsMonitor
import com.rideassistant.data.QuickContact
import com.rideassistant.data.SampleData
import com.rideassistant.ui.components.GradientBackground
import com.rideassistant.ui.connect.ConnectScreen
import com.rideassistant.ui.customize.CustomizeScreen
import com.rideassistant.ui.ride.RideScreen
import com.rideassistant.ui.theme.RideAssistantTheme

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
) {
    val context = LocalContext.current
    var screen by rememberSaveable { mutableStateOf(Screen.Connect) }
    var wakeWord by rememberSaveable { mutableStateOf(SampleData.WAKE_WORD) }
    val contacts = rememberSaveable(saver = contactsSaver) {
        mutableStateListOf<QuickContact>().apply { addAll(SampleData.quickContacts) }
    }

    RideAssistantTheme {
        GradientBackground {
            // Phone's Back button goes one screen back instead of closing the app
            BackHandler(enabled = screen != Screen.Connect) {
                screen = when (screen) {
                    Screen.Ride -> Screen.Customize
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
                    onWakeWordChange = { wakeWord = it },
                    contacts = contacts,
                    onAddContact = { contacts.add(it) },
                    onRemoveContact = { contacts.remove(it) },
                    onBack = { screen = Screen.Connect },
                    onSaveAndContinue = { screen = Screen.Ride },
                )

                Screen.Ride -> RideScreen(
                    wakeWord = wakeWord,
                    // The settings button reopens Customize, so the wake word can be changed any time
                    onOpenSettings = { screen = Screen.Customize },
                    // The tiles are connected to real actions in the next steps; say so instead of doing nothing
                    onOpenMenu = { notAvailableYet(context, "Menu") },
                    onQuickAction = { notAvailableYet(context, it) },
                )
            }
        }
    }
}

private fun notAvailableYet(context: android.content.Context, name: String) {
    Toast.makeText(context, "$name is coming soon", Toast.LENGTH_SHORT).show()
}
