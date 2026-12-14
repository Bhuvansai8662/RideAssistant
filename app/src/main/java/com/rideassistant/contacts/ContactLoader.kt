// Reads every contact (name and number) from the phone's address book.
// Needs the READ_CONTACTS permission; without it the list is simply empty.
package com.rideassistant.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.core.content.ContextCompat

object ContactLoader {

    fun load(context: Context): List<ContactEntry> {
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        if (!allowed) return emptyList()

        val contacts = mutableListOf<ContactEntry>()
        try {
            context.contentResolver.query(
                Phone.CONTENT_URI,
                arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER),
                null, null, null,
            )?.use { cursor ->
                val nameColumn = cursor.getColumnIndexOrThrow(Phone.DISPLAY_NAME)
                val numberColumn = cursor.getColumnIndexOrThrow(Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameColumn) ?: continue
                    val number = cursor.getString(numberColumn) ?: continue
                    contacts += ContactEntry(name = name, number = number)
                }
            }
        } catch (e: SecurityException) {
            // Permission was taken away while we were reading: use what we have.
        }
        return contacts
    }
}
