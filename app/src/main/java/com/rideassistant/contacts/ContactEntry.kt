// One person in the phone book (or in your Quick Contacts list).
package com.rideassistant.contacts

data class ContactEntry(
    val name: String,
    /** Empty when we know the person but have no number yet. */
    val number: String,
    /** True for Quick Contacts (Amma, Dad...). They are checked before everyone else. */
    val important: Boolean = false,
)

// Note: the phone book loader keeps ONE entry per person (their best number),
// so a person with two numbers is never confused with two different people.
