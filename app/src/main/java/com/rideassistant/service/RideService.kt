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
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.SpeechRecognizer
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.rideassistant.MainActivity
import com.rideassistant.R
import com.rideassistant.commands.Command
import com.rideassistant.commands.MusicControl
import com.rideassistant.commands.actions.MediaAction
import com.rideassistant.commands.CommandParser
import com.rideassistant.commands.actions.CallAction
import com.rideassistant.commands.actions.IncomingCallAction
import com.rideassistant.contacts.CallerLookup
import com.rideassistant.contacts.ContactEntry
import com.rideassistant.contacts.ContactLoader
import com.rideassistant.contacts.ContactMatcher
import com.rideassistant.data.QuickContact
import com.rideassistant.data.SampleData
import com.rideassistant.data.SettingsStore
import com.rideassistant.voice.BluetoothMicRouter
import com.rideassistant.voice.MusicPauser
import com.rideassistant.voice.Speaker
import com.rideassistant.voice.SpeechListener
import com.rideassistant.voice.VoskModelStore
import com.rideassistant.voice.WakeWordDetector
import com.rideassistant.voice.WakeWordMatcher
import org.vosk.Model

class RideService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private lateinit var audio: AudioManager

    private var speaker: Speaker? = null
    private var listener: SpeechListener? = null     // Google speech recognition, only for commands
    private var detector: WakeWordDetector? = null   // offline wake word
    private var micRouter: BluetoothMicRouter? = null
    private var calls: CallAction? = null
    private var incomingCalls: IncomingCallAction? = null
    private var music: MusicPauser? = null
    private var media: MediaAction? = null
    private var voskModel: Model? = null
    private var callDetector: WakeWordDetector? = null  // listens for "answer" / "reject" while ringing
    private var inCallDetector: WakeWordDetector? = null // listens for "Hey Ride, end call" during a call
    private var callActive = false                        // a call is in progress (dialing or talking)
    private var earbudsMic = true
    private var usingEarbudsMic = false                 // is the earbuds mic open for the wake word right now?
    private var musicSeenAt = -MUSIC_QUIET_MS           // when a song was last playing
    private var phoneReceiverRegistered = false
    private var announcedThisRing = false
    private var wakeLock: PowerManager.WakeLock? = null

    private var wakeWord = SampleData.WAKE_WORD
    private var wakeMatcher = WakeWordMatcher(SampleData.WAKE_WORD)
    private var contactMatcher = ContactMatcher(emptyList(), emptyList())

    private var running = false

    // What the assistant is waiting for right now (only one of these is true at a time)
    private var awaitingCommand = false     // after "Yes?": waiting for "call amma"
    private var awaitingName = false        // after "Who should I call?": waiting for a name
    private var awaitingPlace = false       // after "Where to?": waiting for a place
    private var awaitingSong = false        // after "What should I play?": waiting for a song
    private var pendingChoice: List<ContactEntry>? = null // after "Which one?": waiting for the pick
    private var awaitingCallReply = false   // phone is ringing: waiting for "answer" or "reject"
    private var missedAnswers = 0

    private val listenRunnable = Runnable { listenNow() }
    private val wakeRunnable = Runnable { beginWakeListening() }
    private val callReplyTimeout = Runnable {
        stopCallListening()
        beginWakeListening() // waits quietly until the ringing stops, then the music resumes
    }
    private val unknownCallerRunnable = Runnable { announceIncomingCall(null) }

    // Self-repair, every few seconds: if the assistant says it is listening but nothing really is
    // (a listener died, or it got stuck waiting), set it right so it never needs a restart.
    private var lastPhase = RidePhase.Stopped
    private var phaseSince = 0L
    private val healthCheck = object : Runnable {
        override fun run() {
            if (!running) return
            checkHealth()
            main.postDelayed(this, HEALTH_CHECK_MS)
        }
    }

    /** The earbuds mic is used only when no song is playing, because it spoils the music's sound. */
    private fun earbudsMicWanted(): Boolean {
        noteMusic()
        return earbudsMic && android.os.SystemClock.elapsedRealtime() - musicSeenAt >= MUSIC_QUIET_MS
    }

    private fun noteMusic() {
        // While the assistant talks, its own voice counts as "music", so don't look then
        if (audio.isMusicActive && RideState.phase != RidePhase.Speaking) {
            musicSeenAt = android.os.SystemClock.elapsedRealtime()
        }
    }

    private fun checkHealth() {
        val now = android.os.SystemClock.elapsedRealtime()
        val phase = RideState.phase
        if (phase != lastPhase) {
            lastPhase = phase
            phaseSince = now
        }
        val callState = phoneCallState()

        if (callState == TelephonyManager.CALL_STATE_IDLE) {
            // A leftover call listener holds the mic and blocks everything else
            if (inCallDetector != null) {
                callActive = false
                stopInCallListening()
            }
            val quiet = !isWaitingForAnswer() && !awaitingCallReply
            // A song started or stopped: switch between the phone's mic and the earbuds' mic
            if (phase == RidePhase.Listening && quiet && detector != null && earbudsMicWanted() != usingEarbudsMic) {
                detector?.stop()
                beginWakeListening()
                return
            }
            if (phase == RidePhase.Listening && quiet && detector != null && detector?.isRunning() != true) {
                beginWakeListening() // it says "Listening" but nothing was listening
                return
            }
            val stuck = (phase == RidePhase.AwaitingCommand || phase == RidePhase.Speaking) && now - phaseSince > STUCK_MS
            if (stuck && !awaitingCallReply) {
                resetConversation()
                beginWakeListening()
            }
        } else if (callState == TelephonyManager.CALL_STATE_OFFHOOK && inCallDetector == null && !awaitingCallReply) {
            callActive = true
            startInCallListening()
        }
    }

    // Google's recogniser sometimes goes silent: no result and no error. Without this timer the
    // assistant would wait for it forever and nothing would listen any more.
    private val listenWatchdog = Runnable {
        if (running && RideState.phase == RidePhase.AwaitingCommand && isWaitingForAnswer()) {
            listener?.destroy()
            onListenError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        }
    }

    /** Gets told by Android when a call starts ringing, is answered, or ends. */
    private val phoneReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
            @Suppress("DEPRECATION")
            val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
            main.post { onPhoneState(state, number) }
        }
    }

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
        earbudsMic = store.earbudsMic
        wakeMatcher = WakeWordMatcher(wakeWord)
        calls = CallAction(this)
        incomingCalls = IncomingCallAction(this)
        speaker = Speaker(this)
        music = MusicPauser(this)
        media = MediaAction(this)
        micRouter = BluetoothMicRouter(this)
        listener = SpeechListener(this, ::onHeard, ::onListenError)
        running = true
        keepCpuAwake()
        watchIncomingCalls()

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
                    voskModel = model
                    detector = WakeWordDetector(
                        model, listOf(wakeWord), { onWakeFromDetector() }, ::onDetectorProblem,
                        minConfidence = WAKE_MIN_CONFIDENCE,
                        farAway = { !usingEarbudsMic },
                        onActivity = ::showActivity,
                    )
                    main.postDelayed(healthCheck, HEALTH_CHECK_MS)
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
        awaitingPlace = false
        awaitingSong = false
        pendingChoice = null
        awaitingCallReply = false
        main.removeCallbacksAndMessages(null)
        if (phoneReceiverRegistered) {
            unregisterReceiver(phoneReceiver)
            phoneReceiverRegistered = false
        }
        detector?.stop()
        detector = null
        callDetector?.stop()
        callDetector = null
        inCallDetector?.stop()
        inCallDetector = null
        callActive = false
        voskModel = null
        VoskModelStore.release()
        music?.resume()
        music = null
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
        RideState.hearing = ""
        RideState.micLevel = 0f
    }

    /** Stops the phone's CPU from sleeping, so listening carries on with the screen off. */
    private fun keepCpuAwake() {
        val power = getSystemService(PowerManager::class.java)
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RideAssistant:ride").apply {
            acquire(WAKE_LOCK_MAX_MS)
        }
    }

    // ---------------------------------------------------------------- contacts

    private var quickList: List<QuickContact> = emptyList()
    private var matcherLoaded = false

    private fun loadContacts(quick: List<QuickContact>) {
        quickList = quick
        // Placeholder numbers from the sample design are never dialled; those people
        // are found in the phone book by name instead.
        val quickEntries = quick.map {
            ContactEntry(it.name, if (SampleData.isPlaceholder(it.number)) "" else it.number, important = true)
        }
        // First run: quick contacts only until the phone book is read. A refresh keeps the old matcher meanwhile.
        if (!matcherLoaded) contactMatcher = ContactMatcher(quickEntries, quickEntries)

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
                    matcherLoaded = true
                }
            }
        }.start()
    }

    // ---------------------------------------------------------------- waiting for the wake word

    /** Back to the quiet state: only the offline detector is listening. */
    /**
     * Is a call going on? Asks the phone itself. (The audio mode stays "in call" for a moment after
     * hanging up, which made the in-call listener restart by itself and block the microphone.)
     */
    private fun phoneCallState(): Int =
        try {
            @Suppress("DEPRECATION")
            getSystemService(TelephonyManager::class.java).callState
        } catch (e: SecurityException) {
            when (audio.mode) {
                AudioManager.MODE_IN_CALL -> TelephonyManager.CALL_STATE_OFFHOOK
                AudioManager.MODE_RINGTONE -> TelephonyManager.CALL_STATE_RINGING
                else -> TelephonyManager.CALL_STATE_IDLE
            }
        }

    private fun beginWakeListening() {
        if (!running) return
        main.removeCallbacks(wakeRunnable)
        main.removeCallbacks(listenWatchdog)
        listener?.cancel()
        val callState = phoneCallState()

        // While a phone call is going on, the mic belongs to the call: check again shortly.
        if (callState != TelephonyManager.CALL_STATE_IDLE) {
            RideState.phase = RidePhase.Listening
            if (callState == TelephonyManager.CALL_STATE_OFFHOOK && inCallDetector == null) {
                // We missed the "call started" news (e.g. Ride Mode was switched on during the call)
                callActive = true
                startInCallListening()
            } else if (inCallDetector == null) {
                RideState.message = "On a call. I'll listen again when it ends."
            }
            main.postDelayed(wakeRunnable, 2_000)
            return
        }

        // No call: nothing else may be holding the microphone
        callActive = false
        stopInCallListening()

        // Earbuds mic on: keep it open for the whole ride so "Hey Ride" is heard from a pocket.
        // Off: earbuds go back to normal stereo music and the phone's own mic listens.
        // A song playing keeps the good stereo sound (the phone's mic listens); no song = earbuds mic.
        usingEarbudsMic = earbudsMicWanted()
        if (usingEarbudsMic) micRouter?.route() else micRouter?.release()

        // Nothing is happening any more: let the music carry on by itself.
        music?.resume()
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
        if (phoneCallState() != TelephonyManager.CALL_STATE_IDLE) return // the mic belongs to the call
        stopInCallListening()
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
        awaitingPlace = false
        awaitingSong = false
        pendingChoice = null
        missedAnswers = 0
    }

    private fun isWaitingForAnswer() = awaitingCommand || awaitingName || awaitingPlace || awaitingSong || pendingChoice != null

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

        // Google's recogniser needs the microphone to itself
        detector?.stop()
        if (phoneCallState() == TelephonyManager.CALL_STATE_IDLE) stopInCallListening()
        micRouter?.route() // the earbuds' mic, if it is not open already
        RideState.phase = RidePhase.AwaitingCommand
        try {
            listener?.start()
            main.removeCallbacks(listenWatchdog)
            main.postDelayed(listenWatchdog, LISTEN_WATCHDOG_MS)
        } catch (e: Exception) {
            scheduleListen(1_500)
        }
    }

    /** Called when speech recognition understood something. `texts` are its guesses, best first. */
    private fun onHeard(texts: List<String>) {
        if (!running) return
        main.removeCallbacks(listenWatchdog)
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

        // 2b) We asked "Where to?" / "What should I play?" and this is the answer.
        if (awaitingPlace) {
            awaitingPlace = false
            doNavigate(best)
            return
        }
        if (awaitingSong) {
            awaitingSong = false
            runCommand("play $best")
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
        main.removeCallbacks(listenWatchdog)
        when (code) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                RideState.message = "Microphone permission is needed"
                shutDown()
            }

            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> onNothingHeard()

            SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT, 10, 11 -> {
                // Usually the microphone was not free yet: try again with a fresh recogniser
                listener?.destroy()
                giveUpAfterTwoMisses("I didn't catch that.")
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
            scheduleListen(500)
        }
    }

    // ---------------------------------------------------------------- commands

    private fun askForCommand() {
        awaitingCommand = true
        missedAnswers = 0
        RideState.message = ""
        RideState.heard = ""
        // Pick up contacts you added or changed since the ride started (runs in the background).
        loadContacts(quickList)
        say("Yes?")
    }

    private fun runCommand(text: String) {
        missedAnswers = 0
        when (val command = CommandParser.parse(text)) {
            is Command.Call -> doCall(command.name)
            is Command.Navigate -> doNavigate(command.place)
            is Command.Music -> doMusic(command.control)
            is Command.Play -> doPlay(command)
            Command.Cancel -> say("Okay.")
            is Command.Unknown -> say("Sorry, I didn't get that. You can say call, navigate, play, pause or next.")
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

    // ---------------------------------------------------------------- navigate and music

    private fun doNavigate(place: String) {
        if (place.isBlank()) {
            awaitingPlace = true
            missedAnswers = 0
            say("Where to?")
            return
        }
        say("Navigating to $place") {
            music?.resume() // Maps will talk by itself; let the music carry on quietly
            if (media?.navigate(place) == true) {
                RideState.message = "Navigating to $place"
            } else {
                say("I couldn't open Google Maps.")
                return@say
            }
            main.postDelayed(wakeRunnable, 2_500)
        }
    }

    /** Pause / play / next / previous / volume. */
    private fun doMusic(control: MusicControl) {
        val words = when (control) {
            MusicControl.Pause -> "Pausing."
            MusicControl.Resume -> "Playing."
            MusicControl.Next -> "Next song."
            MusicControl.Previous -> "Previous song."
            MusicControl.VolumeUp -> "Volume up."
            MusicControl.VolumeDown -> "Volume down."
            MusicControl.VolumeMax -> "Full volume."
            MusicControl.Mute -> "Muted."
            MusicControl.Unmute -> "Unmuted."
        }
        say(words) {
            // Give the music back first (it restarts by itself), then press the button
            // so the button has the last word: a pause must stay paused.
            music?.resume()
            main.postDelayed({
                media?.control(control)
                if (control == MusicControl.Next || control == MusicControl.Previous) {
                    main.postDelayed({ media?.pressKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY) }, 500)
                }
            }, MUSIC_SETTLE_MS)
            main.postDelayed(wakeRunnable, MUSIC_SETTLE_MS + 900)
        }
    }

    private fun doPlay(command: Command.Play) {
        val app = media?.chooseApp(command.app)
        if (app == null) {
            val named = command.app?.label ?: "a music app"
            say("I couldn't find $named on this phone.")
            return
        }
        val what = if (command.query.isBlank()) "music" else command.query
        say("Playing $what on ${app.label}") {
            music?.resume() // the app must be free to start playing
            if (media?.play(command.query, app) == true) {
                RideState.message = "Playing $what on ${app.label}"
            } else {
                say("I couldn't open ${app.label}.")
                return@say
            }
            main.postDelayed(wakeRunnable, 3_000)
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

    // ---------------------------------------------------------------- incoming calls

    /** Starts listening to the phone's ringing / answered / hung-up announcements. */
    private fun watchIncomingCalls() {
        val allowed = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        if (!allowed) return
        ContextCompat.registerReceiver(
            this, phoneReceiver, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED,
        )
        phoneReceiverRegistered = true
    }

    private fun onPhoneState(state: String, number: String?) {
        if (!running) return
        if (state == TelephonyManager.EXTRA_STATE_RINGING) {
            if (announcedThisRing) return
            if (!number.isNullOrBlank()) {
                announceIncomingCall(number)
            } else {
                // Android sends the ringing news twice: first without the number, then with it.
                // If the number never comes (hidden caller), announce without a name.
                main.removeCallbacks(unknownCallerRunnable)
                main.postDelayed(unknownCallerRunnable, UNKNOWN_CALLER_WAIT_MS)
            }
        } else {
            // The call was answered (by hand or by voice) or ended
            announcedThisRing = false
            main.removeCallbacks(unknownCallerRunnable)
            if (awaitingCallReply) {
                stopCallListening()
                main.removeCallbacks(wakeRunnable)
                main.postDelayed(wakeRunnable, 800)
            }
            if (state == TelephonyManager.EXTRA_STATE_OFFHOOK) {
                // Dialing, or talking (answered by hand or by voice): now "Hey Ride, end call" can hang up
                callActive = true
                startInCallListening()
            } else {
                // The call is over: back to normal listening
                callActive = false
                stopInCallListening()
                if (earbudsMic) micRouter?.forceRoute() // Android resets the audio route after a call
                main.removeCallbacks(wakeRunnable)
                main.postDelayed(wakeRunnable, 1_000)
            }
        }
    }

    // ---------------------------------------------------------------- hanging up during a call

    /**
     * While a call is going on (ringing at the other end, or talking), listen for the full phrase
     * "Hey Ride, end call". Only the full phrase counts, so normal talking cannot cut the call.
     * Some phones do not let apps hear the microphone during a call; then this simply hears nothing.
     */
    private fun startInCallListening() {
        val model = voskModel ?: return
        if (!running) return
        stopInCallListening()
        detector?.stop()
        listener?.cancel()
        callDetector?.let { stopCallListening() }
        main.removeCallbacks(wakeRunnable)
        main.removeCallbacks(listenRunnable)
        RideState.phase = RidePhase.Listening
        RideState.message = "On a call. Say \"$wakeWord, end call\" to hang up."
        inCallDetector = WakeWordDetector(
            model = model,
            phrases = endCallPhrases(),
            onHeard = { main.post { onEndCallPhrase() } },
            onProblem = { main.post { retryInCallListening() } },
            decoys = listOf(wakeWord, "call", "hang", "end", "cut", "up", "the", "my", "to", "what", "hello"),
            onActivity = ::showActivity,
        ).also { it.start() }
    }

    private fun retryInCallListening() {
        if (!running || !callActive) return
        main.postDelayed({ if (running && callActive) startInCallListening() }, 4_000)
    }

    private fun stopInCallListening() {
        inCallDetector?.stop()
        inCallDetector = null
    }

    private fun endCallPhrases() = listOf("end call", "hang up", "cut the call", "cut call", "disconnect")
        .map { "$wakeWord $it" }

    private fun onEndCallPhrase() {
        if (!running || !callActive) return
        stopInCallListening()
        if (incomingCalls?.reject() == true) {
            RideState.message = "Call ended"
            say("Call ended.")
        } else {
            RideState.message = "I couldn't end the call. Allow answering calls for Ride Assistant."
            startInCallListening()
        }
    }

    /** What the microphone is hearing: shown on the Ride screen so you can see it works. */
    private fun showActivity(level: Float, words: String) {
        RideState.micLevel = level
        RideState.hearing = words.replace("[unk]", "").replace("unk", "").trim()
    }

    private fun announceIncomingCall(number: String?) {
        if (!running || announcedThisRing) return
        announcedThisRing = true
        main.removeCallbacks(unknownCallerRunnable)
        main.removeCallbacks(listenRunnable)
        main.removeCallbacks(wakeRunnable)
        stopCallListening()
        resetConversation()

        // Looking the name up reads the contacts, so do it away from the main thread.
        lastNumber = number.orEmpty()
        Thread {
            val name = number?.let { CallerLookup.nameFor(this, it) }
            main.post { speakIncomingCall(name, hasNumber = number != null) }
        }.start()
    }

    private var lastNumber = ""

    /** "+91 98765 43210" -> "9 8 7 6 5 4 3 2 1 0" (country code left out) so it is read clearly. */
    private fun spokenDigits(number: String): String {
        val digits = number.filter { it.isDigit() }
        val local = if (digits.length > 10) digits.takeLast(10) else digits
        return local.toList().joinToString(" ")
    }

    private fun speakIncomingCall(name: String?, hasNumber: Boolean) {
        if (!running || !announcedThisRing) return // the caller already gave up
        val who = when {
            name != null -> "Incoming call from $name."
            // Not saved: read the number out digit by digit.
            hasNumber -> "Incoming call from ${spokenDigits(lastNumber)}."
            else -> "Incoming call from an unknown number."
        }
        say("$who Say answer or reject.", urgent = true) { startCallListening() }
    }

    /** After the announcement: wait (offline) for "answer" or "reject". */
    private fun startCallListening() {
        val model = voskModel
        if (model == null || !announcedThisRing) {
            beginWakeListening()
            return
        }
        awaitingCallReply = true
        RideState.phase = RidePhase.AwaitingCommand
        RideState.message = "Say answer or reject"
        callDetector = WakeWordDetector(
            model = model,
            phrases = CALL_WORDS,
            onHeard = { word -> main.post { onCallWord(word) } },
            onProblem = { main.post { stopCallListening(); beginWakeListening() } },
            decoys = CALL_DECOYS,
            onActivity = ::showActivity,
        ).also { it.start() }
        main.removeCallbacks(callReplyTimeout)
        main.postDelayed(callReplyTimeout, CALL_REPLY_WAIT_MS)
    }

    private fun stopCallListening() {
        awaitingCallReply = false
        main.removeCallbacks(callReplyTimeout)
        callDetector?.stop()
        callDetector = null
    }

    private fun onCallWord(word: String) {
        if (!running || !awaitingCallReply) return
        stopCallListening()
        if (word in ANSWER_WORDS) {
            if (incomingCalls?.answer() == true) {
                RideState.message = "Call answered"
                main.removeCallbacks(wakeRunnable)
                main.postDelayed(wakeRunnable, 1_500) // then it waits quietly until the call is over
            } else {
                say("I couldn't answer. Please allow answering calls for Ride Assistant.")
            }
        } else {
            if (incomingCalls?.reject() == true) say("Call rejected.") else say("I couldn't reject the call.")
        }
    }

    // ---------------------------------------------------------------- speaking

    /** Say something, then run `after` (or simply carry on: listen for the answer, or wait for the wake word). */
    private fun say(text: String, urgent: Boolean = false, after: (() -> Unit)? = null) {
        if (!running) return
        noteMusic()
        music?.pause()                        // music goes low while we talk and listen
        detector?.stop()                      // the mic is only for listening to you...
        listener?.cancel()                    // ...not for hearing ourselves
        main.removeCallbacks(listenWatchdog)
        main.removeCallbacks(listenRunnable)
        main.removeCallbacks(wakeRunnable)
        RideState.phase = RidePhase.Speaking
        RideState.message = text

        speaker?.speak(text, urgent) {
            if (!running) return@speak
            when {
                after != null -> after()
                // a moment for the music to really stop before the microphone opens
                isWaitingForAnswer() -> scheduleListen(350)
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
        private const val MUSIC_SETTLE_MS = 800L // lets the music app react to getting the sound back
        private const val LISTEN_WATCHDOG_MS = 12_000L // longer than Google's own listening time
        private const val WAKE_LOCK_MAX_MS = 10 * 60 * 60 * 1000L // 10 hours is longer than any ride
        private const val CALL_REPLY_WAIT_MS = 25_000L
        private const val HEALTH_CHECK_MS = 2_000L
        private const val MUSIC_QUIET_MS = 5_000L // no song for this long before the earbuds mic opens
        private const val STUCK_MS = 45_000L
        private const val WAKE_MIN_CONFIDENCE = 0.5 // a little easier than for answer/reject, which act on the phone
        private const val UNKNOWN_CALLER_WAIT_MS = 500L // how long to wait for the number before announcing without it

        // Words that answer or reject a ringing call
        private val CALL_WORDS = listOf("answer", "accept", "reject", "decline", "cut", "hang up", "end call")
        private val ANSWER_WORDS = setOf("answer", "accept")

        // Ordinary words the engine may pick instead (tested: without these, "ride" was heard as "reject")
        private val CALL_DECOYS = listOf(
            "ride", "right", "bike", "rid", "red", "my", "i", "like", "to", "hello",
            "call", "what", "is", "the", "how", "are", "you", "but", "cat", "hat", "front", "and", "end", "hang",
        )

        /** Everything Ride Mode needs the user to allow. */
        fun requiredPermissions(): Array<String> = buildList {
            add(Manifest.permission.RECORD_AUDIO)     // hear you
            add(Manifest.permission.CALL_PHONE)       // place the call
            add(Manifest.permission.READ_CONTACTS)    // find "Amma" in your phone book
            add(Manifest.permission.READ_PHONE_STATE) // know the phone is ringing
            add(Manifest.permission.READ_CALL_LOG)    // know who is calling
            add(Manifest.permission.ANSWER_PHONE_CALLS) // answer / reject by voice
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
