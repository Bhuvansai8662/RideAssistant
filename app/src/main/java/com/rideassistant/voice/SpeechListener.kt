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

    private val callbacks = object : RecognitionListener {
        override fun onResults(results: Bundle?) {
            val guesses = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            onResults(guesses)
        }

        override fun onError(error: Int) = onFailure(error)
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
        // A brand-new recogniser every time: reusing one for many rounds makes Google's
        // recogniser go quiet (no result, no error) after a few uses.
        recognizer?.destroy()
        val fresh = SpeechRecognizer.createSpeechRecognizer(context)
        fresh.setRecognitionListener(callbacks)
        recognizer = fresh
        fresh.startListening(request)
    }

    /** Stop listening right now without reporting a result. */
    fun cancel() {
        recognizer?.cancel()
    }

    fun destroy() {
        recognizer?.destroy()
        recognizer = null
    }
}
