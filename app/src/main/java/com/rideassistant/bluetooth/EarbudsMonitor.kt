// Watches your earbuds, Bluetooth and microphone permission, and keeps `state` up to date.
//
// How it works:
//  - Android's AudioManager lists every connected audio device (Bluetooth earbuds, wired
//    headphones, USB headsets...). We look for headset-type devices in that list.
//  - An AudioDeviceCallback tells us the moment a device is plugged in or removed.
//  - A broadcast receiver tells us when Bluetooth is switched on or off.
//  - The microphone check is simply "did the user grant the RECORD_AUDIO permission?".
//
// Usage: call start() when the screen becomes visible and stop() when it is hidden.
package com.rideassistant.bluetooth

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

class EarbudsMonitor(private val context: Context) {

    /** Latest snapshot. It is Compose "state", so screens redraw automatically when it changes. */
    var state by mutableStateOf(EarbudsState())
        private set

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val bluetoothAdapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private var started = false

    // Fires when any audio device is connected or disconnected.
    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }

    // Fires when Bluetooth is turned on or off.
    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = refresh()
    }

    fun start() {
        if (started) return
        started = true
        audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        ContextCompat.registerReceiver(
            context,
            bluetoothReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        refresh()
    }

    fun stop() {
        if (!started) return
        started = false
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
        context.unregisterReceiver(bluetoothReceiver)
    }

    /** Re-reads everything from the phone. Called automatically; also safe to call yourself. */
    fun refresh() {
        // Ask for both input devices (mics) and output devices (speakers / earbuds)
        val headset = audioManager
            .getDevices(AudioManager.GET_DEVICES_INPUTS or AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type in headsetTypes }

        state = EarbudsState(
            bluetoothOn = bluetoothAdapter?.isEnabled == true,
            earbudsConnected = headset != null,
            earbudsName = headset?.niceName(),
            micReady = hasPermission(Manifest.permission.RECORD_AUDIO),
        )
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** Android sometimes reports the phone's own model as the name. Ignore that. */
    private fun AudioDeviceInfo.niceName(): String? =
        productName?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != Build.MODEL }

    companion object {
        /** Permissions the first screen asks for. Bluetooth permission is needed on Android 12+. */
        fun requiredPermissions(): Array<String> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                arrayOf(Manifest.permission.RECORD_AUDIO)
            }

        /** Device kinds we count as "earbuds / headphones". */
        private val headsetTypes: Set<Int> = buildSet {
            add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)   // Bluetooth music
            add(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)    // Bluetooth calls (headset mic)
            add(AudioDeviceInfo.TYPE_WIRED_HEADSET)    // wired with mic
            add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES) // wired, no mic
            add(AudioDeviceInfo.TYPE_USB_HEADSET)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                add(AudioDeviceInfo.TYPE_HEARING_AID)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(AudioDeviceInfo.TYPE_BLE_HEADSET)  // newer Bluetooth LE earbuds
            }
        }
    }
}
