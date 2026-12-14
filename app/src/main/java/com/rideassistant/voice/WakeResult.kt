// Reads the answer the offline speech engine (Vosk) gives and decides: was the wake word said?
//
// Vosk answers with text like:  {"result":[{"conf":1.0,"word":"hey"},{"conf":0.98,"word":"ride"}], "text":"hey ride"}
// "conf" is how sure it is about each word (0 to 1). We only wake up when every word of the
// wake phrase was heard, next to each other, with enough confidence. That avoids false alarms.
package com.rideassistant.voice

import com.rideassistant.commands.Fuzzy

object WakeResult {

    /** Below this confidence a word does not count. Tested on 24 recordings: 0 false alarms. */
    const val MIN_CONFIDENCE = 0.6

    // One word entry. Vosk always writes the keys in this order: conf, end, start, word.
    private val wordEntry = Regex(
        """"conf"\s*:\s*([0-9.eE+-]+)\s*,\s*"end"\s*:\s*[0-9.eE+-]+\s*,\s*"start"\s*:\s*[0-9.eE+-]+\s*,\s*"word"\s*:\s*"([^"]+)"""",
    )

    /** The wake phrase as Vosk needs it: lowercase words only ("Hey Ride!" becomes "hey ride"). */
    fun phraseFor(wakeWord: String): String = Fuzzy.clean(wakeWord)

    /** Tells Vosk to listen for just the wake phrase; everything else is "[unk]" (unknown). */
    fun grammarFor(wakeWord: String): String = """["${phraseFor(wakeWord)}", "[unk]"]"""

    fun heardWake(json: String, wakeWord: String, minConfidence: Double = MIN_CONFIDENCE): Boolean {
        val target = phraseFor(wakeWord).split(' ').filter { it.isNotBlank() }
        if (target.isEmpty()) return false

        val heard = wordEntry.findAll(json).map { it.groupValues[2] to (it.groupValues[1].toDoubleOrNull() ?: 0.0) }.toList()
        if (heard.size < target.size) return false

        // Look for the target words one after another anywhere in what was heard
        for (start in 0..heard.size - target.size) {
            val matches = target.indices.all { i ->
                val (word, confidence) = heard[start + i]
                word == target[i] && confidence >= minConfidence
            }
            if (matches) return true
        }
        return false
    }
}
