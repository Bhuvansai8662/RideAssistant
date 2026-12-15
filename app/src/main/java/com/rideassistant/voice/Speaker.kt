// The assistant's voice. speak("Calling Amma") says it out loud through the phone or earbuds,
// and runs `onDone` when it has finished talking (or after a safety timeout).
//
// Pausing the music while it talks is not done here: MusicPauser holds the pause for the whole
// conversation, so the music does not jump back on between sentences.
package com.rideassistant.voice

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class Speaker(context: Context) {

    private val main = Handler(Looper.getMainLooper())
    private val whenDone = ConcurrentHashMap<String, () -> Unit>()
    private val unfinished = HashSet<String>()                    // utterances still queued or being spoken
    private val waiting = ArrayDeque<Pair<String, String>>()     // text + id, used until the voice engine is ready
    private var engine: TextToSpeech? = null
    private var ready = false
    private var failed = false
    private var counter = 0

    init {
        engine = TextToSpeech(context.applicationContext) { status -> onEngineReady(status) }
    }

    /** `urgent` = drop whatever is queued or being said and speak this right now (incoming calls). */
    fun speak(text: String, urgent: Boolean = false, onDone: (() -> Unit)? = null) {
        if (urgent) {
            whenDone.clear()
            unfinished.clear() // the old sentences' callbacks must not fire later
            waiting.clear()
            engine?.stop()
        }
        val id = "utterance-${counter++}"
        unfinished.add(id)
        if (onDone != null) whenDone[id] = onDone
        // Safety net: never leave the assistant stuck if the voice engine goes silent.
        main.postDelayed({ finish(id) }, MAX_SPEAK_MS)

        when {
            failed -> main.post { finish(id) }
            ready -> engine?.speak(text, if (urgent) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, id)
            else -> waiting.add(text to id)
        }
    }

    fun shutdown() {
        main.removeCallbacksAndMessages(null)
        whenDone.clear()
        unfinished.clear()
        engine?.stop()
        engine?.shutdown()
        engine = null
    }

    private fun onEngineReady(status: Int) {
        val tts = engine
        if (status != TextToSpeech.SUCCESS || tts == null) {
            failed = true
            while (waiting.isNotEmpty()) finishLater(waiting.removeFirst().second)
            return
        }

        val result = tts.setLanguage(Locale.Builder().setLanguage("en").setRegion("IN").build())
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.US)
        }
        tts.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = finishLater(utteranceId)

            @Deprecated("Replaced by onError(utteranceId, errorCode)")
            override fun onError(utteranceId: String?) = finishLater(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = finishLater(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finishLater(utteranceId)
        })

        ready = true
        while (waiting.isNotEmpty()) {
            val (text, id) = waiting.removeFirst()
            tts.speak(text, TextToSpeech.QUEUE_ADD, null, id)
        }
    }

    // The engine reports on a background thread; hop to the main thread before running our code.
    private fun finishLater(id: String?) {
        if (id != null) main.post { finish(id) }
    }

    private fun finish(id: String) {
        if (!unfinished.remove(id)) return // already finished (the engine and the safety timer can both report)
        whenDone.remove(id)?.invoke()
    }

    private companion object {
        const val MAX_SPEAK_MS = 12_000L
    }
}
