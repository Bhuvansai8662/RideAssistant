// The app's "traffic controller": decides which of the 3 screens is showing
// and holds the values they share (wake word and quick contacts).
package com.rideassistant

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.rideassistant.bluetooth.EarbudsMonitor
import com.rideassistant.data.SampleData
import com.rideassistant.ui.components.GradientBackground
import com.rideassistant.ui.connect.ConnectScreen
import com.rideassistant.ui.customize.CustomizeScreen
import com.rideassistant.ui.ride.RideScreen
import com.rideassistant.ui.theme.RideAssistantTheme

/** The three screens, in the order the user goes through them. */
enum class Screen { Connect, Customize, Ride }

@Composable
fun RideAssistantApp(
    earbudsMonitor: EarbudsMonitor,
    onAllowPermissions: () -> Unit,
) {
    var screen by rememberSaveable { mutableStateOf(Screen.Connect) }
    var wakeWord by rememberSaveable { mutableStateOf(SampleData.WAKE_WORD) }
    val contacts = remember { mutableStateListOf(*SampleData.quickContacts.toTypedArray()) }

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

                Screen.Ride -> RideScreen(wakeWord = wakeWord)
            }
        }
    }
}
