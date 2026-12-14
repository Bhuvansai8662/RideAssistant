// Decides whether what the phone heard contains your wake word, e.g. "hey ride".
// Speech recognition often mishears it ("hey right", "hi ride"), so the match is forgiving.
package com.rideassistant.voice

import com.rideassistant.commands.Fuzzy

class WakeWordMatcher(wakeWord: String) {

    /** `rest` is whatever was said after the wake word, e.g. "call amma". It can be empty. */
    data class Match(val rest: String)

    private val wake = Fuzzy.clean(wakeWord)
    private val wakeSize = wake.split(" ").size

    // A bit over one wrong letter per three is allowed: "hey right" still counts as "hey ride".
    private val allowedMistakes = wake.length * 3 / 8

    fun find(spoken: String): Match? {
        if (wake.isEmpty()) return null
        val words = Fuzzy.clean(spoken).split(" ").filter { it.isNotEmpty() }
        if (words.size < wakeSize) return null

        for (start in 0..words.size - wakeSize) {
            val candidate = words.subList(start, start + wakeSize).joinToString(" ")
            if (Fuzzy.distance(candidate, wake) <= allowedMistakes) {
                return Match(rest = words.drop(start + wakeSize).joinToString(" "))
            }
        }
        return null
    }
}
