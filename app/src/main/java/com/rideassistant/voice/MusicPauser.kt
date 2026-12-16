// Turns the music (Spotify, YouTube Music, any player) down while the assistant talks and listens,
// and lets it come back to normal volume afterwards.
//
// How: Android has one "audio focus" at a time. When we ask for it for a short moment and allow
// "ducking", players lower their volume. When we give it back they go back to normal.
package com.rideassistant.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

class MusicPauser(context: Context) {

    private val audio = context.getSystemService(AudioManager::class.java)
    private var holding = false

    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        .setOnAudioFocusChangeListener { } // required by Android; we don't need to react
        .build()

    /** Lower the music. Safe to call many times in a row. */
    fun pause() {
        if (holding) return
        holding = audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    /** Back to normal volume. */
    fun resume() {
        if (!holding) return
        audio.abandonAudioFocusRequest(request)
        holding = false
    }
}
