// Finds the right person for a spoken name, e.g. "amma" -> Amma, "rohith" -> Rohit.
//
// Order of search:
//   1. Quick Contacts (your important people) first.
//   2. Then the whole phone book.
// Family words count as the same person: "mom", "mummy" and "amma" all find Amma.
// If two different people match equally well (two Ravis), the result is Ambiguous
// so the assistant can ask "Which one?" instead of calling the wrong person.
package com.rideassistant.contacts

import com.rideassistant.commands.Fuzzy

class ContactMatcher(
    private val important: List<ContactEntry>,
    private val all: List<ContactEntry>,
) {
    sealed interface Result {
        data class Found(val contact: ContactEntry) : Result
        data class Ambiguous(val options: List<ContactEntry>) : Result
        data object NotFound : Result
    }

    fun find(spoken: String): Result {
        val cleaned = Fuzzy.clean(spoken)
        if (cleaned.isEmpty()) return Result.NotFound
        val wanted = withFamilyWords(cleaned)
        // A contact saved with exactly the name you said always wins, even if other
        // contacts contain that word ("Priyatham" beats "Priyatham Mom").
        return search(important, wanted, exactOnly = true)
            ?: search(all, wanted, exactOnly = true)
            ?: search(important, wanted)
            ?: search(all, wanted)
            ?: Result.NotFound
    }

    private fun search(pool: List<ContactEntry>, wanted: List<String>, exactOnly: Boolean = false): Result? {
        val scored = pool.mapNotNull { contact ->
            if (exactOnly) {
                if (Fuzzy.clean(contact.name) in wanted) contact to 0 else null
            } else {
                score(contact, wanted)?.let { contact to it }
            }
        }
        if (scored.isEmpty()) return null

        val best = scored.minOf { it.second }
        val bestPeople = scored
            .filter { it.second == best }
            .map { it.first }
            // The same person can appear twice (quick list + phone book): keep one.
            .distinctBy { person -> person.number.filter { it.isDigit() }.takeLast(10).ifEmpty { person.name.lowercase() } }

        return if (bestPeople.size == 1) Result.Found(bestPeople.first())
        else Result.Ambiguous(bestPeople.take(3))
    }

    /** Lowest number of letter mistakes between what was said and this contact, or null if too different. */
    private fun score(contact: ContactEntry, wanted: List<String>): Int? {
        val name = Fuzzy.clean(contact.name)
        if (name.isEmpty()) return null

        // A single spoken word may match any word of the name ("ravi" -> "Ravi Kumar").
        // A longer spoken name must match the whole name ("ravi kumar").
        val singleWord = wanted.none { it.contains(' ') }
        val targets = if (singleWord) listOf(name) + name.split(" ") else listOf(name)

        var best: Int? = null
        for (word in wanted) {
            val allowed = allowedMistakes(word)
            for (target in targets) {
                val distance = Fuzzy.distance(word, target)
                if (distance <= allowed && (best == null || distance < best)) best = distance
            }
        }
        return best
    }

    /** Short words must be exact, longer words may have a mistake or two. */
    private fun allowedMistakes(word: String): Int =
        if (word.length <= 3) 0 else maxOf(1, word.length / 3)

    private fun withFamilyWords(spoken: String): List<String> {
        val group = familyGroups.firstOrNull { spoken in it } ?: return listOf(spoken)
        return (listOf(spoken) + group).distinct()
    }

    private companion object {
        val familyGroups = listOf(
            // "ama" and "amah" are how speech recognition often writes "Amma"
            setOf("amma", "ama", "amah", "mom", "mother", "mummy", "mumma"),
            setOf("dad", "daddy", "nanna", "father", "papa", "appa"),
        )
    }
}
