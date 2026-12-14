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

        // This reads every account on the phone (Google, SIM, phone-only), so all synced
        // Google contacts are included. One entry per person: their best number.
        val best = LinkedHashMap<Long, Pair<Int, ContactEntry>>()
        try {
            context.contentResolver.query(
                Phone.CONTENT_URI,
                arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.IS_SUPER_PRIMARY),
                null, null, null,
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(Phone.CONTACT_ID)
                val nameColumn = cursor.getColumnIndexOrThrow(Phone.DISPLAY_NAME)
                val numberColumn = cursor.getColumnIndexOrThrow(Phone.NUMBER)
                val typeColumn = cursor.getColumnIndexOrThrow(Phone.TYPE)
                val primaryColumn = cursor.getColumnIndexOrThrow(Phone.IS_SUPER_PRIMARY)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameColumn) ?: continue
                    val number = cursor.getString(numberColumn) ?: continue
                    val id = cursor.getLong(idColumn)
                    // Higher is better: the default number, then a mobile, then anything.
                    var rank = 0
                    if (cursor.getInt(typeColumn) == Phone.TYPE_MOBILE) rank += 1
                    if (cursor.getInt(primaryColumn) != 0) rank += 2
                    val old = best[id]
                    if (old == null || rank > old.first) best[id] = rank to ContactEntry(name = name, number = number)
                }
            }
        } catch (e: SecurityException) {
            // Permission was taken away while we were reading: use what we have.
        }
        return best.values.map { it.second }
    }
}
