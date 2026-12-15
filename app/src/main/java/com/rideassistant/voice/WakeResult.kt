// Reads the answer the offline speech engine (Vosk) gives and decides: was one of the words
// we are waiting for (the wake word, or "answer"/"reject" for a call) really said?
//
// Vosk answers with text like:  {"result":[{"conf":1.0,"word":"hey"},{"conf":0.98,"word":"ride"}], "text":"hey ride"}
// "conf" is how sure it is about each word (0 to 1). We only count a phrase when every word of it
// was heard, next to each other, with enough confidence. That avoids false alarms.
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
    fun grammarFor(wakeWord: String): String = grammarFor(listOf(wakeWord))

    /**
     * Tells Vosk which phrases to listen for. `decoys` are ordinary words that are not acted on;
     * giving the engine alternatives stops it from mistaking them for a real phrase
     * (for example "ride" sounding like "reject").
     */
    fun grammarFor(phrases: List<String>, decoys: List<String> = emptyList()): String =
        (phrases.map(::phraseFor) + decoys.map(::phraseFor) + "[unk]").joinToString(", ", "[", "]") { "\"$it\"" }

    fun heardWake(json: String, wakeWord: String, minConfidence: Double = MIN_CONFIDENCE): Boolean =
        heardPhrase(json, listOf(wakeWord), minConfidence) != null

    /** Which of the phrases (if any) was heard? Returns it as the caller wrote it. */
    fun heardPhrase(json: String, phrases: List<String>, minConfidence: Double = MIN_CONFIDENCE): String? {
        val heard = wordEntry.findAll(json).map { it.groupValues[2] to (it.groupValues[1].toDoubleOrNull() ?: 0.0) }.toList()
        return phrases.firstOrNull { phrase -> containsPhrase(heard, phraseFor(phrase), minConfidence) }
    }

    private val partialText = Regex(""""partial"\s*:\s*"([^"]*)"""")

    /** The words Vosk is picking up right now (for the on-screen "hearing" line). */
    fun partialTextOf(json: String): String = partialText.find(json)?.groupValues?.get(1)?.trim().orEmpty()

    /**
     * Does the half-finished text ("partial") already contain one of the phrases? Vosk only gives
     * a finished sentence after a pause, and music or road noise can keep it from ever pausing.
     * So we also peek at the partial text and, if the phrase is in it, ask for the final answer.
     */
    fun partialHas(json: String, phrases: List<String>): Boolean {
        val text = partialTextOf(json)
        if (text.isEmpty()) return false
        val padded = " $text "
        return phrases.any { " ${phraseFor(it)} " in padded }
    }

    private fun containsPhrase(heard: List<Pair<String, Double>>, phrase: String, minConfidence: Double): Boolean {
        val target = phrase.split(' ').filter { it.isNotBlank() }
        if (target.isEmpty() || heard.size < target.size) return false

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
