// The assistant's voice. speak("Calling Amma") says it out loud through the phone or earbuds,
// and runs `onDone` when it has finished talking (or after a safety timeout).
//
// While it talks, the music (Spotify and others) is turned down a little ("ducked") and goes back
// to normal volume afterwards. It is not stopped.
package com.rideassistant.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class Speaker(context: Context) {

    private val main = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val whenDone = ConcurrentHashMap<String, () -> Unit>()
    private val unfinished = HashSet<String>()                    // utterances still queued or being spoken
    private val waiting = ArrayDeque<Pair<String, String>>()     // text + id, used until the voice engine is ready
    private var engine: TextToSpeech? = null
    private var ready = false
    private var failed = false
    private var counter = 0

    private val speechAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(speechAttributes)
        .setWillPauseWhenDucked(false)
        .setOnAudioFocusChangeListener { }
        .build()

    init {
        engine = TextToSpeech(context.applicationContext) { status -> onEngineReady(status) }
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        val id = "utterance-${counter++}"
        if (unfinished.isEmpty()) audioManager.requestAudioFocus(focusRequest) // lower the music
        unfinished.add(id)
        if (onDone != null) whenDone[id] = onDone
        // Safety net: never leave the assistant stuck if the voice engine goes silent.
        main.postDelayed({ finish(id) }, MAX_SPEAK_MS)

        when {
            failed -> main.post { finish(id) }
            ready -> engine?.speak(text, TextToSpeech.QUEUE_ADD, null, id)
            else -> waiting.add(text to id)
        }
    }

    fun shutdown() {
        main.removeCallbacksAndMessages(null)
        whenDone.clear()
        unfinished.clear()
        audioManager.abandonAudioFocusRequest(focusRequest)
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

        val result = tts.setLanguage(Locale("en", "IN"))
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.US)
        }
        tts.setAudioAttributes(speechAttributes)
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
        if (unfinished.isEmpty()) audioManager.abandonAudioFocusRequest(focusRequest) // music back to full volume
        whenDone.remove(id)?.invoke()
    }

    private companion object {
        const val MAX_SPEAK_MS = 12_000L
    }
}
