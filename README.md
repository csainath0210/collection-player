# Collection Player

An Android app that plays the audio of reels in your saved collections as a playlist, with background playback, a queue, shuffle and repeat.

This is an experiment in re-imagining the listening experience for Instagram's music creator community. It is purely educational: not for sale or any form of monetary gain.
> **Unofficial.** This project is not affiliated with, endorsed by or connected to Meta or Instagram.
>
> **Use at your own risk.** Using it breaks Instagram's Terms of Use, and your account could be flagged, restricted or banned.

## What it does

- Lists your saved collections and plays their reels as audio
- Keeps playing with the screen off, with notification, lock screen and headset controls
- Swipe to skip, play next, add to queue and reorder

It depends on undocumented web requests, so it can stop working whenever Instagram changes them.

## Privacy

- You log in on Instagram's own page. The app never sees or stores your password.
- There is no backend and no analytics. The app only talks to Instagram and its media servers.
- Audio is streamed, never downloaded or exported.

## Build

You need the Android SDK and JDK 17 or newer (Android Studio includes both). Runs on Android 8.0 and up.

```
./gradlew installDebug
```
