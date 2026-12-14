// Ride Mode: the background service that keeps the assistant alive while you ride.
//
// What happens, step by step:
//   1. Listen for the wake word ("Hey Ride").
//   2. Say "Yes?" and listen for the command (or use the command if it came with the wake word).
//   3. Work out what was asked ("call Amma"), find the person, say "Calling Amma", place the call.
//   4. Go back to step 1.
//
// It runs as a "foreground service": Android shows a notification and lets it keep using the
// microphone even when the screen is off.
package com.rideassistant.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.rideassistant.MainActivity
import com.rideassistant.R
import com.rideassistant.commands.Command
import com.rideassistant.commands.CommandParser
import com.rideassistant.commands.actions.CallAction
import com.rideassistant.contacts.ContactEntry
import com.rideassistant.contacts.ContactLoader
import com.rideassistant.contacts.ContactMatcher
import com.rideassistant.data.QuickContact
import com.rideassistant.data.SampleData
import com.rideassistant.data.SettingsStore
import com.rideassistant.voice.BluetoothMicRouter
import com.rideassistant.voice.Speaker
import com.rideassistant.voice.SpeechListener
import com.rideassistant.voice.WakeWordMatcher

class RideService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private lateinit var audio: AudioManager

    private var speaker: Speaker? = null
    private var listener: SpeechListener? = null
    private var micRouter: BluetoothMicRouter? = null
    private var calls: CallAction? = null

    private var wakeWord = SampleData.WAKE_WORD
    private var wakeMatcher = WakeWordMatcher(SampleData.WAKE_WORD)
    private var contactMatcher = ContactMatcher(emptyList(), emptyList())

    private var running = false

    // What the assistant is waiting for right now (only one of these is true at a time)
    private var awaitingCommand = false     // after "Hey Ride": waiting for "call amma"
    private var awaitingName = false        // after "Who should I call?": waiting for a name
    private var pendingChoice: List<ContactEntry>? = null // after "Which one?": waiting for the pick
    private var missedAnswers = 0

    private val listenRunnable = Runnable { listenNow() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutDown()
        } else {
            startRide()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        cleanUp()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- start / stop

    private fun startRide() {
        if (running) return
        audio = getSystemService(AudioManager::class.java)

        // Android requires the notification within seconds of starting a foreground service.
        try {
            showForegroundNotification()
        } catch (e: Exception) {
            RideState.message = "Allow the microphone permission, then try again"
            shutDown()
            return
        }

        val store = SettingsStore(this)
        wakeWord = store.wakeWord
        wakeMatcher = WakeWordMatcher(wakeWord)
        calls = CallAction(this)
        speaker = Speaker(this)
        micRouter = BluetoothMicRouter(this).also { it.route() }
        listener = SpeechListener(this, ::onHeard, ::onListenError)
        running = true

        if (listener?.isAvailable() != true) {
            RideState.message = "Speech recognition is not available. Install or enable the Google app."
            say("Speech recognition is not available on this phone.") { shutDown() }
            return
        }

        loadContacts(store.quickContacts)

        // Clear anything left over from an earlier session
        RideState.phase = RidePhase.Listening
        RideState.heard = ""
        RideState.message = ""
        say("Ride mode is on. Say $wakeWord.")
    }

    private fun shutDown() {
        cleanUp()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cleanUp() {
        running = false
        awaitingCommand = false
        awaitingName = false
        pendingChoice = null
        main.removeCallbacksAndMessages(null)
        listener?.destroy()
        listener = null
        speaker?.shutdown()
        speaker = null
        micRouter?.release()
        micRouter = null
        RideState.phase = RidePhase.Stopped
        RideState.heard = ""
    }

    // ---------------------------------------------------------------- contacts

    private fun loadContacts(quick: List<QuickContact>) {
        // Placeholder numbers from the sample design are never dialled; those people
        // are found in the phone book by name instead.
        val quickEntries = quick.map {
            ContactEntry(it.name, if (SampleData.isPlaceholder(it.number)) "" else it.number, important = true)
        }
        contactMatcher = ContactMatcher(quickEntries, quickEntries)

        // Reading the phone book can take a moment, so do it away from the main thread.
        Thread {
            val phoneBook = ContactLoader.load(this)
            val resolved = quickEntries.map { entry ->
                if (entry.number.isNotBlank()) {
                    entry
                } else {
                    val match = ContactMatcher(emptyList(), phoneBook).find(entry.name)
                    if (match is ContactMatcher.Result.Found) entry.copy(number = match.contact.number) else entry
                }
            }
            main.post {
                if (running) {
                    contactMatcher = ContactMatcher(resolved, phoneBook + resolved.filter { it.number.isNotBlank() })
                }
            }
        }.start()
    }

    // ---------------------------------------------------------------- listening

    private fun scheduleListen(delayMs: Long) {
        main.removeCallbacks(listenRunnable)
        main.postDelayed(listenRunnable, delayMs)
    }

    private fun listenNow() {
        if (!running) return

        // While a phone call is going on, the mic belongs to the call: check again shortly.
        if (audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_RINGTONE) {
            RideState.message = "On a call. I'll listen again when it ends."
            scheduleListen(2_000)
            return
        }

        try {
            listener?.start()
        } catch (e: Exception) {
            scheduleListen(1_500)
        }
    }

    /** Called when speech recognition understood something. `texts` are its guesses, best first. */
    private fun onHeard(texts: List<String>) {
        if (!running) return
        val best = texts.firstOrNull().orEmpty()
        RideState.heard = best

        // 1) We asked "Which one?" and this is the answer.
        pendingChoice?.let { options ->
            pendingChoice = null
            val pick = ContactMatcher(options, options).find(best)
            if (pick is ContactMatcher.Result.Found) callContact(pick.contact) else say("Okay, cancelled.")
            return
        }

        // 2) We asked "Who should I call?" and this is the name.
        if (awaitingName) {
            awaitingName = false
            doCall(best)
            return
        }

        // 3) We said "Yes?" and this is the command.
        if (awaitingCommand) {
            awaitingCommand = false
            val repeatedWake = texts.firstNotNullOfOrNull { wakeMatcher.find(it) }
            when {
                repeatedWake != null && repeatedWake.rest.isBlank() -> askForCommand()
                repeatedWake != null -> runCommand(repeatedWake.rest)
                else -> runCommand(best)
            }
            return
        }

        // 4) Normal waiting: is the wake word in there? Check every guess.
        for (text in texts) {
            val match = wakeMatcher.find(text) ?: continue
            if (match.rest.isNotBlank()) runCommand(match.rest) else askForCommand()
            return
        }
        scheduleListen(150)
    }

    /** Called when speech recognition failed or heard nothing. */
    private fun onListenError(code: Int) {
        if (!running) return
        when (code) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                RideState.message = "Microphone permission is needed"
                shutDown()
            }

            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> onNothingHeard()

            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                listener?.destroy()
                scheduleListen(1_000)
            }

            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER -> {
                RideState.message = "Speech recognition needs an internet connection"
                scheduleListen(2_500)
            }

            else -> scheduleListen(800)
        }
    }

    private fun onNothingHeard() {
        if (pendingChoice != null) {
            pendingChoice = null
            say("Okay, cancelled.")
            return
        }
        if (awaitingCommand || awaitingName) {
            missedAnswers++
            if (missedAnswers >= 2) {
                awaitingCommand = false
                awaitingName = false
                say("I didn't catch that.")
            } else {
                scheduleListen(150)
            }
            return
        }
        scheduleListen(150)
    }

    // ---------------------------------------------------------------- commands

    private fun askForCommand() {
        awaitingCommand = true
        missedAnswers = 0
        RideState.message = ""
        say("Yes?")
    }

    private fun runCommand(text: String) {
        missedAnswers = 0
        when (val command = CommandParser.parse(text)) {
            is Command.Call -> doCall(command.name)
            Command.Cancel -> say("Okay.")
            is Command.Unknown -> say("Sorry, I didn't get that. Try saying call, and then a name.")
        }
    }

    private fun doCall(spokenName: String) {
        if (spokenName.isBlank()) {
            awaitingName = true
            missedAnswers = 0
            say("Who should I call?")
            return
        }
        when (val result = contactMatcher.find(spokenName)) {
            is ContactMatcher.Result.Found -> callContact(result.contact)
            is ContactMatcher.Result.Ambiguous -> {
                pendingChoice = result.options
                say("Which one? " + result.options.joinToString(" or ") { it.name })
            }
            ContactMatcher.Result.NotFound -> say("I couldn't find $spokenName in your contacts.")
        }
    }

    private fun callContact(contact: ContactEntry) {
        if (contact.number.isBlank()) {
            say("I don't have a number for ${contact.name}. Save ${contact.name} in your phone contacts, or add the number in Customize.")
            return
        }
        // Say it first, place the call when the voice has finished.
        say("Calling ${contact.name}") {
            if (calls?.place(contact.number) == true) {
                RideState.message = "Calling ${contact.name}"
                scheduleListen(5_000)
            } else {
                say("I couldn't place the call. Please allow phone permission for Ride Assistant.")
            }
        }
    }

    // ---------------------------------------------------------------- speaking

    /** Say something, then run `after` (or simply go back to listening). */
    private fun say(text: String, after: (() -> Unit)? = null) {
        if (!running) return
        listener?.cancel()                    // don't listen to ourselves
        main.removeCallbacks(listenRunnable)
        RideState.phase = RidePhase.Speaking
        RideState.message = text

        speaker?.speak(text) {
            if (!running) return@speak
            val waitingForAnswer = awaitingCommand || awaitingName || pendingChoice != null
            RideState.phase = if (waitingForAnswer) RidePhase.AwaitingCommand else RidePhase.Listening
            if (after != null) after() else scheduleListen(200)
        }
    }

    // ---------------------------------------------------------------- notification

    private fun showForegroundNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Ride Mode", NotificationManager.IMPORTANCE_LOW),
        )

        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, RideService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Ride Mode is on")
            .setContentText("Say \"${SettingsStore(this).wakeWord}\" and a command")
            .setContentIntent(openApp)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .build()

        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    }

    companion object {
        private const val ACTION_STOP = "com.rideassistant.action.STOP"
        private const val CHANNEL_ID = "ride_mode"
        private const val NOTIFICATION_ID = 1

        /** Everything Ride Mode needs the user to allow. */
        fun requiredPermissions(): Array<String> = buildList {
            add(Manifest.permission.RECORD_AUDIO)     // hear you
            add(Manifest.permission.CALL_PHONE)       // place the call
            add(Manifest.permission.READ_CONTACTS)    // find "Amma" in your phone book
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(Manifest.permission.BLUETOOTH_CONNECT)
        }.toTypedArray()

        fun hasMicPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, RideService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RideService::class.java))
        }
    }
}
