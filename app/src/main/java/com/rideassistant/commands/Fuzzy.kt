// Small helpers for comparing spoken words with names, even when speech recognition
// gets a letter or two wrong (e.g. "rohith" for "Rohit").
package com.rideassistant.commands

object Fuzzy {

    /** Lower-case, remove punctuation/emoji, collapse spaces. Keeps letters of every language. */
    fun clean(text: String): String =
        text.lowercase()
            .replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    /** Number of single-letter changes needed to turn `a` into `b`. 0 means identical. */
    fun distance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }
}
