// Text styles used across the screens, so sizes stay consistent.
package com.rideassistant.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object RideText {
    /** Big screen heading, e.g. "Customize". */
    val ScreenTitle = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)

    /** Large heading on the ride screen, e.g. "Hey Ride". */
    val Display = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)

    /** Heading inside a card, e.g. "Quick Contacts". */
    val CardTitle = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)

    /** Normal readable text. */
    val Body = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = TextPrimary)

    /** Small grey helper text under titles. */
    val Caption = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, color = TextSecondary)

    /** Text on buttons. */
    val Button = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
}
