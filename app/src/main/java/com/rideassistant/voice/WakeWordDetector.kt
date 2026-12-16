// Waits for chosen words using the offline speech engine: the wake word ("Hey Ride"), or
// "answer" / "reject" while the phone is ringing.
//
// Why this exists: the Google speech recogniser was being restarted over and over to "wait" for
// the wake word. Every restart grabbed the audio, which made Spotify and other music stutter and
// stop. This detector just records quietly from the microphone and checks the sound on the
// phone itself. It does not use the internet and never takes over the music.
//
// start() begins listening on its own thread. When one of the phrases is heard it calls onHeard()
// once and stops by itself. Call start() again to listen again. stop() frees the microphone, which
// the Google recogniser needs when it listens for the actual command.
package com.rideassistant.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import org.vosk.Model
import org.vosk.Recognizer

class WakeWordDetector(
    private val model: Model,
    private val phrases: List<String>,
    private val onHeard: (phrase: String) -> Unit,
    private val onProblem: (String) -> Unit,
    private val decoys: List<String> = emptyList(),
    /** How sure the engine must be of each word. Lower = hears you more easily, a few more false alarms. */
    private val minConfidence: Double = WakeResult.MIN_CONFIDENCE,
    /** True = the phone's own mic is listening (maybe from a pocket), so pick up as much as possible. */
    private val farAway: () -> Boolean = { false },
    /** Optional: told how loud the mic is (0..1) and the words being picked up, about 5 times a second. */
    private val onActivity: ((level: Float, words: String) -> Unit)? = null,
) {
    @Volatile private var stopRequested = false
    private var thread: Thread? = null

    @Volatile private var running: Thread? = null // the thread that really holds the microphone

    /** Is the microphone loop really running right now? Used to notice a listener that quietly died. */
    fun isRunning(): Boolean = thread?.isAlive == true && !stopRequested

    fun start() {
        if (thread?.isAlive == true) return
        // An earlier thread that was slow to stop must let go of the microphone first.
        running?.let { if (it.isAlive && it !== Thread.currentThread()) it.join(2_000) }
        stopRequested = false
        thread = Thread(::listenLoop, "wake-word").also { running = it; it.start() }
    }

    /** Stops listening and gives the microphone back. */
    fun stop() {
        stopRequested = true
        val worker = thread
        thread = null
        // The loop checks the flag every tenth of a second; wait for the mic to be released,
        // because the Google recogniser fails silently if the microphone is still taken.
        if (worker != null && worker !== Thread.currentThread()) worker.join(2_000)
    }

    @SuppressLint("MissingPermission") // RideService checks the microphone permission before it starts
    private fun listenLoop() {
        val bufferSize = maxOf(
            AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT),
            SAMPLE_RATE, // at least half a second
        )
        val pocket = farAway()
        // CAMCORDER is meant for sound from a distance; VOICE_RECOGNITION for a mic near the mouth
        val source = if (pocket) MediaRecorder.AudioSource.CAMCORDER else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val record = try {
            AudioRecord(
                source,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        } catch (e: Exception) {
            onProblem("Could not open the microphone")
            return
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            onProblem("The microphone is busy")
            return
        }

        val recognizer = Recognizer(model, SAMPLE_RATE.toFloat(), WakeResult.grammarFor(phrases, decoys))
        recognizer.setWords(true) // we need the confidence of each word
        val chunk = ShortArray(SAMPLE_RATE / 10) // one tenth of a second
        var lastFinished = System.currentTimeMillis()

        try {
            record.startRecording()
            while (!stopRequested) {
                val read = record.read(chunk, 0, chunk.size)
                if (read < 0) {
                    onProblem("The microphone stopped")
                    return
                }
                if (read == 0) continue

                // Quiet voice from a pocket or under a helmet: make it louder before the engine hears it.
                var peak = 0
                for (i in 0 until read) peak = maxOf(peak, kotlin.math.abs(chunk[i].toInt()))
                val gain = when {
                    pocket && peak < 1_200 -> 8
                    peak < 2_500 -> 4
                    peak < 8_000 -> 2
                    else -> 1
                }
                if (gain > 1) {
                    for (i in 0 until read) chunk[i] = (chunk[i] * gain).coerceIn(-32768, 32767).toShort()
                }

                // true means "you stopped talking, here is the finished sentence"
                val finished = recognizer.acceptWaveForm(chunk, read)
                var json: String? = null
                if (finished) {
                    json = recognizer.result
                }
                val partial = if (finished) "" else recognizer.partialResult
                reportActivity(peak, WakeResult.partialTextOf(partial))
                if (!finished && (WakeResult.partialHas(partial, phrases) ||
                        System.currentTimeMillis() - lastFinished > MAX_WITHOUT_PAUSE_MS)
                ) {
                    // With music or road noise there may never be a pause, so the sentence would
                    // never be finished. The phrase is already in the half-finished text (or too
                    // long has passed): force the final answer, which also starts fresh.
                    json = recognizer.finalResult
                    lastFinished = System.currentTimeMillis()
                }
                if (finished) lastFinished = System.currentTimeMillis()

                if (json != null) {
                    val heard = WakeResult.heardPhrase(json, phrases, minConfidence)
                    if (heard != null) {
                        stopRequested = true
                        onHeard(heard)
                        return
                    }
                }
            }
        } catch (e: Exception) {
            onProblem("Listening failed: ${e.message}")
        } finally {
            try {
                record.stop()
            } catch (e: IllegalStateException) {
                // Already stopped: nothing to do
            }
            record.release()
            recognizer.close()
        }
    }

    private var lastReport = 0L

    private fun reportActivity(peak: Int, words: String) {
        val report = onActivity ?: return
        val now = System.currentTimeMillis()
        if (now - lastReport < 200) return
        lastReport = now
        report((peak / 6_000f).coerceIn(0f, 1f), words)
    }

    private companion object {
        const val SAMPLE_RATE = 16_000 // what the voice model expects
        const val MAX_WITHOUT_PAUSE_MS = 6_000L
    }
}
