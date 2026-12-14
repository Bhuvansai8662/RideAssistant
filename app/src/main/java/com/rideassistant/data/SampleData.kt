// Example values shown the first time the app opens.
package com.rideassistant.data

object SampleData {
    const val WAKE_WORD = "Hey Ride"

    // The numbers below are only placeholders for the screen design. They are never dialled:
    // for these, the assistant looks the person up in your phone contacts by name instead.
    val quickContacts = listOf(
        QuickContact("Amma", "+91 98765 43210"),
        QuickContact("Dad", "+91 99887 65432"),
        QuickContact("Rohit", "+91 90123 45678"),
    )

    /** True for the placeholder numbers above. */
    fun isPlaceholder(number: String): Boolean = quickContacts.any { it.number == number }
}
