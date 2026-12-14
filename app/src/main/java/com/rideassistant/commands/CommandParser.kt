// Turns the words you said into a command the app understands.
//
//   "call amma"                        -> Call
//   "navigate to Forum Mall"           -> Navigate      ("take me to ...", "go to ...", "directions to ...")
//   "play Believer on Spotify"         -> Play          (the app part is optional)
//   "pause", "next song", "volume up"  -> Music         (any music app, even YouTube or Spotify)
package com.rideassistant.commands

/** The music apps "play <song>" can open. `spoken` is how you might say the name. */
enum class MusicApp(val label: String, val packageName: String, val spoken: List<String>) {
    Spotify("Spotify", "com.spotify.music", listOf("spotify", "spotifi", "spotty fy")),
    YouTubeMusic(
        "YouTube Music", "com.google.android.apps.youtube.music",
        listOf("youtube music", "you tube music", "yt music", "youtube", "you tube", "ytmusic"),
    ),
    JioSaavn("JioSaavn", "com.jio.media.jiobeats", listOf("jiosaavn", "jio saavn", "saavn", "savan")),
    Gaana("Gaana", "com.gaana", listOf("gaana", "gana")),
    Wynk("Wynk Music", "com.bsbportal.music", listOf("wynk music", "wynk", "wink")),
    AmazonMusic("Amazon Music", "com.amazon.mp3", listOf("amazon music", "amazon")),
}

/** Simple music buttons. */
enum class MusicControl { Pause, Resume, Next, Previous, VolumeUp, VolumeDown, VolumeMax, Mute, Unmute }

sealed interface Command {
    /** Call someone. `name` can be empty if the user only said "call". */
    data class Call(val name: String) : Command

    /** Show the way to a place. `place` is empty if the user only said "navigate". */
    data class Navigate(val place: String) : Command

    /** Pause, next, volume up... */
    data class Music(val control: MusicControl) : Command

    /** Play a song or artist, in `app` if one was named (otherwise the first installed). */
    data class Play(val query: String, val app: MusicApp?) : Command

    /** "cancel", "stop", "never mind" */
    data object Cancel : Command

    /** Not understood. */
    data class Unknown(val text: String) : Command
}

object CommandParser {
    private val callWords = setOf("call", "phone", "dial", "ring")
    private val fillerWords = setOf("to", "a", "the", "my", "for", "up", "please")
    private val cancelWords = setOf("cancel", "stop", "never", "nevermind")

    // Polite words at the start that change nothing: "please can you call amma"
    private val politeStart = setOf(
        "please", "hey", "hi", "ok", "okay", "can", "could", "would", "will", "you", "i", "want", "wanna",
        "need", "just", "now", "let", "lets", "me", "kindly", "to",
    )

    // Ways to ask for directions. The place is whatever comes after.
    private val navigationPhrases = listOf(
        listOf("navigate", "me", "to"), listOf("navigate", "to"), listOf("navigation", "to"),
        listOf("directions", "to"), listOf("direction", "to"), listOf("take", "me", "to"),
        listOf("show", "me", "the", "way", "to"), listOf("route", "to"), listOf("drive", "to"),
        listOf("head", "to"), listOf("go", "to"), listOf("navigate"), listOf("navigation"),
        listOf("directions"), listOf("direction"),
    )

    // Words that say "any music", not a song name: "play some music"
    private val genericMusic = setOf(
        "some", "the", "a", "my", "music", "song", "songs", "track", "tracks", "something", "again",
        "please", "now", "it", "playlist", "playing", "audio", "tune", "tunes",
    )

    fun parse(text: String): Command {
        var words = Fuzzy.clean(text).split(" ").filter { it.isNotEmpty() }
        while (words.isNotEmpty() && words.first() in politeStart && words.size > 1) words = words.drop(1)
        if (words.isEmpty()) return Command.Unknown("")

        val nav = findNavigation(words)
        val callIndex = words.indexOfFirst { it in callWords }

        // The earliest request wins, so "play call me maybe" plays a song and does not call "me maybe".
        if (words.first() == "play") return parsePlay(words)
        if (nav != null && words.first() in cancelWords) return Command.Cancel // "stop navigation"
        if (nav != null && (callIndex < 0 || nav.first <= callIndex)) {
            return Command.Navigate(words.drop(nav.second).dropWhile { it == "to" }.joinToString(" "))
        }

        musicControl(words)?.let { return Command.Music(it) }

        // "call amma", "make a call to amma", "please call my dad"
        if (callIndex >= 0) {
            val name = words.drop(callIndex + 1).filterNot { it in fillerWords }.joinToString(" ")
            return Command.Call(name)
        }

        if (words.first() in cancelWords) return Command.Cancel
        return Command.Unknown(words.joinToString(" "))
    }

    /** Where a navigation request starts, and where the place name begins. Null if there is none. */
    private fun findNavigation(words: List<String>): Pair<Int, Int>? {
        for (start in words.indices) {
            for (phrase in navigationPhrases) {
                if (start + phrase.size <= words.size && phrase.indices.all { words[start + it] == phrase[it] }) {
                    // "go to" and "head to" are only directions at the start ("I will go to sleep" is not)
                    if (phrase.size <= 2 && phrase.first() in setOf("go", "head", "drive", "route") && start != 0) continue
                    return start to (start + phrase.size)
                }
            }
        }
        return null
    }

    private fun parsePlay(words: List<String>): Command {
        var rest = words.drop(1)

        // "play next", "play previous song"
        if (rest.isNotEmpty() && rest.size <= 3) {
            musicControl(rest)?.let { if (it == MusicControl.Next || it == MusicControl.Previous) return Command.Music(it) }
        }

        // "... on spotify", "... from youtube music"
        var app: MusicApp? = null
        val joinIndex = rest.indexOfLast { it in setOf("on", "in", "from", "using", "with", "via") }
        if (joinIndex >= 0) {
            val named = findApp(rest.drop(joinIndex + 1).joinToString(" "))
            if (named != null) {
                app = named
                rest = rest.take(joinIndex)
            }
        } else {
            // "play spotify" / "play youtube music": the whole thing is just an app name
            findApp(rest.joinToString(" "))?.let { app = it; rest = emptyList() }
        }

        val songWords = rest.dropWhile { it in genericMusic }
        val onlyGeneric = songWords.isEmpty()
        return when {
            onlyGeneric && app == null -> Command.Music(MusicControl.Resume)
            onlyGeneric -> Command.Play("", app)
            else -> Command.Play(songWords.joinToString(" "), app)
        }
    }

    /** Which music app was named? ("spotify", "you tube music"). A letter or two wrong is fine. */
    fun findApp(spoken: String): MusicApp? {
        val said = spoken.trim()
        if (said.isEmpty()) return null
        MusicApp.entries.forEach { app -> if (said in app.spoken) return app }
        return MusicApp.entries.firstOrNull { app ->
            app.spoken.any { it.length >= 5 && Fuzzy.distance(said, it) <= 1 }
        }
    }

    /** Short phrases like "pause", "next song", "volume up". Longer sentences are not controls. */
    private fun musicControl(words: List<String>): MusicControl? {
        if (words.size > 5) return null
        val has = { w: String -> w in words }
        val first = words.first()

        return when {
            has("pause") || has("paws") || (first == "stop" && words.any { it in musicNouns }) -> MusicControl.Pause
            has("unmute") -> MusicControl.Unmute
            has("mute") || has("silence") -> MusicControl.Mute
            has("volume") || has("louder") || has("quieter") || has("softer") || has("sound") -> volumeControl(words)
            has("next") || has("skip") || (has("change") && words.any { it in musicNouns }) -> MusicControl.Next
            has("previous") || has("prev") || has("rewind") ||
                (has("last") && words.any { it in musicNouns }) || (has("go") && has("back")) -> MusicControl.Previous
            first in setOf("resume", "continue", "unpause", "start") && (words.size == 1 || words.any { it in musicNouns }) ->
                MusicControl.Resume
            else -> null
        }
    }

    private val musicNouns = setOf("music", "song", "songs", "track", "playing", "playback", "audio")

    private fun volumeControl(words: List<String>): MusicControl? = when {
        words.any { it in setOf("max", "maximum", "full", "highest") } -> MusicControl.VolumeMax
        words.any { it in setOf("down", "lower", "decrease", "reduce", "quieter", "softer", "less", "low") } -> MusicControl.VolumeDown
        words.any { it in setOf("up", "increase", "raise", "louder", "higher", "more", "high") } -> MusicControl.VolumeUp
        else -> null
    }
}
