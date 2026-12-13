// A snapshot of what the first screen needs to know about your audio setup.
package com.rideassistant.bluetooth

data class EarbudsState(
    /** Is Bluetooth switched on in the phone? */
    val bluetoothOn: Boolean = false,
    /** Is any earbuds / headphones / headset connected right now? */
    val earbudsConnected: Boolean = false,
    /** Name of the connected earbuds, if Android tells us (e.g. "Redmi Buds 5"). */
    val earbudsName: String? = null,
    /** Did the user allow the app to use the microphone? */
    val micReady: Boolean = false,
) {
    /** Everything needed for Ride Mode is in place. */
    val allReady: Boolean get() = earbudsConnected && micReady
}
