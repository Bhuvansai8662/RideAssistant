// Turns a phone number into the name saved in the phone's contacts ("+91 98765 43210" -> "Amma").
// Android does the matching, so different ways of writing the same number still match.
// Needs the contacts permission; returns null if the number is not saved or access is denied.
package com.rideassistant.contacts

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract

object CallerLookup {

    fun nameFor(context: Context, number: String): String? {
        if (number.isBlank()) return null
        return try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        } catch (e: SecurityException) {
            null
        }
    }
}
