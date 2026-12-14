// A shared "notice board". The background service writes what it is doing here,
// and the Ride screen reads it, so the screen always shows the real status.
package com.rideassistant.service

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class RidePhase {
    /** Ride Mode is off. */
    Stopped,

    /** Waiting for you to say the wake word. */
    Listening,

    /** Heard the wake word, waiting for the command. */
    AwaitingCommand,

    /** The assistant is talking. */
    Speaking,
}

object RideState {
    var phase by mutableStateOf(RidePhase.Stopped)

    /** The last thing the assistant said or a short status line. Empty = show the default text. */
    var message by mutableStateOf("")

    /** The last thing the phone heard you say. */
    var heard by mutableStateOf("")
}
