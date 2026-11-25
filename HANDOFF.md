# PottyFi — handoff (2026-11-13)

## What this is
- `:app` — Android client (Navidrome/Subsonic + on-device Groq agent). Working, installed on phone.
- `:desktop` — Compose Desktop client (Windows), full parity with the phone. Working, packaged.
- `:shared` — plain Kotlin JVM (Java 17), used by both: Subsonic client, MusicRepository, library rules (`LibraryUiState`), stores, palettes + ambient, Groq/Last.fm/Pi clients, Agent, ChatSession, MusicTools, `MusicPlayer` interface.

## Build / run
- Dev run: `.\gradlew.bat :desktop:run`
- Packaged app: `.\gradlew.bat :desktop:createDistributable` → `desktop\build\compose\binaries\main\app\PottyFi\PottyFi.exe`
  - The user's Desktop shortcut points at this exe. **Close the app before rebuilding** (Windows locks files). Never kill it without checking — user may be listening.
- Installer: `.\gradlew.bat :desktop:packageMsi`
- Tests: `.\gradlew.bat :desktop:librarySmoke` (40 checks). Do NOT touch `DesktopServices.player`/`musicTools` in it — starts JavaFX and the JVM never exits.
- Phone: `.\gradlew.bat :app:assembleDebug` then `adb install -r app\build\outputs\apk\debug\app-debug.apk`
- Secrets come from `local.properties` (Android via BuildConfig, desktop via generated `GeneratedSecrets`), both set into `shared.Secrets` at startup.
- jpackage uses the Gradle JDK 17 toolchain (`javaHome` in `desktop/build.gradle.kts`); Android Studio's JBR has no jpackage.
- User data: `%APPDATA%\PottyFi` (settings, DPAPI password, theme, history, downloads), cache in `%LOCALAPPDATA%\PottyFi\cache`.

## State right now
- Packaged exe + MSI are from Nov 12 and work.
- Uncommitted-to-package change (compiles, no behaviour change): root UI state moved into `desktop/.../ui/AppState.kt`; `App(state)` in `Main.kt` is now `internal`; `Navigator(start)` takes a start screen. Purpose: allow an offscreen renderer (`ImageComposeScene`) to screenshot screens without a window. The renderer itself is NOT written.
- No git repo. `git init` recommended before more work.

## Remaining work
1. Design pass on **Artists grid** and **Search** (`ui/library/LibraryScreen.kt`, `ui/search/SearchScreen.kt`). Use `ui/theme/Dimens.kt` (`Space`, `Sizes`).
2. Optional: offscreen renderer (`RenderShots.kt` + gradle JavaExec task) using `AppState`; call `exitProcess(0)` at the end.
3. Artist merge splits names with commas ("Tyler, The Creator") — `shared/.../data/LibraryState.kt` `mergedArtists`.
4. `download_music` schema fix is in but unverified with a real download.
5. Server: Discover Weekly frozen since August; GEEKIN in `[Unknown Album]`.
6. Hardware: powered USB hub (root cause of drive dropouts) — deferred by user.

## Working rules (from the user)
- Usage limit is tight: small scoped tasks, few tool calls, no speculative refactors, stop when asked.
- Do not grab mouse/keyboard focus for UI checks while they're at the machine.
- Don't force-stop either app mid-playback.
- Compose gotchas already hit: `weight()` overrides a later `widthIn`; `fillMaxSize()` before `widthIn` defeats the clamp; `pointerInput(Unit)` captures stale values — read state at call time.
