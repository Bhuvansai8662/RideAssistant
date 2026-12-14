// The first thing Android starts. It draws edge-to-edge, owns the earbuds monitor,
// asks for permissions, starts/stops Ride Mode, and shows RideAssistantApp.
package com.rideassistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.rideassistant.bluetooth.EarbudsMonitor
import com.rideassistant.service.RideService

class MainActivity : ComponentActivity() {

    private val earbudsMonitor by lazy { EarbudsMonitor(this) }

    // Pop-up for the first screen (microphone + Bluetooth name).
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        earbudsMonitor.refresh()
        if (micBlockedForever(results)) openAppSettings()
    }

    // Pop-up for Ride Mode (microphone, phone, contacts, notifications).
    private val ridePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        earbudsMonitor.refresh()
        when {
            RideService.hasMicPermission(this) -> {
                launchRide()
                if (results[Manifest.permission.CALL_PHONE] == false) {
                    toast("Without phone permission I can listen, but I can't place calls.")
                } else if (results[Manifest.permission.READ_PHONE_STATE] == false ||
                    results[Manifest.permission.READ_CALL_LOG] == false
                ) {
                    toast("Without phone and call log permission I can't announce who is calling.")
                }
            }
            micBlockedForever(results) -> openAppSettings()
            else -> toast("Ride Mode needs the microphone to hear you.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Draw behind the status and navigation bars, with light icons (our background is dark)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            RideAssistantApp(
                earbudsMonitor = earbudsMonitor,
                onAllowPermissions = { permissionLauncher.launch(EarbudsMonitor.requiredPermissions()) },
                onStartRide = ::startRide,
                onStopRide = { RideService.stop(this) },
            )
        }
    }

    // Watch earbuds only while the app is on screen. onStart also runs when the user
    // comes back from Bluetooth or app settings, so the screen updates by itself.
    override fun onStart() {
        super.onStart()
        earbudsMonitor.start()
    }

    override fun onStop() {
        super.onStop()
        earbudsMonitor.stop()
    }

    /** Starts Ride Mode, asking for any missing permissions first. */
    private fun startRide() {
        val missing = RideService.requiredPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            launchRide()
        } else {
            ridePermissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun launchRide() {
        RideService.start(this)
        // Two settings pages at once would hide each other: battery first, overlay when we come back.
        if (!askToSkipBatterySaver()) askToShowOverUnderApps()
    }

    override fun onResume() {
        super.onResume()
        if (RideService.hasMicPermission(this)) askToShowOverUnderApps()
    }

    /**
     * "Display over other apps" lets Ride Assistant open Google Maps or a music app while the phone is
     * in your pocket. Asked once; nothing is drawn on the screen.
     */
    private fun askToShowOverUnderApps() {
        val prefs = getSharedPreferences("ride_settings", MODE_PRIVATE)
        if (Settings.canDrawOverlays(this) || prefs.getBoolean("asked_overlay", false)) return
        prefs.edit().putBoolean("asked_overlay", true).apply()
        try {
            toast("Switch on \"Allow display over other apps\" so I can open Maps and music by voice.")
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            toast("To open Maps by voice, allow \"Display over other apps\" for Ride Assistant in the phone's settings.")
        }
    }

    /**
     * Phones (OnePlus especially) switch off background apps to save battery, which would end
     * Ride Mode when the app is minimised. Ask once to be excluded from that.
     */
    private fun askToSkipBatterySaver(): Boolean {
        val power = getSystemService(PowerManager::class.java)
        val prefs = getSharedPreferences("ride_settings", MODE_PRIVATE)
        if (power.isIgnoringBatteryOptimizations(packageName) || prefs.getBoolean("asked_battery", false)) return false

        prefs.edit().putBoolean("asked_battery", true).apply()
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")),
            )
        } catch (e: Exception) {
            toast("For best results, set Ride Assistant's battery use to \"Unrestricted\" in the phone's settings.")
        }
        return true
    }

    /** True if the user said "Don't ask again" for the microphone, so only Settings can fix it. */
    private fun micBlockedForever(results: Map<String, Boolean>): Boolean {
        val micDenied = results[Manifest.permission.RECORD_AUDIO] == false
        val cannotAskAgain = !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.RECORD_AUDIO)
        return micDenied && cannotAskAgain
    }

    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
        )
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
