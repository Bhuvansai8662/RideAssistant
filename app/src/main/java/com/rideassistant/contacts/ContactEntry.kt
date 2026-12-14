// One person in the phone book (or in your Quick Contacts list).
package com.rideassistant.contacts

data class ContactEntry(
    val name: String,
    /** Empty when we know the person but have no number yet. */
    val number: String,
    /** True for Quick Contacts (Amma, Dad...). They are checked before everyone else. */
    val important: Boolean = false,
)
