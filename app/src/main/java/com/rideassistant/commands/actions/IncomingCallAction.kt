// Answers or rejects a call that is ringing right now. Needs the "answer phone calls" permission.
package com.rideassistant.commands.actions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

class IncomingCallAction(private val context: Context) {

    private val telecom = context.getSystemService(TelecomManager::class.java)

    private fun allowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) ==
        PackageManager.PERMISSION_GRANTED

    /** Picks up the ringing call. Returns false if Android did not let us. */
    @Suppress("DEPRECATION")
    fun answer(): Boolean {
        if (!allowed()) return false
        return try {
            telecom.acceptRingingCall()
            true
        } catch (e: SecurityException) {
            false
        }
    }

    /** Hangs up on the ringing call (the caller hears it being declined). */
    @Suppress("DEPRECATION")
    fun reject(): Boolean {
        if (!allowed() || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return try {
            telecom.endCall()
        } catch (e: SecurityException) {
            false
        }
    }
}
