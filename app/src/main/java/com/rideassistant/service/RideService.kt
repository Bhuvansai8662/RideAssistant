// Ride Mode: the background service that keeps the assistant alive while you ride.
//
// What happens, step by step:
//   1. WAIT   - the offline detector listens for the wake word ("Hey Ride"). It does not use the
//               internet and does not touch your music. (You can also tap the orb instead.)
//   2. ASK    - the assistant says "Yes?" and Google speech recognition listens for the command.
//   3. ACT    - work out what was asked ("call Amma"), find the person, say "Calling Amma", call.
//   4. Go back to step 1.
//
// It runs as a "foreground service": Android shows a notification and lets it keep using the
// microphone even when the app is minimised or the screen is off.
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
import android.os.PowerManager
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
import com.rideassistant.voice.VoskModelStore
import com.rideassistant.voice.WakeWordDetector
import com.rideassistant.voice.WakeWordMatcher

class RideService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private lateinit var audio: AudioManager

    private var speaker: Speaker? = null
    private var listener: SpeechListener? = null     // Google speech recognition, only for commands
    private var detector: WakeWordDetector? = null   // offline wake word
    private var micRouter: BluetoothMicRouter? = null
    private var calls: CallAction? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var wakeWord = SampleData.WAKE_WORD
    private var wakeMatcher = WakeWordMatcher(SampleData.WAKE_WORD)
    private var contactMatcher = ContactMatcher(emptyList(), emptyList())

    private var running = false

    // What the assistant is waiting for right now (only one of these is true at a time)
    private var awaitingCommand = false     // after "Yes?": waiting for "call amma"
    private var awaitingName = false        // after "Who should I call?": waiting for a name
    private var pendingChoice: List<ContactEntry>? = null // after "Which one?": waiting for the pick
    private var missedAnswers = 0

    private val listenRunnable = Runnable { listenNow() }
    private val wakeRunnable = Runnable { beginWakeListening() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> shutDown()
            ACTION_TALK -> if (running) talkNow() else stopSelf()
            else -> startRide()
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
        micRouter = BluetoothMicRouter(this)
        listener = SpeechListener(this, ::onHeard, ::onListenError)
        running = true
        keepCpuAwake()

        if (listener?.isAvailable() != true) {
            RideState.message = "Speech recognition is not available. Install or enable the Google app."
            say("Speech recognition is not available on this phone.") { shutDown() }
            return
        }

        loadContacts(store.quickContacts)

        // Clear anything left over from an earlier session
        RideState.phase = RidePhase.Listening
        RideState.heard = ""
        RideState.message = "Getting ready..."
        loadVoiceModel()
    }

    /** Opens the offline voice model on a background thread (the first time it also copies it). */
    private fun loadVoiceModel() {
        Thread {
            try {
                val model = VoskModelStore.load(this)
                main.post {
                    if (!running) return@post
                    detector = WakeWordDetector(model, wakeWord, ::onWakeFromDetector, ::onDetectorProblem)
                    RideState.message = ""
                    say("Ride mode is on. Say $wakeWord.")
                }
            } catch (e: Throwable) {
                main.post {
                    RideState.message = "Voice model problem: ${e.message}"
                    shutDown()
                }
            }
        }.start()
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
        detector?.stop()
        detector = null
        VoskModelStore.release()
        listener?.destroy()
        listener = null
        speaker?.shutdown()
        speaker = null
        micRouter?.release()
        micRouter = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        RideState.phase = RidePhase.Stopped
        RideState.heard = ""
    }

    /** Stops the phone's CPU from sleeping, so listening carries on with the screen off. */
    private fun keepCpuAwake() {
        val power = getSystemService(PowerManager::class.java)
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RideAssistant:ride").apply {
            acquire(WAKE_LOCK_MAX_MS)
        }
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

    // ---------------------------------------------------------------- waiting for the wake word

    /** Back to the quiet state: only the offline detector is listening. */
    private fun beginWakeListening() {
        if (!running) return
        main.removeCallbacks(wakeRunnable)
        listener?.cancel()
        micRouter?.release() // earbuds back to normal music mode

        // While a phone call is going on, the mic belongs to the call: check again shortly.
        if (audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_RINGTONE) {
            RideState.phase = RidePhase.Listening
            RideState.message = "On a call. I'll listen again when it ends."
            main.postDelayed(wakeRunnable, 2_000)
            return
        }

        if (RideState.message.startsWith("On a call")) RideState.message = ""
        RideState.phase = RidePhase.Listening
        detector?.start()
    }

    /** The detector heard the wake word. It calls this from its own thread. */
    private fun onWakeFromDetector() {
        main.post {
            if (!running) return@post
            detector?.stop()
            resetConversation()
            askForCommand()
        }
    }

    private fun onDetectorProblem(problem: String) {
        main.post {
            if (!running) return@post
            RideState.message = "$problem. Trying again..."
            main.removeCallbacks(wakeRunnable)
            main.postDelayed(wakeRunnable, 3_000)
        }
    }

    /** The orb was tapped: act as if the wake word had been said. */
    private fun talkNow() {
        if (RideState.phase == RidePhase.Speaking) return
        detector?.stop()
        main.removeCallbacks(listenRunnable)
        main.removeCallbacks(wakeRunnable)
        listener?.cancel()
        resetConversation()
        askForCommand()
    }

    private fun resetConversation() {
        awaitingCommand = false
        awaitingName = false
        pendingChoice = null
        missedAnswers = 0
    }

    private fun isWaitingForAnswer() = awaitingCommand || awaitingName || pendingChoice != null

    // ---------------------------------------------------------------- listening for the command

    private fun scheduleListen(delayMs: Long) {
        main.removeCallbacks(listenRunnable)
        main.postDelayed(listenRunnable, delayMs)
    }

    private fun listenNow() {
        if (!running) return
        if (!isWaitingForAnswer()) {
            beginWakeListening()
            return
        }

        micRouter?.route() // use the earbuds' mic just for this short moment
        RideState.phase = RidePhase.AwaitingCommand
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

        // 3) We said "Yes?" and this is the command. They may even repeat the wake word first.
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

        beginWakeListening()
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
                giveUpAfterTwoMisses("I can't reach the internet. I need it to understand commands.")
            }

            else -> {
                RideState.message = "Speech recognition problem (code $code)"
                giveUpAfterTwoMisses("Sorry, speech recognition isn't working right now.")
            }
        }
    }

    private fun onNothingHeard() {
        if (pendingChoice != null) {
            pendingChoice = null
            say("Okay, cancelled.")
            return
        }
        giveUpAfterTwoMisses("I didn't catch that.")
    }

    /** Try listening once more; after the second miss, say `message` and go back to waiting. */
    private fun giveUpAfterTwoMisses(message: String) {
        if (!isWaitingForAnswer()) {
            beginWakeListening()
            return
        }
        missedAnswers++
        if (missedAnswers >= 2) {
            resetConversation()
            say(message)
        } else {
            scheduleListen(300)
        }
    }

    // ---------------------------------------------------------------- commands

    private fun askForCommand() {
        awaitingCommand = true
        missedAnswers = 0
        RideState.message = ""
        RideState.heard = ""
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
                // Give the phone a few seconds to start the call; the wake listener
                // then waits by itself until the call is over.
                main.postDelayed(wakeRunnable, 5_000)
            } else {
                say("I couldn't place the call. Please allow phone permission for Ride Assistant.")
            }
        }
    }

    // ---------------------------------------------------------------- speaking

    /** Say something, then run `after` (or simply carry on: listen for the answer, or wait for the wake word). */
    private fun say(text: String, after: (() -> Unit)? = null) {
        if (!running) return
        detector?.stop()                      // the mic is only for listening to you...
        listener?.cancel()                    // ...not for hearing ourselves
        main.removeCallbacks(listenRunnable)
        main.removeCallbacks(wakeRunnable)
        RideState.phase = RidePhase.Speaking
        RideState.message = text

        speaker?.speak(text) {
            if (!running) return@speak
            when {
                after != null -> after()
                isWaitingForAnswer() -> scheduleListen(150)
                else -> beginWakeListening()
            }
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
        val talk = PendingIntent.getService(
            this, 2, Intent(this, RideService::class.java).setAction(ACTION_TALK),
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
            .addAction(0, "Talk", talk)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .build()

        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    }

    companion object {
        private const val ACTION_STOP = "com.rideassistant.action.STOP"
        private const val ACTION_TALK = "com.rideassistant.action.TALK"
        private const val CHANNEL_ID = "ride_mode"
        private const val NOTIFICATION_ID = 1
        private const val WAKE_LOCK_MAX_MS = 10 * 60 * 60 * 1000L // 10 hours is longer than any ride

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

        /** Same as saying the wake word: the assistant answers "Yes?" and listens. */
        fun talk(context: Context) {
            context.startService(Intent(context, RideService::class.java).setAction(ACTION_TALK))
        }
    }
}
