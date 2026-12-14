# Ride Assistant

A hands-free voice assistant for riders. Put your Bluetooth earbuds in, say your wake word ("Hey Ride"), and call, navigate or play music without touching your phone.

> Status: the three screens work, earbuds are detected, and Ride Mode listens for the wake word and can call a contact by voice ("Hey Ride, call Amma"). Navigate, music and the other tiles come next.

## What it does
- Checks that your earbuds or headphones are connected.
- Listens for a custom wake word while you ride (Ride Mode).
- Understands commands such as "call Amma", "navigate to home", "play music".
- Works on the phone itself. No backend server is needed, so it is fast, private and works without signal.

## The three screens
The design lives in `docs/ui-reference.webp` and the app follows it.

| Screen | Purpose |
|---|---|
| Check Earbuds | Confirms Bluetooth, earbuds and mic are ready |
| Customize | Set the wake word and quick contacts |
| Ride Mode | Glowing voice orb and quick actions (Navigate, Call, Music, Weather, Ride Info, Quick Note) |

## Tech
- Kotlin and Jetpack Compose (Android)
- Foreground service to keep listening in the background
- On-device wake word and speech recognition

## Project layout
| Folder | Its one job |
|---|---|
| `ui/` | Everything you see on screen |
| `service/` | Keeps Ride Mode running in the background |
| `voice/` | Hears the wake word, turns speech into text, speaks replies |
| `commands/` | Turns text into an action (call, navigate, music...) |
| `contacts/` | Finds the right contact, e.g. "Amma" |
| `bluetooth/` | Detects earbuds and their mic |
| `data/` | Saves settings and quick contacts |

See `docs/architecture.md` for how the pieces talk to each other.

## Docs
- `docs/ui-reference.webp`: the target UI design
- `docs/web-prototype.html`: an early browser demo of the flow (open in Chrome)
- `docs/architecture.md`: how the app works

## Offline wake word

The wake word ("Hey Ride") is detected on the phone with [Vosk](https://alphacephei.com/vosk/), so it needs no internet and does not interrupt music. The voice model (about 54 MB) is not stored in git. Before building, run:

```powershell
.\scripts\get-voice-model.ps1
```

Commands after the wake word ("call Amma") still use Google speech recognition, so they need the internet.
