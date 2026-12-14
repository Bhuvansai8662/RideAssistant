// Music buttons, volume, Google Maps and "play <song>" - the things you can ask for by voice.
//
// Pause / play / next / previous press the phone's media keys, which every music app
// (Spotify, YouTube Music, ...) listens to, so no permission is needed.
// Opening Maps or a music app from a pocket needs "Display over other apps" - Android blocks
// background apps from opening screens otherwise.
package com.rideassistant.commands.actions

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import android.media.AudioManager
import com.rideassistant.commands.MusicApp
import com.rideassistant.commands.MusicControl

class MediaAction(private val context: Context) {

    private val audio = context.getSystemService(AudioManager::class.java)

    /** Presses a media button (play, pause, next...) for whichever music app is active. */
    fun pressKey(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    /** Pause, resume, next, previous. Volume is handled by [changeVolume]. */
    fun control(control: MusicControl) {
        when (control) {
            MusicControl.Pause -> pressKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            MusicControl.Resume -> pressKey(KeyEvent.KEYCODE_MEDIA_PLAY)
            MusicControl.Next -> pressKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            MusicControl.Previous -> pressKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            else -> changeVolume(control)
        }
    }

    /** Volume of the music (and of the assistant's voice). Shows the volume bar on screen. */
    fun changeVolume(control: MusicControl) {
        val flags = AudioManager.FLAG_SHOW_UI
        val stream = AudioManager.STREAM_MUSIC
        when (control) {
            MusicControl.VolumeUp -> repeat(2) { audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, flags) }
            MusicControl.VolumeDown -> repeat(2) { audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, flags) }
            MusicControl.VolumeMax -> audio.setStreamVolume(stream, audio.getStreamMaxVolume(stream), flags)
            MusicControl.Mute -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, flags)
            MusicControl.Unmute -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, flags)
            else -> Unit
        }
    }

    /** Starts turn-by-turn directions in Google Maps (two-wheeler mode). Returns false if it could not open. */
    fun navigate(place: String): Boolean {
        val encoded = Uri.encode(place)
        // 1) Google Maps navigation, motorcycle / two-wheeler mode
        if (start(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded&mode=l")).setPackage(MAPS))) return true
        // 2) Any maps app that understands the same address
        if (start(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded")))) return true
        // 3) Show the place on any map
        return start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")))
    }

    /** The app that will be used: the one you named if it is installed, otherwise the first installed one. */
    fun chooseApp(requested: MusicApp?): MusicApp? {
        if (requested != null) return requested.takeIf { isInstalled(it) }
        return MusicApp.entries.firstOrNull { isInstalled(it) }
    }

    /** Asks the music app to search for and play `query`. An empty query just starts the app's own suggestions. */
    fun play(query: String, app: MusicApp): Boolean {
        val search = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .setPackage(app.packageName)
            .putExtra(SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
        if (start(search)) return true

        // The app did not accept a search: at least open its search page / the app itself.
        val page = when (app) {
            MusicApp.Spotify -> Uri.parse("spotify:search:${Uri.encode(query)}")
            MusicApp.YouTubeMusic -> Uri.parse("https://music.youtube.com/search?q=${Uri.encode(query)}")
            else -> null
        }
        if (page != null && start(Intent(Intent.ACTION_VIEW, page).setPackage(app.packageName))) return true
        val launch = context.packageManager.getLaunchIntentForPackage(app.packageName) ?: return false
        return start(launch)
    }

    private fun isInstalled(app: MusicApp): Boolean =
        try {
            context.packageManager.getPackageInfo(app.packageName, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }

    private fun start(intent: Intent): Boolean =
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: Exception) {
            false
        }

    private companion object {
        const val MAPS = "com.google.android.apps.maps"
    }
}
