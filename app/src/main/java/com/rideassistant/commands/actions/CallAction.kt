// Places a phone call.
// It uses Android's telecom service, which can start a call even while the app is in the
// background (for example when the phone is in your pocket and the screen is off).
package com.rideassistant.commands.actions

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

class CallAction(private val context: Context) {

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

    /** Returns true if the call was started. */
    @SuppressLint("MissingPermission") // checked just above
    fun place(number: String): Boolean {
        if (!hasPermission()) return false
        val uri = Uri.fromParts("tel", number.filter { it.isDigit() || it == '+' }, null)

        return try {
            context.getSystemService(TelecomManager::class.java).placeCall(uri, Bundle())
            true
        } catch (e: Exception) {
            // Second try: the normal "call" screen, which works when the app is on screen.
            try {
                context.startActivity(Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (e2: Exception) {
                false
            }
        }
    }
}
