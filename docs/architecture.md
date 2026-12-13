# How Ride Assistant works

## The flow in one line
Earbuds mic -> wake word -> speech to text -> command parser -> action -> spoken reply.

```
Earbuds mic
   |
   v
voice/WakeWordDetector      hears "Hey Ride"
   |  (beep, lower the music)
   v
voice/SpeechListener        "call Amma" -> text
   |
   v
commands/CommandParser      text -> which action?
   |
   +--> commands/actions/CallAction      uses contacts/ContactMatcher
   +--> commands/actions/NavigateAction
   +--> commands/actions/MusicAction
   +--> ...
   |
   v
voice/Speaker               "Calling Amma"
```

## Who does what
- **ui/**: screens only. No business logic. Each screen has its own folder (`connect`, `customize`, `ride`). Shared pieces (glass card, orb, buttons) live in `components`; colors and glass style live in `theme`.
- **service/RideService**: a foreground service that owns the voice pipeline while Ride Mode is on, so it keeps working with the screen off.
- **voice/**: everything about sound: wake word, speech recognition, text to speech.
- **commands/**: understands what you asked and runs it. One file per action, so adding a new command means adding one file.
- **contacts/**: reads the phone contacts once when Ride Mode starts, keeps them in memory, and matches spoken names (with nicknames like "Amma" and "Mom") quickly.
- **bluetooth/**: watches whether earbuds are connected and tells the UI and the service.
- **data/**: saves the wake word, quick contacts and settings on the phone.

## Design rules
1. Everything runs on the phone. No server.
2. Each folder has one job; each file starts with a comment saying what it does.
3. The UI never talks to hardware directly. It asks the service, bluetooth or data layers.

## Build order
1. Theme and the 3 screens with sample data, matching `ui-reference.webp`.
2. Earbuds check and saved settings and contacts.
3. Ride service, wake word, and calling.
4. Navigate, music and the remaining tiles.
