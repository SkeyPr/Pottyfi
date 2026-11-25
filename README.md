# PottyFi

A self-hosted music setup: a Raspberry Pi running [Navidrome](https://www.navidrome.org/) as the server, with an Android app and a Windows desktop app as clients. Both clients include an AI assistant that can search the library, build playlists, queue songs and pull new tracks onto the server.

## What's in here

| Module | What it is |
|---|---|
| `app/` | Android client (Jetpack Compose, media3) |
| `desktop/` | Windows client (Compose Multiplatform, JavaFX audio) |
| `shared/` | Plain Kotlin used by both: Subsonic client, library logic, themes, the assistant and its tools |

Both apps run the same `shared` code, so a fix to search, artist merging or the assistant lands on both.

## Features

- **Library**: playlists, albums and artists, with collaborations merged ("Drake, 21 Savage" counts as Drake), single-track releases kept out of Albums, and everything sorted by what you played last
- **Search** that tolerates how people actually type ("3005 by Childish Gambino")
- **Assistant**: a Groq-backed agent that drives the library and player through tools
- **Auto radio**: when the queue runs low, it keeps going with similar songs you already own
- **Themes**: 20 palettes, plus Ambient mode, which colours the app from the cover that's playing
- **Offline**: pin tracks or whole albums to play with the server off
- **Works at home and away**: tries the LAN address first, then Tailscale
- **Desktop extras**: custom title bar, full-screen player, queue panel, media keys, interface zoom (Ctrl +/−)

## Setup

### Requirements

- A Navidrome server
- JDK 17 (Gradle downloads one if needed)
- Android SDK, for the Android app

### Secrets

Create `local.properties` in the project root. It's gitignored, so keys never get committed.

```properties
sdk.dir=C:\\path\\to\\Android\\Sdk

GROQ_API_KEY=your_groq_key
LASTFM_API_KEY=your_lastfm_key
POTTYFI_API_TOKEN=token_for_the_pi_api
```

The assistant needs `GROQ_API_KEY`, and radio needs `LASTFM_API_KEY`. `POTTYFI_API_TOKEN` is for the companion API on the Pi (downloads, drive status). Both apps read these at build time.

Server address, username and password go in each app's **Settings** screen. On desktop, the password is encrypted with Windows DPAPI before it's saved.

## Build and run

```bash
# Desktop, run from source
./gradlew :desktop:run

# Desktop, standalone app folder (no install needed)
./gradlew :desktop:createDistributable
# -> desktop/build/compose/binaries/main/app/PottyFi/PottyFi.exe

# Desktop, Windows installer
./gradlew :desktop:packageMsi

# Android
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Tests

```bash
./gradlew :desktop:librarySmoke
```

This covers the parts that fail silently when they break: artwork cache keys, play history and downloads surviving a restart, the library rules, and ambient palette extraction.

## Desktop shortcuts

| Keys | Action |
|---|---|
| Space | Play / pause |
| Ctrl + ← / → | Previous / next |
| Ctrl + / Ctrl − / Ctrl 0 | Zoom in / out / reset |
| Media keys | Work as expected |
