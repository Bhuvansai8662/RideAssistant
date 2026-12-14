// Turns the words you said into a command the app understands.
// Right now: "call <name>". More commands (navigate, music...) are added here later.
package com.rideassistant.commands

sealed interface Command {
    /** Call someone. `name` can be empty if the user only said "call". */
    data class Call(val name: String) : Command

    /** "cancel", "stop", "never mind" */
    data object Cancel : Command

    /** Not understood. */
    data class Unknown(val text: String) : Command
}

object CommandParser {
    private val callWords = setOf("call", "phone", "dial", "ring")
    private val fillerWords = setOf("to", "a", "the", "my", "for", "up", "please")
    private val cancelWords = setOf("cancel", "stop", "never", "nevermind")

    fun parse(text: String): Command {
        val words = Fuzzy.clean(text).split(" ").filter { it.isNotEmpty() }
        if (words.isEmpty()) return Command.Unknown("")

        // "call amma", "make a call to amma", "please call my dad"
        val callIndex = words.indexOfFirst { it in callWords }
        if (callIndex >= 0) {
            val name = words.drop(callIndex + 1).filterNot { it in fillerWords }.joinToString(" ")
            return Command.Call(name)
        }

        if (words.first() in cancelWords) return Command.Cancel
        return Command.Unknown(words.joinToString(" "))
    }
}
