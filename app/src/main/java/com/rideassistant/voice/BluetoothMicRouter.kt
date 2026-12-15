// Asks Android to use the Bluetooth earbuds' microphone (instead of the phone's).
// Only used for the few seconds while the assistant listens for a command: switching the earbuds
// to their microphone mode lowers the music quality (and can pause some players), so it is
// released again as soon as the command has been heard.
// If there are no earbuds with a mic, or Android refuses, nothing changes and the phone mic is used.
package com.rideassistant.voice

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

class BluetoothMicRouter(context: Context) {

    private val audio = context.getSystemService(AudioManager::class.java)
    private var routed = false

    fun route() {
        if (routed) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val earbuds = audio.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
                if (earbuds != null) routed = audio.setCommunicationDevice(earbuds)
            } else if (audio.isBluetoothScoAvailableOffCall) {
                @Suppress("DEPRECATION")
                audio.startBluetoothSco()
                routed = true
            }
        } catch (e: Exception) {
            routed = false // fall back to the phone's mic
        }
    }

    /** Open the earbuds' mic again, e.g. after a phone call ended and Android reset the audio route. */
    fun forceRoute() {
        routed = false
        route()
    }

    fun release() {
        if (!routed) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audio.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audio.stopBluetoothSco()
            }
        } catch (e: Exception) {
            // Nothing more we can do.
        }
        routed = false
    }
}
