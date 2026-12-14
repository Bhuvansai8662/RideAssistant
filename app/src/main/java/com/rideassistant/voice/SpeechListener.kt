// The assistant's ears. start() listens once; when you stop talking it calls `onResults`
// with up to three guesses of what you said (best guess first), or `onFailure` with an error code.
// Must be used from the main thread.
package com.rideassistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

class SpeechListener(
    private val context: Context,
    private val onResults: (List<String>) -> Unit,
    private val onFailure: (errorCode: Int) -> Unit,
) {
    private var recognizer: SpeechRecognizer? = null

    private val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        // Finish quickly once you stop talking, so the reply feels fast.
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 800L)
    }

    private var uses = 0

    // Each recogniser gets its own listener, so a late message from an old, destroyed
    // recogniser can never be mistaken for the answer to the current question.
    private fun callbacksFor(owner: Array<SpeechRecognizer?>) = object : RecognitionListener {
        override fun onResults(results: Bundle?) {
            if (owner[0] !== recognizer) return
            val guesses = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            onResults(guesses)
        }

        override fun onError(error: Int) {
            if (owner[0] !== recognizer) return
            // Code 11 / 10 mean the Google service dropped us: next time start with a fresh one.
            if (error == ERROR_SERVER_DISCONNECTED || error == ERROR_TOO_MANY_REQUESTS ||
                error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
            ) {
                destroy()
            }
            onFailure(error)
        }
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    /** Is a speech recognition service (normally the Google app) installed and enabled? */
    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun start() {
        // Reuse the recogniser (quick and stable), but replace it after a few rounds or after
        // any error, because an old one can go quiet.
        if (uses >= MAX_USES) destroy()
        val active = recognizer ?: run {
            val owner = arrayOfNulls<SpeechRecognizer>(1)
            val fresh = SpeechRecognizer.createSpeechRecognizer(context)
            owner[0] = fresh
            fresh.setRecognitionListener(callbacksFor(owner))
            recognizer = fresh
            uses = 0
            fresh
        }
        uses++
        active.startListening(request)
    }

    /** Stop listening right now without reporting a result. */
    fun cancel() {
        recognizer?.cancel()
    }

    fun destroy() {
        val old = recognizer
        recognizer = null // first, so anything the old one still says is ignored
        try {
            old?.destroy()
        } catch (e: Exception) {
            // Already gone
        }
    }

    private companion object {
        const val MAX_USES = 4
        const val ERROR_TOO_MANY_REQUESTS = 10   // SpeechRecognizer constants from Android 12
        const val ERROR_SERVER_DISCONNECTED = 11
    }
}
