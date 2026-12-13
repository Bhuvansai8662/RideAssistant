// The first thing Android starts. It draws edge-to-edge, owns the earbuds monitor,
// asks for permissions, and shows RideAssistantApp.
package com.rideassistant

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import com.rideassistant.bluetooth.EarbudsMonitor

class MainActivity : ComponentActivity() {

    private val earbudsMonitor by lazy { EarbudsMonitor(this) }

    // Shows Android's "Allow ...?" pop-up. Called again with the answer.
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        earbudsMonitor.refresh()

        // If the user chose "Don't ask again", the pop-up can never show again,
        // so send them to the app's settings page where they can allow it manually.
        val micDenied = results[Manifest.permission.RECORD_AUDIO] == false
        val blocked = !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.RECORD_AUDIO)
        if (micDenied && blocked) openAppSettings()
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

    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
        )
    }
}
