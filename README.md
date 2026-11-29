# Video Transcript

Paste a video link, get the transcript, and copy it together with a text of your choice placed in front of it.

The app runs entirely on your device. There is no server and no account: it downloads the captions of the video directly from YouTube.

Status: Android first. Portable desktop builds (Windows, Linux, macOS) are planned.

## Features

- Paste a link, or use the Share button of the YouTube app and pick Video Transcript: the transcript starts by itself.
- Copy button that puts the prefix and the transcript on the clipboard in one go.
- Saved prefixes: create as many as you like, for example one instruction per tool or prompt you paste into.
- One default prefix that is selected every time. A selector next to the Copy button lets you use another prefix for a single copy, or none.
- "Open in" button: sends the prefix and the transcript to an installed AI app (Claude, ChatGPT, Gemini, Perplexity) or to any other app through the system share menu. The last app you pick is remembered. Very long transcripts cannot be handed over this way; use Copy for those.
- Minimal dark interface.

## Install (Android)

1. Open the [Releases](../../releases) page and download `video-transcript.apk` from the "Latest build" release. It is rebuilt automatically on every change.
2. Open the file on your phone and allow installing from your browser or file manager when asked.

Every build is signed with the same key, so a newer APK installs over the old one and keeps your prefixes.

## How it works

The app asks YouTube's player API for the list of caption tracks of the video, picks the original-language track (manual captions first, otherwise the auto-generated ones), downloads it, and joins the lines into readable text.

## Limitations

- Only videos that have captions (manual or auto-generated) work. Videos without any captions cannot be transcribed.
- YouTube does not document this API and changes it from time to time, so the app can stop working until it is updated.
- Age-restricted, private and members-only videos are usually not reachable.
- Only YouTube links are supported for now.

## Build from source

Requirements: JDK 17 and the Android SDK (platform 35).

```
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`.

The release key in `app/app.keystore` (password `android`) is published on purpose, so that every build is signed identically. It is meant for sideloaded builds, not for publishing to an app store. If you fork the project for distribution, generate your own key.

## Project layout

```
app/src/main/java/app/videotranscript/
  TranscriptFetcher.kt   caption download and parsing
  PrefixStore.kt         saved prefixes (local storage)
  AppViewModel.kt        app state
  Screens.kt             Compose screens
  Theme.kt               colors and typography
  MainActivity.kt        entry point and share handling
```
