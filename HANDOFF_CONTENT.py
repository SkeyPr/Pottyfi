"""
Builds PottyFi_Handoff.pdf - a complete context transfer document.

Everything a fresh session needs to continue work on PottyFi without re-deriving
the architecture, the credentials layout, or the fifteen hard-won gotchas.
"""

# Each section: (heading_level, text) where level 1=H1, 2=H2, 3=H3, 0=body,
# 9=code block, 8=bullet, 7=table (list of rows)
SECTIONS = [
(1, "PottyFi — Full Context Handoff"),
(0, "<b>Generated 2026-08-25.</b> This document is a complete state transfer for the PottyFi project. "
    "Read it end to end before touching anything. It contains the architecture, every access path, the "
    "current state of what works and what is broken, a catalogue of non-obvious failure modes that cost "
    "real debugging time, and the exact next tasks with acceptance criteria."),
(0, "<b>How to use this:</b> paste this document (or its text) as the opening context of a new session. "
    "The assistant should then be able to pick up at 'NEXT TASKS' without re-investigating anything."),

(1, "1. What PottyFi Is"),
(0, "A personal Android music client for a self-hosted Navidrome server, plus an AI agent layer that "
    "controls the library and playback through natural-language text chat. The AI layer is the reason the "
    "project exists: a plain Subsonic client (DSub2000) already plays this library fine, but nothing else "
    "can <i>drive</i> it conversationally."),
(0, "Two halves in one app: (a) a real Subsonic music player with background playback, lock-screen "
    "controls and offline caching; (b) an on-device LLM tool-calling loop that executes commands against "
    "the library, the player, and the server."),

(1, "2. Architecture"),
(2, "2.1 Components"),
(7, [
    ["Component", "Where", "Purpose"],
    ["PottyFi Android app", "C:\\Users\\acer\\Desktop\\PottyFi-App", "Kotlin + Jetpack Compose client"],
    ["Navidrome v0.54.5", "Pi, port 4533", "Subsonic API + music library"],
    ["pottyfi-api", "Pi, port 8000", "FastAPI: spotDL downloads, jobs, scripts, host status"],
    ["bgutil PO-token server", "Pi, port 4416", "Node server issuing YouTube proof-of-origin tokens"],
    ["pottyfi-bot", "Pi, systemd service", "Pre-existing Telegram bot (NOT built by us; source of ND creds)"],
    ["Groq API", "api.groq.com", "LLM inference for the AI agent"],
    ["Last.fm API", "ws.audioscrobbler.com", "Similar-track lookups for radio/discovery"],
]),
(2, "2.2 Hardware / OS"),
(8, "Raspberry Pi 3B+, 905 MB RAM, 904 MB swap, 15 GB SD card (~6.2 GB free as of handoff)."),
(8, "Debian 13 (trixie), kernel 6.18.x, aarch64. Python 3.13.5. Node v20.19.2. ffmpeg 7.1.4."),
(8, "Runs warm (~68 C) but power is clean: 'vcgencmd get_throttled' returns 0x0 (no undervoltage)."),
(8, "It is a SMALL machine. Downloads must be serialised. Never run dailymix and daylist concurrently."),

(1, "3. Access & Credentials"),
(2, "3.1 Reaching the Pi"),
(7, [
    ["Method", "Address", "Notes"],
    ["Tailscale IP", "100.125.230.122", "PREFERRED. Works from anywhere."],
    ["Tailscale MagicDNS", "pottyfi.tail34feb6.ts.net", "Also works anywhere; stable name."],
    ["LAN IP", "192.168.1.35", "Only on the home network. Pi is on DHCP - not pinned."],
    ["mDNS", "pottyfi.local", "UNRELIABLE. Fails off-LAN and intermittently on-LAN. Avoid."],
]),
(9, "ssh pottyfi@100.125.230.122        # key auth, already configured, no password\n"
    "ssh pottyfi@pottyfi.tail34feb6.ts.net"),
(0, "<b>Tailnet members:</b> pottyfi (Pi) 100.125.230.122 | nothing-phone-2 100.87.36.19 | "
    "desktop-78frglg (the Windows laptop) 100.76.20.63. Account: spaceiwant@gmail.com. "
    "No exit node is configured and RouteAll is false - keep it that way."),
(2, "3.2 Where secrets live (DO NOT hardcode; read from these paths)"),
(7, [
    ["Secret", "Location", "Consumed by"],
    ["GROQ_API_KEY", "PottyFi-App\\local.properties", "App via BuildConfig"],
    ["LASTFM_API_KEY", "PottyFi-App\\local.properties", "App via BuildConfig"],
    ["POTTYFI_API_TOKEN", "PottyFi-App\\local.properties AND Pi /home/pottyfi/pottyfi-api/.env", "Both sides; must match"],
    ["ND_USER / ND_PASS", "Pi /home/pottyfi/pottyfi-bot/.env", "pottyfi-api via 2nd EnvironmentFile"],
    ["Navidrome user/pass", "Android EncryptedSharedPreferences", "Typed by user in app Settings"],
]),
(9, "# Read the API token on the Pi without printing secrets to chat:\n"
    "T=$(grep POTTYFI_API_TOKEN ~/pottyfi-api/.env | cut -d= -f2)\n"
    "curl -s -H \"Authorization: Bearer $T\" http://127.0.0.1:8000/status"),
(0, "<b>Note:</b> pottyfi-api deliberately reuses the Telegram bot's .env for Navidrome credentials via a "
    "second systemd EnvironmentFile, so the password exists in exactly one place on the box."),
(2, "3.3 Android device"),
(8, "Nothing Phone 2 (model AIN065, codename Pong), Android 15/16. adb serial 25a6b891."),
(8, "USB debugging over cable. If 'adb devices' is empty, the cable is charge-only or USB mode is not set to data."),
(8, "Wireless debugging over Tailscale is possible (phone pings in ~8 ms) but requires pairing each time."),
(9, "cd C:\\Users\\acer\\Desktop\\PottyFi-App\n"
    ".\\gradlew installDebug          # builds + installs\n"
    "adb shell am force-stop com.pottyfi.app.debug\n"
    "adb shell am start -n com.pottyfi.app.debug/com.pottyfi.app.MainActivity\n"
    "adb exec-out screencap -p > shot.png"),

(1, "4. Key Files"),
(2, "4.1 On the Pi"),
(7, [
    ["Path", "What it is"],
    ["/home/pottyfi/dailymix.sh", "Rebuilds Daily Mix 1-6. Cron 05:00 daily."],
    ["/home/pottyfi/daylist.sh", "Rebuilds the Weekly Mix. Cron 06:00 Mondays."],
    ["/home/pottyfi/ensure-pot-server.sh", "Starts the PO-token server if not listening. Called by both scripts + API."],
    ["/home/pottyfi/pottyfi-api/main.py", "The FastAPI service. Backups: main.py.bak..bak4"],
    ["/home/pottyfi/pottyfi-api/.env", "POTTYFI_API_TOKEN, SPOTDL, MUSIC_DIR, JOBS_FILE, DENO_DIR, ND_URL"],
    ["/home/pottyfi/pottyfi-api/jobs.json", "Job registry (persisted, last 40 jobs)"],
    ["/home/pottyfi/bgutil-pot/server/build/main.js", "PO-token provider server (node)"],
    ["/home/pottyfi/.config/spotdl/deno", "Deno binary spotDL bundles; used to solve JS challenges"],
    ["/home/pottyfi/spotdl-env/bin/spotdl", "spotDL 4.5.2 in its own venv (yt-dlp 2026.07.04)"],
    ["/home/pottyfi/.cache/pottyfi-staging/", "Download staging. MUST stay outside the music dir."],
    ["/opt/navidrome/music/", "The library. Navidrome imports every .m3u here as a playlist."],
    ["/home/pottyfi/dailymix.log, daylist.log", "Script logs (appended by cron and by the API)"],
]),
(2, "4.2 App source map (package com.pottyfi.app)"),
(7, [
    ["File", "Responsibility"],
    ["data/subsonic/SubsonicClient.kt", "Auth, host resolution (LAN vs Tailscale), all Subsonic calls"],
    ["data/subsonic/SubsonicModels.kt", "Serializable response models"],
    ["data/MusicRepository.kt", "App-level API over Subsonic; builds MediaItems"],
    ["data/groq/GroqClient.kt", "Groq chat completions, model fallback, rate-limit handling"],
    ["data/groq/GroqModels.kt", "OpenAI-shaped request/response types"],
    ["data/lastfm/LastFmClient.kt", "track.getsimilar"],
    ["data/pi/PottyFiApiClient.kt", "Typed client for pottyfi-api"],
    ["data/settings/*.kt", "SettingsStore (encrypted), LibraryCacheStore, PlaybackStateStore, PinnedStore, ChatHistoryStore"],
    ["ai/Agent.kt", "Tool-calling loop + SYSTEM_PROMPT"],
    ["ai/MusicTools.kt", "All tool definitions and their implementations"],
    ["playback/PlaybackService.kt", "Media3 MediaSessionService, cache chain"],
    ["playback/PlayerConnection.kt", "MediaController wrapper, queue persistence, preload"],
    ["playback/MediaCache.kt, OfflineManager.kt", "LRU cache + pinned offline store"],
    ["core/ServiceLocator.kt", "Manual DI (no Hilt)"],
    ["core/ResilientDns.kt", "System DNS with DNS-over-HTTPS fallback"],
    ["core/NetworkMonitor.kt", "Invalidates host + emits networkChanges on connectivity change"],
    ["ui/library/, ui/detail/, ui/search/, ui/chat/, ui/player/, ui/playlist/", "Compose screens"],
]),

(1, "5. Current State"),
(2, "5.1 Working and verified"),
(8, "<b>Playback:</b> background playback, lock-screen controls, audio focus, headphone-unplug pause. Verified."),
(8, "<b>Offline:</b> LRU cache + pinned playlists. Airplane-mode playback of a pinned playlist confirmed by the user."),
(8, "<b>Queue persistence:</b> survives force-stop, restores paused at the right track and position."),
(8, "<b>Browse/search/playlist editing:</b> add/remove songs, create/delete playlists, from song rows, "
    "search results, mini-player and Now Playing."),
(8, "<b>AI agent:</b> 17 tools. Verified end to end (added a song to a playlist; server-side count changed 72->73)."),
(8, "<b>Individual song downloads:</b> FIXED and verified three times (Daft Punk, Nipsey Hussle, Fred again..). "
    "Each produced an mp3 + .lrc in ~3-7 min."),
(8, "<b>Host failover:</b> LAN probed with 2.5 s budget, Tailscale with 10 s, first success wins. "
    "Log line confirms: 'Probe failed for 192.168.1.35 ... Timed out waiting for 2500 ms' then 'Using 100.125.230.122'."),
(8, "<b>App cold start:</b> ~1.0-1.8 s, painting the cached library immediately."),
(2, "5.2 BROKEN - the one active blocker"),
(0, "<b>Daily Mix 1-6 and the Weekly Mix cannot populate.</b> This is NOT the yt-dlp problem (that is fixed). "
    "It is a separate failure in spotDL's Spotify metadata layer:"),
(9, "BaseClientError: Could not get general hashes\n"
    "  (spotapi/client.py:248 in get_sha256_hash)"),
(0, "spotDL scrapes Spotify's web player to resolve playlist contents. That scraping is now failing or hanging "
    "(observed: worked once at 08:45, failed minutes later, then hung >5 minutes). Individual song downloads "
    "use a different path and still work. Every Daily Mix and the Weekly Mix is a Spotify <i>playlist URL</i>, "
    "so all seven are blocked."),
(0, "<b>The official-API fix is blocked on Spotify Premium.</b> spotDL supports --client-id/--client-secret "
    "against Spotify's Web API, but the developer dashboard now greys out the 'Web API' capability with "
    "'Upgrade to Spotify Premium to access the Web API'. The user created an app (name 'Pottyfi', redirect "
    "https://localhost:8080) but could only tick Web Playback SDK / iOS / Android, none of which spotDL uses."),
(0, "<b>Decision pending from the user:</b> do they have Premium? If yes, enable Web API and wire the "
    "credentials into spotDL. If no, abandon Spotify-sourced mixes and let the Last.fm discovery playlists "
    "(Task 1) replace them - which better serves the actual goal anyway."),
(2, "5.3 Current playlist state (as of handoff)"),
(7, [
    ["Playlist", "Songs", "Note"],
    ["$ex Appeal (feat. Too $hort) Radio", "18", "healthy"],
    ["Beatz", "25", "user removed some deliberately"],
    ["Chillaska", "72", "user removed some deliberately"],
    ["Cloud 9", "18", "healthy"],
    ["Daily Mix 1/2/3/5/6", "0", "emptied by failed downloads"],
    ["Daily Mix 4", "3", "partial"],
    ["Weekly Mix (was Discover Weekly)", "0", "renamed; m3u not yet written"],
    ["Feels", "13", "healthy"],
    ["Friday eve", "69", "healthy"],
    ["Get Turnt", "95", "healthy"],
    ["Indie bhindi", "20", "healthy"],
    ["Kanye Mix", "3", "healthy"],
    ["Pimp and Pump", "39", "healthy"],
]),
(0, "The phantom '{list-name}' playlist is GONE. Playlist art is missing only for the 0-song playlists, "
    "which is correct behaviour (no songs = no cover art to build a mosaic from)."),

(1, "6. Gotchas — read this before debugging anything"),
(0, "Every item here cost real time to find. Do not re-derive them."),
(3, "6.1 YouTube requires a proof-of-origin (PO) token"),
(0, "Symptom: every download fails with 'AudioProviderError: YT-DLP download error' / 'HTTP Error 403: Forbidden', "
    "including control videos. yt-dlp and spotDL are already on their newest versions - updating does NOT help."),
(0, "Cause: yt-dlp's default player client (android_vr) never requests a PO token, and YouTube now rejects it. "
    "Clients that do request one (web, web_music) were previously returning no formats."),
(0, "Fix, already applied: run the bgutil PO-token server on :4416 AND pass the web_music client. "
    "Six clients were tested; web_music is the only one that both requests a token and returns real audio "
    "(plain 'web' offers only a 44 kbps muxed stream)."),
(9, "--yt-dlp-args \"--extractor-args youtube:player_client=web_music\""),
(3, "6.2 spotDL does not expand {list-name} in --m3u"),
(0, "It writes a file named literally '{list-name}.m3u'. Navidrome imports every .m3u as a playlist, so you get "
    "a playlist called '{list-name}'. Always build the .m3u by hand. Both scripts now do."),
(3, "6.3 Navidrome imports ANY .m3u under the music directory"),
(0, "Therefore staging directories must NEVER live under /opt/navidrome/music. A staging folder there caused "
    "half-downloaded, untagged files to appear in the library as '[Unknown Album] / [Unknown Artist]'. "
    "Staging now lives at /home/pottyfi/.cache/pottyfi-staging/."),
(3, "6.4 Never cache Subsonic URLs — cache IDs"),
(0, "Cover-art and stream URLs embed (a) the server host and (b) a single-use auth salt. A cached URL breaks the "
    "moment the app reaches the server by a different address. This is exactly why playlist art vanished away "
    "from home: the cache held http://192.168.1.35:4533/... while the app was on Tailscale."),
(0, "Rule: persist cover-art IDs, build URLs at render time from the currently resolved host. Same reason the "
    "media cache keys on the song id (MediaItem.setCustomCacheKey) and Coil uses a custom Keyer."),
(3, "6.5 systemd KillMode kills your children"),
(0, "pottyfi-api.service uses the default KillMode=control-group. Restarting the API kills every process in its "
    "cgroup - including multi-hour download scripts. NOTE: start_new_session=True does NOT prevent this "
    "(session != cgroup). The fix is KillMode=process on the unit, which needs sudo and is still PENDING. "
    "Workaround used meanwhile: launch scripts from an SSH session so they land in user.slice."),
(3, "6.6 Importing main.py used to clobber running jobs"),
(0, "Jobs.__init__ marked running jobs 'interrupted' and rewrote jobs.json. Merely importing the module (e.g. to "
    "list playlists from a shell) corrupted live job state. Fixed: moved to a FastAPI startup hook "
    "(jobs.mark_orphans_interrupted). Safe to 'import main' now."),
(3, "6.7 Android Private DNS breaks everything under Tailscale"),
(0, "The phone has Private DNS set to dns.adguard.com. Android's Private DNS is STRICT mode: if it cannot reach "
    "that exact host over TLS, ALL DNS fails. With the Tailscale VPN up it cannot, so every hostname lookup dies "
    "- hence 'Unable to resolve host api.groq.com' and 'Network has no internet access'. Music kept playing "
    "because the Pi is reached by raw IP and needs no DNS."),
(0, "<b>USER ACTION STILL PENDING:</b> Settings > Network & internet > Private DNS > Automatic (or Off). "
    "To keep AdGuard filtering, instead add 94.140.14.14 / 94.140.15.15 as global nameservers in the Tailscale "
    "admin console (DNS > Override local DNS). The app also has a DNS-over-HTTPS fallback (core/ResilientDns.kt) "
    "but that only protects the app, not the phone."),
(3, "6.8 The LAN address black-holes on mobile data"),
(0, "Connecting to 192.168.1.35 off-network does not refuse - it hangs until timeout. Probing sequentially, or "
    "waiting for all probes (awaitAll), meant every host resolution took the full timeout. Probe in parallel and "
    "return on the FIRST success; give the LAN a short budget (2.5 s) and the remote a long one (10 s)."),
(3, "6.9 Groq model naming is misleading"),
(0, "'openai/gpt-oss-120b' is OpenAI's open-weights model HOSTED ON GROQ. All traffic goes to api.groq.com. "
    "There is no OpenAI account involved. One Groq key covers every model."),
(0, "llama-3.3-70b-versatile was decommissioned 2026-08-16 and is gone from the API. The fallback is now "
    "qwen/qwen3.6-27b (verified to return proper tool_calls). Currently available models: openai/gpt-oss-120b, "
    "openai/gpt-oss-20b, openai/gpt-oss-safeguard-20b, qwen/qwen3.6-27b, groq/compound, whisper-*."),
(0, "gpt-oss-120b is a REASONING model: hidden reasoning is billed against max_tokens. Too low a cap returns "
    "empty content with finish_reason=length. max_tokens is now 2500."),
(3, "6.10 Groq rate limits are per model, per minute"),
(0, "30 requests/minute. One user question can cost up to 8 requests (one per tool-calling round), so a few "
    "questions in a minute can exhaust it. The client retries once, then falls back to the OTHER model, which "
    "has its own separate bucket."),
(3, "6.11 Failed turns must not enter chat history"),
(0, "Previously a failed turn still appended the user message to history with no answer, so the model saw a "
    "backlog of unanswered requests and tried to retroactively complete them on the next unrelated message - "
    "burning the rate limit in a cascade. Now history is only appended when a turn actually produces a reply."),
(3, "6.12 Other Subsonic specifics"),
(8, "search3 returns song/album/artist as SEPARATE keys; a missing key means zero results, not an error."),
(8, "Playlist names contain spaces and change over time (a cron rewrites them). ALWAYS call getPlaylists; "
    "match exact-first, then substring, and fail loudly if ambiguous."),
(8, "updatePlaylist removes by INDEX, not id - a playlist can contain the same song twice. Remove descending."),
(8, "Auth is token-based: u, s (salt), t = md5(password+salt), v=1.16.1, c=pottyfi, f=json. Never send the password."),
(8, "spotDL printing 'Skipping \"X\" (file already exists)' means SUCCESS (we have the song), not failure."),
(8, "After a download the song is NOT immediately searchable. startScan, wait, then poll."),
(3, "6.13 journald is not persistent on this Pi"),
(0, "'journalctl --list-boots' shows only the current boot, so logs do not survive a reboot and earlier evidence "
    "is unrecoverable. This made a real reboot (2026-08-25 08:46) impossible to diagnose. Power is clean "
    "(throttled=0x0), so undervoltage is not indicated. Making journald persistent is a PENDING sudo task."),

(1, "7. Pending items that need the user's sudo"),
(0, "The pottyfi user cannot sudo without a password. These three are prepared but NOT applied:"),
(2, "7.1 Stop API restarts from killing download scripts"),
(9, "ssh pottyfi@100.125.230.122\n"
    "sudo systemctl edit --full pottyfi-api    # add under [Service]:  KillMode=process\n"
    "sudo systemctl daemon-reload && sudo systemctl restart pottyfi-api"),
(2, "7.2 Make logs survive reboots (so the next reboot is diagnosable)"),
(9, "sudo mkdir -p /var/log/journal && sudo systemctl restart systemd-journald"),
(2, "7.3 Optional: run the PO-token server under systemd"),
(0, "A unit file is already written at /home/pottyfi/bgutil-pot.service. Reboot persistence is currently handled "
    "by an @reboot crontab entry plus ensure-pot-server.sh being called by every consumer, so this is belt-and-braces."),
(9, "sudo cp /home/pottyfi/bgutil-pot.service /etc/systemd/system/\n"
    "sudo systemctl daemon-reload && sudo systemctl enable --now bgutil-pot"),

(1, "8. NEXT TASKS"),
(0, "These are approved by the user and should be executed in order. Task 1 is the priority."),

(2, "TASK 1 — Three curated discovery playlists (APPROVED)"),
(0, "<b>Goal:</b> the user wants to discover songs they have NOT heard, in the vibes they already listen to. "
    "Spotify Daily Mixes fail at this by design (they replay the familiar). This replaces that need and, "
    "importantly, does NOT depend on the broken Spotify metadata path - it uses Last.fm plus individual song "
    "downloads, which work today."),
(0, "<b>Three playlists, 25 tracks each:</b>"),
(7, [
    ["Playlist", "Vibe", "Seed from these existing playlists"],
    ["Rap", "rap", "Beatz, Pimp and Pump, $ex Appeal, Get Turnt"],
    ["Hype / Driving / Gym", "hype, gym, driving", "Get Turnt, Pimp and Pump"],
    ["Chill Indie + Hindi", "chill indie english + modern Hindi", "Chillaska, Feels, Cloud 9, Indie bhindi, Friday eve"],
]),
(0, "<b>Algorithm per playlist, per run:</b>"),
(8, "1. Read the seed playlists' tracks straight from Navidrome (the user's real taste, not Spotify's guess)."),
(8, "2. For each seed track, query Last.fm track.getsimilar (and artist.getsimilar as a widener)."),
(8, "3. Drop any candidate ALREADY in the library (Subsonic search3). This is the 'not heard yet' guarantee."),
(8, "4. Drop any candidate present in a persistent seen.json (rejects and past failures must not return)."),
(8, "5. Download sequentially until the playlist holds 25 fresh tracks. One at a time - the Pi is small."),
(8, "6. Write the .m3u BY HAND (never rely on spotDL for it), trigger a Navidrome scan."),
(0, "<b>Retention — 'promote or purge' (user confirmed this reading verbatim):</b>"),
(8, "On each refresh, for every track currently in a discovery playlist:"),
(8, "  - If the track is referenced by ANY OTHER playlist (excluding the seed playlists), the user has adopted "
    "it. KEEP the file; REMOVE it from the discovery playlist (it lives in the real playlist now)."),
(8, "  - If it is referenced nowhere else, the user ignored it. DELETE the audio file to reclaim space."),
(0, "<b>Warning:</b> that second rule permanently deletes audio. Implement it carefully, log every deletion, and "
    "consider a dry-run flag on first execution."),
(0, "<b>Schedule:</b> 04:00 daily (user-specified). Deliberately clear of dailymix at 05:00. Add to crontab. "
    "Expect the FIRST run to take 3-4 hours (75 tracks at ~3 min each on this Pi); subsequent runs are smaller "
    "because only the purged slots need refilling."),
(0, "<b>Implementation notes:</b> write it as a Python script in the pottyfi-api venv (httpx is available, and "
    "main.py already has a working Subsonic class with token auth to copy). Copy LASTFM_API_KEY from "
    "PottyFi-App\\local.properties into the Pi's env. Register it in the SCRIPTS dict in main.py so the AI can "
    "trigger and inspect it via run_script / get_script_log. Run detached; make it idempotent and resumable."),
(0, "<b>Acceptance:</b> three playlists exist with 25 songs each, none of which existed in the library before; "
    "mosaic art renders in the app; a second run purges ignored tracks and keeps adopted ones."),

(2, "TASK 2 — download_radio tool (APPROVED)"),
(0, "<b>Goal:</b> the user says e.g. 'download Victory Lap fred again radio' and gets a downloaded radio station "
    "in its own playlist."),
(0, "Today this requires the model to chain similar_songs then download_songs, which is unreliable. Add ONE "
    "deterministic tool."),
(8, "Signature: download_radio(seed_artist, seed_title, playlist?, count?) with count defaulting to ~20."),
(8, "Behaviour: Last.fm similar -> include tracks already owned (so the playlist is instantly playable) -> "
    "download the missing ones -> file everything into a playlist named '&lt;Title&gt; Radio' unless overridden."),
(8, "Reuse the existing server-side download->scan->add-to-playlist chain in pottyfi-api (it already creates the "
    "playlist if missing and searches by what spotDL actually SAVED, not what was asked for)."),
(8, "Update Agent.SYSTEM_PROMPT so 'download X radio' routes here, and NOT to play_radio (which only plays what "
    "is already owned)."),
(0, "<b>Acceptance:</b> asking the AI to download a named radio produces a new playlist that fills in over the "
    "following minutes, with visible tool-call chips and no duplicate downloads."),

(2, "TASK 3 — Resolve the Spotify blocker (needs a user decision)"),
(8, "Ask: do you have Spotify Premium? If YES: tick Web API in the developer dashboard app, take the Client ID "
    "and Secret, and pass them to spotDL (--client-id / --client-secret, or its config.json)."),
(8, "If NO: retire the six Spotify-sourced Daily Mixes. They cannot be populated without Web API access. "
    "Recommend folding that slot into Task 1's discovery playlists, which serve the user's stated goal better."),

(2, "TASK 4 — Verify the two app fixes that were installed but not user-confirmed"),
(8, "AI conversation memory raised from 20 to 60 messages (10 -> ~30 turns) and max_tokens 1200 -> 2500. "
    "The user complained the assistant 'takes only 12 queries at a time'. Confirm it now holds context longer."),
(8, "Playlist cover art now caches IDs, not URLs. Verified working on Tailscale at handoff time; confirm it "
    "still holds after switching between home Wi-Fi and mobile data."),

(1, "9. Verification Playbook"),
(2, "9.1 Is the server healthy?"),
(9, "ssh pottyfi@100.125.230.122\n"
    "systemctl is-active pottyfi-api navidrome\n"
    "curl -s localhost:8000/health           # expect {\"ok\":true,...,\"subsonic\":true}\n"
    "curl -s localhost:4416/ping             # PO-token server\n"
    "T=$(grep POTTYFI_API_TOKEN ~/pottyfi-api/.env | cut -d= -f2)\n"
    "curl -s -H \"Authorization: Bearer $T\" localhost:8000/status"),
(0, "'subsonic':true means the API picked up ND_USER/ND_PASS. If false, the playlist-filling step will report an "
    "error instead of silently doing nothing."),
(2, "9.2 Are downloads actually working?"),
(9, "export HOME=/home/pottyfi; export PATH=\"/home/pottyfi/.config/spotdl:$PATH\"\n"
    "/home/pottyfi/ensure-pot-server.sh\n"
    "/home/pottyfi/spotdl-env/bin/spotdl download \"Daft Punk Instant Crush\" \\\n"
    "  --output /tmp/t/ --yt-dlp-args \"--extractor-args youtube:player_client=web_music\""),
(0, "A 5 MB mp3 means the whole YouTube path is healthy. If it 403s, the PO-token server is down."),
(2, "9.3 Is the app resolving the right host?"),
(9, "adb logcat -c && adb shell am start -n com.pottyfi.app.debug/com.pottyfi.app.MainActivity\n"
    "adb logcat -d | grep -E \"SubsonicClient|NetworkMonitor\""),
(0, "Expect either 'Using http://192.168.1.35:4533/' at home, or a 2500 ms LAN timeout followed by "
    "'Using http://100.125.230.122:4533/' away."),
(2, "9.4 Job status"),
(9, "curl -s -H \"Authorization: Bearer $T\" \"localhost:8000/jobs?limit=5\"\n"
    "curl -s -H \"Authorization: Bearer $T\" \"localhost:8000/logs?name=daylist&lines=40\"\n"
    "curl -s -H \"Authorization: Bearer $T\" localhost:8000/scripts"),

(1, "10. pottyfi-api Reference"),
(7, [
    ["Endpoint", "Method", "Purpose"],
    ["/health", "GET", "Unauthenticated. ok + whether Subsonic creds loaded."],
    ["/status", "GET", "Navidrome state, disk, load, song count, running jobs."],
    ["/download", "POST", "{query, subfolder?, playlist?} -> job. Dedupes identical running queries."],
    ["/download_batch", "POST", "{queries[], subfolder?, playlist?} -> queued jobs, max 12."],
    ["/jobs", "GET", "Recent jobs with status/summary."],
    ["/jobs/{id}", "GET", "One job, with output tail on failure."],
    ["/scripts", "GET", "Whitelisted scripts and whether each is running."],
    ["/run_script", "POST", "{name} - whitelist by KEY only. Injection attempts return 400."],
    ["/logs", "GET", "?name=&lines= tail of a script log."],
]),
(0, "All except /health require 'Authorization: Bearer <POTTYFI_API_TOKEN>'. Downloads are serialised by an "
    "asyncio semaphore; scripts by a separate one. Downloads pass --generate-lrc so new files arrive with "
    "synced lyrics (the lyrics UI was removed from the app at the user's request, but the files are there)."),

(1, "11. Tuned constants — where the magic numbers live"),
(0, "If behaviour needs adjusting, these are the knobs. All are already installed on the phone."),
(7, [
    ["Constant", "File", "Value & why"],
    ["MAX_HISTORY", "ai/Agent.kt", "60. Counted in MESSAGES not turns (~30 turns). Was 20 = only 10 turns, which is why the user said it 'takes only 12 queries'."],
    ["MAX_HISTORY", "data/settings/ChatHistoryStore.kt", "60. MUST be >= Agent.MAX_HISTORY or a restart silently shrinks memory."],
    ["MAX_ENTRIES", "data/settings/ChatHistoryStore.kt", "200 visible transcript lines kept on disk."],
    ["MAX_ROUNDS", "ai/Agent.kt", "8 tool-calling rounds per question. Each round = 1 Groq request."],
    ["maxTokens", "data/groq/GroqModels.kt", "2500. gpt-oss-120b bills hidden reasoning against this; too low returns empty content."],
    ["LAN_PROBE_MS", "data/subsonic/SubsonicClient.kt", "2500 ms. LAN answers instantly or never."],
    ["REMOTE_PROBE_MS", "data/subsonic/SubsonicClient.kt", "10000 ms. Tailscale may relay via a DERP server."],
    ["PRELOAD_COUNT", "playback/OfflineManager.kt", "5 upcoming tracks cached ahead of the playhead (user-requested)."],
    ["RETRY_DELAY_MS", "data/groq/GroqClient.kt", "2500 ms single retry before falling back to the other model."],
    ["MAX_BATCH", "Pi main.py", "12 queries max per /download_batch call."],
    ["RADIO_CANDIDATES / TARGET / DOWNLOAD_LIMIT", "ai/MusicTools.kt", "25 / 15 / 5 for the existing play_radio tool."],
]),
(0, "<b>Cron on the Pi (crontab -l):</b>"),
(9, """0 5 * * * /home/pottyfi/dailymix.sh >> /home/pottyfi/dailymix.log 2>&1
0 6 * * 1 /home/pottyfi/daylist.sh  >> /home/pottyfi/daylist.log 2>&1
@reboot sleep 30 && /home/pottyfi/ensure-pot-server.sh >> /home/pottyfi/potserver-boot.log 2>&1
# TASK 1 adds: 0 4 * * * /home/pottyfi/discover.sh >> /home/pottyfi/discover.log 2>&1"""),

(1, "12. Behavioural rules the user has set"),
(8, "Do NOT touch Beatz or Chillaska song counts - the user removed those songs deliberately."),
(8, "The lyrics UI was deliberately removed. Do not reinstate it without being asked."),
(8, "The AI chat tab is titled exactly 'Ask PottyfAI lmao' - keep the 'lmao'."),
(8, "The app picks a random colour palette per launch (8 palettes). Playlist mosaic art re-shuffles once per "
    "app launch, NOT on a timer."),
(8, "Never claim an action succeeded without verifying it. The user checks. Tool-call chips exist precisely so "
    "a false claim is visible."),
(8, "Give plans before large changes and wait for approval; the user says 'go ahead' explicitly."),
(8, "Do not add music to the library that the user did not ask for. Delete test downloads afterwards."),
]


def build():
    from reportlab.lib.pagesizes import A4
    from reportlab.lib.styles import getSampleStyleSheet, ParagraphStyle
    from reportlab.lib.units import mm
    from reportlab.lib import colors
    from reportlab.platypus import (
        SimpleDocTemplate, Paragraph, Spacer, Table, TableStyle, Preformatted,
    )

    styles = getSampleStyleSheet()
    body = ParagraphStyle("body", parent=styles["Normal"], fontSize=9.2, leading=13.2,
                          spaceAfter=6, textColor=colors.HexColor("#1a1a1a"))
    h1 = ParagraphStyle("h1", parent=styles["Heading1"], fontSize=17, leading=21,
                        spaceBefore=16, spaceAfter=9, textColor=colors.HexColor("#5B2E91"))
    h2 = ParagraphStyle("h2", parent=styles["Heading2"], fontSize=12.5, leading=16,
                        spaceBefore=11, spaceAfter=5, textColor=colors.HexColor("#7A3FB8"))
    h3 = ParagraphStyle("h3", parent=styles["Heading3"], fontSize=10.5, leading=14,
                        spaceBefore=9, spaceAfter=4, textColor=colors.HexColor("#333333"))
    bullet = ParagraphStyle("bullet", parent=body, leftIndent=12, bulletIndent=3, spaceAfter=3)
    code = ParagraphStyle("code", parent=styles["Code"], fontSize=7.8, leading=10.2,
                          textColor=colors.HexColor("#111111"))

    story = []
    for level, content in SECTIONS:
        if level == 1:
            story.append(Paragraph(content, h1))
        elif level == 2:
            story.append(Paragraph(content, h2))
        elif level == 3:
            story.append(Paragraph(content, h3))
        elif level == 8:
            story.append(Paragraph(content, bullet, bulletText="\u2022"))
        elif level == 9:
            story.append(Spacer(1, 3))
            story.append(Table(
                [[Preformatted(content, code)]],
                style=TableStyle([
                    ("BACKGROUND", (0, 0), (-1, -1), colors.HexColor("#F2F0F7")),
                    ("BOX", (0, 0), (-1, -1), 0.5, colors.HexColor("#C9BFE0")),
                    ("LEFTPADDING", (0, 0), (-1, -1), 7),
                    ("RIGHTPADDING", (0, 0), (-1, -1), 7),
                    ("TOPPADDING", (0, 0), (-1, -1), 5),
                    ("BOTTOMPADDING", (0, 0), (-1, -1), 5),
                ])))
            story.append(Spacer(1, 7))
        elif level == 7:
            header, *rows = content
            data = [[Paragraph("<b>%s</b>" % c, body) for c in header]]
            data += [[Paragraph(str(c), body) for c in r] for r in rows]
            ncols = len(header)
            avail = A4[0] - 30 * mm
            widths = [avail * 0.30, avail * 0.70] if ncols == 2 else \
                     [avail * 0.26, avail * 0.30, avail * 0.44] if ncols == 3 else \
                     [avail / ncols] * ncols
            t = Table(data, colWidths=widths, repeatRows=1)
            t.setStyle(TableStyle([
                ("BACKGROUND", (0, 0), (-1, 0), colors.HexColor("#EDE7F6")),
                ("GRID", (0, 0), (-1, -1), 0.4, colors.HexColor("#B9AED2")),
                ("VALIGN", (0, 0), (-1, -1), "TOP"),
                ("LEFTPADDING", (0, 0), (-1, -1), 5),
                ("RIGHTPADDING", (0, 0), (-1, -1), 5),
                ("TOPPADDING", (0, 0), (-1, -1), 4),
                ("BOTTOMPADDING", (0, 0), (-1, -1), 4),
            ]))
            story.append(t)
            story.append(Spacer(1, 8))
        else:
            story.append(Paragraph(content, body))

    out = r"C:\Users\acer\Desktop\PottyFi-App\PottyFi_Handoff.pdf"
    SimpleDocTemplate(
        out, pagesize=A4,
        leftMargin=15 * mm, rightMargin=15 * mm,
        topMargin=14 * mm, bottomMargin=14 * mm,
        title="PottyFi - Full Context Handoff",
        author="Claude Code session, 2026-08-25",
    ).build(story)
    print("WROTE", out)


if __name__ == "__main__":
    build()
