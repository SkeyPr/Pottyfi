# PottyFi — Android App Build Spec

> Paste this whole file as the opening prompt of a fresh Claude Code session,
> with this directory (`C:\Users\acer\Desktop\PottyFi-App`) as the working
> directory. It contains everything needed to build the app from scratch.

---

## 1. What we're building

**PottyFi** — a personal Android music client for a self-hosted Navidrome server,
with an AI agent layer that can control the library and playback via **text chat**
(no voice in this iteration).

Two halves fused into one app:

1. **A real Subsonic music player** — browse, search, queue, background playback,
   lock-screen controls, offline caching.
2. **An AI agent** — a text chat box where natural-language commands ("add the
   new ASAP Rocky to Beatz", "play something chill", "what's on the server")
   are executed by an LLM tool-calling loop running **on-device**.

The AI layer is the reason the app exists. A Subsonic client (DSub2000) already
plays this library fine — nothing else can *drive* it conversationally.

---

## 2. Target & dev environment

| | |
|---|---|
| Phone | Nothing Phone 2, Android 14/15 |
| IDE | Android Studio (already installed on the Windows dev machine) |
| SDK | Android SDK + platform-tools already on PATH |
| Distribution | Sideloaded personal app — **not** Play Store, no signing/store concerns |
| Package id | `com.pottyfi.app` (suggested) |

App icon: the user will supply it. Don't generate one.

---

## 3. Architecture

```
┌──────────────────────────────────────────────┐
│  PottyFi (Kotlin + Jetpack Compose)          │
│                                              │
│  [Player UI]        [AI Chat (text)]         │
│        │                   │                 │
│  ┌─────▼───────────────────▼──────┐          │
│  │  Repository + agent loop       │          │
│  └──┬────────────┬────────────┬───┘          │
│     │            │            │              │
│  Media3/     Subsonic      Groq (OpenAI-     │
│  ExoPlayer   client        compatible SDK)   │
└─────┼────────────┼────────────┼──────────────┘
      │            │            │
      └───────►  Navidrome    Groq cloud
                 (Pi :4533)   openai/gpt-oss-120b
                      │
                 pottyfi-api  ← NEW (build step 6)
                 (Pi :8000)     spotDL downloads,
                                server status
```

**Key decision: the agent loop runs on the phone, not the Pi.** Groq returns
tool calls → the app executes them locally against the Subsonic API / player /
Pi API → results are fed back into the loop. This same pattern is already
proven in two existing Python apps (a Telegram bot and a PC voice assistant)
for this exact server.

Most tools hit **Subsonic directly**. Only privileged server-side actions
(spotDL downloads, disk usage, cron logs) need the small new Pi HTTP service,
because a phone obviously can't run spotDL.

---

## 4. The Navidrome server

| | |
|---|---|
| Software | Navidrome v0.54.5 on a Raspberry Pi 3B+ (1GB RAM, 16GB SD) |
| LAN address | `192.168.1.35:4533` |
| Tailscale address | `100.125.230.122:4533` |
| mDNS | `pottyfi.local:4533` (unreliable when the Pi is under load) |
| Subsonic API base | `http://<host>:4533/rest/` |
| Library size | ~983 songs, 17 folders |
| Credentials | Entered by the user in the app's settings screen — **never hardcode** |

**Tailscale is installed on the phone.** Implement automatic failover: try the
LAN address first with a short timeout, fall back to the Tailscale address.
This makes the app work at home and away with no user action.

### Subsonic auth (token scheme)

Every request needs these query params:

```
u = <username>
s = <random salt, ~10 lowercase alphanumeric chars>
t = md5(password + salt)          // hex digest
v = 1.16.1
c = pottyfi
f = json
```

Responses are wrapped: `{"subsonic-response": {"status": "ok"|"failed", ...}}`.
Always check `status`; on `failed`, surface `error.code` / `error.message`.

### Endpoints needed

| Endpoint | Purpose |
|---|---|
| `ping` | Connection test in settings |
| `search3` | `query`, `songCount`, `albumCount`, `artistCount` |
| `getPlaylists` | All playlists |
| `getPlaylist` | `id` → entries |
| `createPlaylist` | `name`, `songId[]` |
| `updatePlaylist` | `playlistId`, `songIdToAdd[]`, `songIndexToRemove[]` |
| `deletePlaylist` | `id` |
| `getAlbumList2` | `type=newest\|recent\|frequent\|alphabeticalByName` |
| `getAlbum` / `getArtists` / `getArtist` | Browse hierarchy |
| `stream` | `id`, optional `maxBitRate`, `format` — server-side transcoding |
| `getCoverArt` | `id`, `size` |
| `getScanStatus` / `startScan` | Library rescan after downloads |
| `scrobble` | Optional, play counts |

### Existing playlists (as of writing)

`Beatz`, `Chillaska`, `Cloud 9`, `Daily Mix 1`–`Daily Mix 6`, `Discover Weekly`,
`Feels`, `Friday eve`, `Get Turnt`, `Indie bhindi`, `Pimp and Pump`,
`Unforgettable & More`, `$ex Appeal (feat. Too $hort) Radio`

⚠️ **Never hardcode these.** They change — a cron job recreates the Daily Mix
playlists nightly from Spotify's own titles. Always call `getPlaylists` at
runtime. See gotcha #1 below.

---

## 5. Groq (the AI layer)

| | |
|---|---|
| Base URL | `https://api.groq.com/openai/v1` |
| Model | `openai/gpt-oss-120b` |
| API shape | **OpenAI-compatible** chat completions — standard `tools` param, `tool_calls` response |
| Free tier | 1,000 requests/day, 30 RPM, 8K TPM |
| Key | From `console.groq.com` — user already has one |
| Fallback model | `llama-3.3-70b-versatile` (same limits) if gpt-oss-120b misbehaves |

Any OpenAI-compatible Kotlin HTTP client works — this is just Retrofit/Ktor
against the chat completions endpoint. No Google/Gemini SDK anywhere.

### Agent loop

Standard tool-calling loop, capped at ~8 rounds:

1. Send `messages` + `tools` to Groq
2. If the response has `tool_calls` → execute each locally → append results as
   `{"role": "tool", "tool_call_id": ..., "content": ...}` → loop
3. If no `tool_calls` → that's the final text, show it in chat

Keep a rolling conversation history (~20 messages), **plain text only** — do not
persist `tool_calls`/`tool` messages across turns or the next request will have
dangling tool-call references.

---

## 6. Last.fm (radio / "songs like X")

| | |
|---|---|
| Endpoint | `http://ws.audioscrobbler.com/2.0/` |
| Method | `track.getsimilar` with `artist`, `track`, `api_key`, `format=json`, `limit` |
| Key | User already has one from `last.fm/api/account/create` |

Used for the `play_radio` tool: seed song → similar tracks → play the ones
already in the library immediately, queue up downloads for the rest.

(Spotify's own recommendations/radio API is **not** an option — it was closed to
new API clients in Nov 2024.)

---

## 7. Tech stack

| Concern | Choice |
|---|---|
| Language / UI | Kotlin + Jetpack Compose |
| Playback | **Media3** (`androidx.media3` — ExoPlayer + `MediaSessionService`) |
| Audio cache | `androidx.media3.datasource.cache.SimpleCache` (LRU) |
| HTTP | Retrofit or Ktor (pick one, be consistent) |
| Local metadata cache | Room |
| Credentials storage | `EncryptedSharedPreferences` |
| DI | Hilt, or manual — this is a small app, don't over-engineer |

---

## 8. Features

### Connection / settings
- Server host + port, username, password, "Test connection" button (`ping`)
- Automatic LAN → Tailscale failover
- Max streaming bitrate: separate settings for WiFi vs mobile data (Navidrome
  transcodes server-side via `stream?maxBitRate=`)

### Browse & play
- Playlists → track list
- Albums (newest / recently played / alphabetical), Artists
- Search (songs, albums, artists)
- Now Playing screen with artwork, scrubber, queue view
- Shuffle, repeat, skip, previous

### Playback infrastructure (the hard part — see build order)
- `MediaSessionService` + foreground service so playback survives backgrounding
- Notification + lock-screen transport controls
- Audio focus handling (pause on call/other app, resume after)
- Pause on headphone disconnect (`ACTION_AUDIO_BECOMING_NOISY`)
- Android 13+ `POST_NOTIFICATIONS` runtime permission

### Caching (model these on DSub2000's behavior)
- Configurable max cache size (e.g. 1/5/10 GB / unlimited) with LRU eviction
- **Pin** a playlist/album/song for permanent offline (separate from LRU cache)
- Preload next N tracks while playing
- "Clear cache" action

### AI chat
- Simple chat screen: message list + text input (no voice)
- Streams/shows tool activity so the user can see what it's doing
  (e.g. "🔧 search_library(query='Denzel Curry')")
- Errors surface in-chat rather than crashing

---

## 9. AI tool definitions

Expose these to Groq. Signatures adapted from the working Python
implementations for this same server.

**Library (Subsonic, direct):**
```
search_library(query: string, limit?: int)
    → JSON list of {id, title, artist, album}
list_playlists()
    → JSON list of {id, name, songCount}
get_playlist(name: string)
    → {playlist, songs: [{index, id, title, artist}]}
create_playlist(name: string, song_ids?: string[])
add_to_playlist(playlist: string, song_ids: string[])
remove_from_playlist(playlist: string, indexes: int[])
trigger_scan()
```

**Playback (local player):**
```
play_songs(song_ids: string[])      // replace queue, start playing
queue_songs(song_ids: string[])     // append to current queue
player_control(action: "pause"|"resume"|"next"|"previous"|"stop")
```

**Radio (Last.fm + Subsonic):**
```
play_radio(seed_artist: string, seed_title: string, playlist?: string)
```

**Server-side (Pi API — build step 6):**
```
download_music(query: string, subfolder?: string)   // spotDL, async job
get_jobs(limit?: int)
server_status()
```

### System prompt (draft — refine during build)

```
You are PottyFi, an assistant controlling a personal Navidrome music server
from an Android app.

Facts:
- The library has ~980 songs. Search is PLAIN TEXT ONLY over titles/artists/
  albums — there is no mood, genre, or language metadata.
- For mood/vibe requests ("something chill", "emotional Hindi songs"), use your
  own knowledge to name specific real songs/artists that fit, then call
  search_library for each candidate and play what actually exists. Try several
  candidates if the first few miss.
- Playlist names change over time. ALWAYS call list_playlists to get exact
  names — never assume one from memory.
- Song ids are opaque strings from search results. NEVER invent them.

Rules:
- If you say you are doing something, you MUST actually call the tool that does
  it, in the same turn. Never claim an action you did not perform via a tool
  call. Describe only what you actually did, never what you intend to do next.
- If a song isn't in the library, use download_music, then trigger_scan, then
  search for it again before trying to play it.
- Keep replies short — this is a phone chat, not a report.
```

---

## 10. Hard-won gotchas (from building two prior clients for this server)

These are real bugs already hit and fixed elsewhere. Bake them in from the start.

1. **Playlist names contain spaces and change over time.** They're `Daily Mix 1`
   (not `DailyMix1`), `Pimp and Pump` (not `PimpAndPump`), `Friday eve` (not
   `Friday_eve`). A nightly cron recreates them from Spotify titles. Hardcoding
   them caused real failures. Always `getPlaylists` at runtime, and match
   case-insensitively with an exact-match-first, then substring fallback; error
   with the candidate list if ambiguous.

2. **The model will claim it did something without calling the tool.** Observed
   repeatedly: it replies "Downloading and playing X" having called nothing.
   The system prompt rule above is mandatory, and the UI should show actual tool
   calls so a lie is visible.

3. **spotDL prints `Skipping "Artist - Title" (file already exists)`** when the
   song is already downloaded. That means **success** (the song is available),
   not failure. Parse both `Downloaded "..."` and `Skipping ... (file already
   exists)` as "we have it now."

4. **After a download, the song isn't searchable immediately.** Call `startScan`,
   wait a few seconds, then search. Don't assume instant availability.

5. **Subsonic `search3` returns songs/albums/artists as separate keys** in
   `searchResult3` — not a flat list. Missing keys mean zero results, not an error.

6. **The Pi is slow and sometimes saturated.** A cron job at 05:00 IST daily wipes
   and re-downloads 6 playlists, which can take 2+ hours and pins the CPU. During
   that window Navidrome responds slowly and mDNS resolution can fail. Use
   generous HTTP timeouts and fail gracefully rather than hanging.

7. **Model IDs and free tiers move fast.** Gemini was abandoned for this project
   because its free tier was 20 requests/day and the model was deprecated
   mid-build. If Groq changes, the OpenAI-compatible shape means only the base
   URL + model string need to change.

---

## 11. Secrets handling

Do **not** hardcode keys in source. Put them in `local.properties` (gitignored)
and expose via `BuildConfig`:

```properties
# local.properties
GROQ_API_KEY=gsk_...
LASTFM_API_KEY=...
```

```kotlin
// build.gradle.kts
buildConfigField("String", "GROQ_API_KEY", "\"${properties["GROQ_API_KEY"]}\"")
```

Navidrome credentials are **not** build-time — the user types them into the
settings screen and they're stored in `EncryptedSharedPreferences`.

---

## 12. Build order

Effort is heavily skewed toward playback infrastructure (~60%), then UI (~25%),
then the AI layer (~15%). Build in this order so the risky part is proven early.

1. **Skeleton + connection** — project setup, Subsonic client with token auth,
   settings screen, working `ping`. *Checkpoint: "Connected ✓" in settings.*
2. **Playback core** ← *riskiest, do it early.* Media3 + `MediaSessionService` +
   notification + audio focus. *Checkpoint: one song plays in the background with
   working lock-screen controls.*
3. **Browse UI** — playlists, albums, search feeding the player.
   *Checkpoint: tap a playlist, tap a song, it plays.*
4. **Caching** — SimpleCache with size limit, pin-for-offline, preload, bitrate
   settings. *Checkpoint: airplane mode still plays a pinned playlist.*
5. **AI chat** — chat screen + Groq tool loop + all library/playback tools.
   *Checkpoint: "add Denzel Curry Ultimate to Chillaska" actually works.*
6. **`pottyfi-api` on the Pi** — small FastAPI service (systemd, port 8000, token
   auth) wrapping spotDL downloads, job status, and server status; wire up the
   remaining three tools. *Checkpoint: "download the new ASAP Rocky" works from
   the phone.*

Steps 1–5 are pure app work. Step 6 is the only new server-side component.

### Notes for step 6

The Pi already has, and the new API should reuse:
- spotDL at `/home/pottyfi/spotdl-env/bin/spotdl` (Deno installed for YouTube
  challenge handling)
- Music library at `/opt/navidrome/music/`, downloads default to a `Downloads/`
  subfolder
- Output pattern: `--output "/opt/navidrome/music/<subfolder>/{artist} - {title}.{output-ext}"`
- Sanitize `subfolder` — no `..`, no absolute paths
- An existing Telegram bot at `/home/pottyfi/pottyfi-bot/` whose
  `Subsonic` class and background-job runner can be lifted directly
