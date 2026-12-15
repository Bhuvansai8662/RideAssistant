// Saves the wake word and quick contacts on the phone, so they are still there
// next time the app is opened. Both the screens and the background service read from here.
package com.rideassistant.data

import android.content.Context

class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("ride_settings", Context.MODE_PRIVATE)

    var wakeWord: String
        get() = prefs.getString(KEY_WAKE_WORD, null) ?: SampleData.WAKE_WORD
        set(value) = prefs.edit().putString(KEY_WAKE_WORD, value).apply()

    /** Listen for the wake word through the earbuds' microphone (works from a pocket; music sounds like a call). */
    var earbudsMic: Boolean
        get() = prefs.getBoolean(KEY_EARBUDS_MIC, true)
        set(value) = prefs.edit().putBoolean(KEY_EARBUDS_MIC, value).apply()

    var quickContacts: List<QuickContact>
        get() {
            val saved = prefs.getString(KEY_CONTACTS, null) ?: return SampleData.quickContacts
            if (saved.isEmpty()) return emptyList()
            return saved.split("\n").mapNotNull { line ->
                val parts = line.split("\t")
                if (parts.size == 2) QuickContact(parts[0], parts[1]) else null
            }
        }
        set(value) {
            // One contact per line, name and number separated by a tab.
            val text = value.joinToString("\n") { "${clean(it.name)}\t${clean(it.number)}" }
            prefs.edit().putString(KEY_CONTACTS, text).apply()
        }

    private fun clean(text: String) = text.replace(Regex("[\\t\\n\\r]"), " ")

    private companion object {
        const val KEY_EARBUDS_MIC = "earbuds_mic"
        const val KEY_WAKE_WORD = "wake_word"
        const val KEY_CONTACTS = "quick_contacts"
    }
}
