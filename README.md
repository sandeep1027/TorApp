# TorPlayer for Android

A native Android replica of [baairon/torlink](https://github.com/baairon/torlink): a curated torrent finder, downloader, library, and player that runs entirely on the device.

This is **not** a port of the Node/Ink application. Android has no Node runtime, and WebTorrent's TCP/UDP engine cannot run in a JavaScript sandbox, so the client is rebuilt around native Android building blocks:

| torlink (desktop) | TorPlayer |
|---|---|
| Ink + React TUI | Kotlin + Jetpack Compose, Material 3 |
| WebTorrent 3 | **libtorrent4j** (native libtorrent, MIT) |
| `fetch` source adapters | OkHttp + the same 8 source parsers |
| `queue.json` / `history.json` | JSON files in app storage + SharedPreferences |
| WebTorrent file server + player | Installed-player picker + built-in Media3 ExoPlayer + local HTTP stream server |
| `watch` / `serve` / `files` / `attach` daemons | foreground `DownloadService` + share intents |

The business logic lives in a pure-Kotlin `:core` module with no Android imports so it can be lifted into a Kotlin Multiplatform `commonMain` for the planned iOS client.

---

## Status

**MVP, built and verified on an Android 15 emulator.** The debug APK compiles, packages the native engine, and passed a full device-style smoke test (see below).

### Working

- Parallel search across all 8 curated sources, streamed per-source into the UI
- Category tabs: All, Games, Movies, TV, Anime
- **Lock-screen, headset and car controls** for playback
- **Swipe** a download right to pause or resume, left to remove, with Undo
- **Multi-select** in Downloads and Library: press and hold, then pause, remove, favourite or share
- Playback **pauses for calls** and other audio
- A **low storage warning** before a download that will not fit
- Backups include favourites and saved searches
- **Favourites** in the Library, and **saved searches** one tap away on Home and Search
- One Filters sheet: quality, sort (size / seeders / source / added), alive-only and words in the title
- **A look drawn from the logo**: violet, teal and deep purple, with the logo's bar marking headings
- **Home screen**: continue watching, active downloads, episodes of followed series and recent additions
- **Library poster grid** with watched progress (TMDB posters with your key, otherwise video frames), or a list
- **Themes**: system, dark or light, optional pure black, and wallpaper colours on Android 12 and later
- **Tablet and landscape layout**: tabs down the side; on wider screens search results and downloads show details beside the list
- Result detail sheet with hash, magnet, size, health, copy, download
- Magnet paste from the clipboard, and `magnet:` share/VIEW intents
- **Local `.torrent` import** from a content URI (share/VIEW or the in-app file picker); imported torrent files are persisted and resume after restart
- **Per-file selection before download**: queue a magnet, wait for metadata, choose exactly which files to fetch, then start
- Native downloads through libtorrent4j: DHT, trackers, magnets, sequential mode
- Disk writes and piece hashing run on libtorrent's network thread: its encryption code is not thread safe and crashed the app otherwise (libtorrent4j issues 286 and 316)
- Each torrent's state and file list are saved as it downloads, so a restart resumes without checking everything again or waiting for a peer to resend the list
- A download that is not progressing says why (no peers, no file list, checking files) and offers Retry and Recheck
- An engine log without download names is kept on the device, added to crash reports and viewable in Settings
- Concurrent-download cap with queued promotion
- Pause, resume, retry, cancel; progress, speed, peers, ETA
- Foreground service with a live progress notification
- Persistent queue and history; interrupted downloads resume on next launch
- Library with media detection, built-in ExoPlayer playback, multi-file playlists, PiP
- **External player picker** for completed files: choose any installed video player, or ask every time; built-in Media3 is the default
- **Built-in Media3 player**: custom controls, seek/brightness/volume gestures, external subtitle files, subtitle size/background/colour/edge, subtitle timing offset for embedded and sidecar tracks, subtitle/audio/video track picker, sleep timer, audio-only, playback speed, resize modes, auto-play-next countdown with cancel, auto-rotate to landscape, remembered speed/resize and PiP
- **TV/DPAD**: Leanback launcher entry and DPAD play/pause, seek and controls navigation
- **Online subtitles**: optional per-user OpenSubtitles API key; search and download from the player, with a Settings prompt when no key is set
- **Background playback**: foreground media-playback service with a notification and Close action while playing in the background
- **Continue watching**: per-file resume position is saved on pause/exit and restored when the player is ready
- **Global and per-torrent speed limits**: download/upload KB/s in Settings, plus torrent-details limits; seed ratio and seed-time limits; Wi-Fi-only and charging-only pause rules
- **Queue controls**: reorder queued downloads, schedule a start at 15 min/1 h/3 h/1 day, and start scheduled items immediately
- **Seed manager**: completed torrents remain visible as SEEDING with a Stop seeding action
- **Watchlist / RSS**: query rules and magnet RSS feeds are checked while TorPlayer runs and by WorkManager while it is closed; new matches queue automatically
- **Background automation**: WorkManager watchlist checks, maintenance/retention, and scheduled-download activation
- **Notifications**: completion and watchlist-match alerts; per-download Pause/Resume/Cancel notifications; Pause all / Resume all summary; deep links to the exact download/player; background playback Play/Pause/Next/Close controls; category toggles in Settings
- **Storage & cleanup**: usage/free-space display, optional auto-delete after watching, and retention cleanup for finished items
- **Backup & restore**: JSON export/import of queue, history, settings and debrid tokens through SAF
- **Debrid account status**: check provider premium/expiry from Settings after saving a token
- **Local HTTP stream server** on `127.0.0.1` with Range support, a per-run path token, and a foreground Streaming service
- **Progressive playback**: verified in the built-in Media3 player while a torrent is still downloading; active streams stay in TorPlayer, completed files can use the chosen external player
- **Torrent details**: Status, Files, Trackers and Peers tabs with a one-second live refresh
- **SAF export folder + MediaStore**: choose a persistable folder in Settings; export completed files from Library to that folder or to `Downloads/TorPlayer`
- **In-app update check + installer**: reads GitHub commits/release, shows a changelog, downloads the APK in-app, verifies SHA-256 and the signing certificate, then opens Android's installer
- **Tracker editing**: one announce URL per line, replace + force reannounce; per-file Normal/High/Skip priorities persist across restart
- **TorBox / Real-Debrid (optional, off by default)**: recommended provider, multi-file selection, cached-only, account/plan status, and expired-link re-resolve on retry
- Settings: theme and colours, concurrency, download/upload limits, seed ratio/time, Wi-Fi/charging rules, sequential download, keep seeding, download folder, SAF export folder, extra trackers, preferred player, debrid tokens
- **Stream or download**: film, TV and anime results offer both; Stream starts the torrent at once and opens the player while it downloads, showing peers, speed and how much is ready
- **1337x and ext.to in an in-app browser**: not searched automatically. After a search, a button opens the site; you pass any check it has yourself, and a magnet link or torrent file you tap can be downloaded or streamed. Pages from other addresses are blocked until you allow them, and VPN only does not cover the browser
- **Best match**: a search suggests one release, preferring the exact title, a healthy swarm and 1080p, and leaving out cinema recordings
- **Season packs**: streaming one asks which episode to play
- **Delete after watching (optional)**: what was started with Stream is removed once all of it has been watched; Keep or Download cancels that
- **VPN only (optional)**: torrents are bound to the VPN's addresses and direct downloads to its network; without a VPN nothing transfers. Searches, posters and debrid account calls are not covered. For a system-wide block also enable Android's always-on VPN
- **Upcoming episodes**: recent and coming air dates for followed series, from TMDB with your own key (open from Watchlist)
- **Statistics**: torrent data received and sent, direct downloads, share ratio and storage by series (open from Settings)
- **Crash report**: the last crash is kept on the device with links, paths and keys removed; read and share it only if you choose. Nothing is sent automatically
- First-launch legal disclaimer, and a source/health status row

### Emulator smoke test

Run on a Pixel 6 AVD, Android 15 (API 35), x86_64, WHPX acceleration, using the legal **Big Buck Bunny** test torrent.

Verified:

- Cold launch, notification permission prompt, and the first-launch disclaimer
- 244 latest results, per-source health chips, search for “matrix”, detail sheet, Movies filter, refresh
- Magnet `VIEW` intent → metadata → download; pause and resume
- Persistence: force-stop and reinstall resumed the download at 57% from disk
- Foreground service record: `isForeground=true`, notification id `4101`, title “TorPlayer”
- Completion → history → Library → built-in ExoPlayer playback (H.264/MP3) → PiP mode
- **Progressive playback while downloading**: Big Buck Bunny at ~1% played in built-in Media3; completing files can hand off to any installed external player
- Theme switching, settings, and the rebuilt status/stat rows

Found and fixed during the test:

- A native **segfault in `PieceIndexBitfield.getBit`** from an out-of-range piece index / unsynchronized status reads; availability is now bounds-checked and serialized.
- Restoring an active download tried to start a foreground service from the background (Android 12+ throws). Service start is lifecycle-aware now.
- The 5-second `startForegroundService` deadline was missed on this slow debug emulator; services are started with `startService` from the foreground and call `startForeground` in `onCreate`.
- The bottom navigation could disappear when the NavHost route was still null on the first frame.
- Search parsing ran on the main thread and caused an ANR with 244 results; source parsing and aggregation now run on `Dispatchers.Default`.
- Download/Library stat rows wrapped or clipped; the “MAG” tag now lives on the size line instead of a narrow action row.
- The player uses a `TextureView`-backed `PlayerView` for PiP.

Remaining emulator caveats:

- PiP mode activates but the emulator paints the app placeholder instead of the video frame. Verify on a physical device.
- The notification record exists, but this emulator's quick shade grouped it under “Silent” and did not render the card in the screenshot.
- Debug cold start is ~30–50 s fresh and ~10–13 s after `cmd package compile -m speed`; the emulator later hit system-wide ANRs (Wellbeing, SafetyHub, TTS, and TorPlayer). These look like host/emulator load rather than TorPlayer logic, but a physical-device pass is still required.
- The new torrent-details screen has build/lint coverage but no device smoke test yet.

### Not yet

- A dedicated seeding manager. The “Keep seeding” setting keeps the libtorrent handle alive after completion, but there is no seed list UI yet.
- **Progressive playback is verified in built-in Media3 while a torrent downloads.** TorPlayer serves a full 200 response for no-Range requests, uses libtorrent `QUERY_PIECES` for real piece availability, and waits per 256 KiB range. External players do not reliably handle the long-lived partial response, so active streams intentionally use built-in Media3; completed files can use any installed external player.
- PiP video content on the emulator: PiP mode activates, but the emulator shows the app placeholder instead of the video frame. The player now uses a `TextureView`; verify on physical hardware.
- No live provider smoke test was run without credentials. The client request/parse paths are covered by unit tests, and tokens are stored in local `SharedPreferences` rather than encrypted storage.
- Cached-only on Real-Debrid uses `torrents/instantAvailability`; it only works for hex info hashes.
- Debrid actions are manual by design; ordinary magnet downloads do not call a provider automatically.
- Release signing, F-Droid metadata, and a Play-safe source set.
- The iOS client. The shared core is ready; the UI and engine implementations are not.

---

## Build

Requirements: JDK 17+, Android SDK with platform 35 and build-tools 35.0.0.

```sh
# Create local.properties with your SDK path if Gradle cannot find it:
# sdk.dir=/path/to/Android/Sdk

./gradlew :core:test          # 26 unit tests
./gradlew :app:assembleDebug  # debug APK
./gradlew :app:lintDebug      # Android lint
```

APK output, one per processor type and one for all of them:

```
app/build/outputs/apk/debug/app-arm64-v8a-debug.apk    # most phones and TV boxes
app/build/outputs/apk/debug/app-x86_64-debug.apk       # emulators
app/build/outputs/apk/debug/app-universal-debug.apk
```

Install on a connected device:

```sh
adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
```

Release builds are signed with a keystore referenced by
`~/.gradle/torapp-signing.properties`, which lives outside this repository.
Back up that file and the keystore; they are not committed and are required for
future upgrades signed with the same identity.

A single-processor debug APK is about 37 MB; the universal one is about 54 MB. When publishing a release, attach all three and keep the processor name in each file name, so the in-app updater picks the right one.

---

## Architecture

```
┌──────────────────────────────────────────────────────────────────┐
│ :app  (Android)                                                  │
│                                                                  │
│  MainActivity ── share/VIEW intents ──┐                          │
│  Compose UI (Home/Search/Downloads/Library/Player/Settings)      │
│        │                              │                          │
│        ▼                              ▼                          │
│  ViewModels ───────────────────► DownloadRepository              │
│        │                              │        │                 │
│        │                              │        ├─ StateStore (JSON)
│        │                              │        └─ DownloadService (FGS)
│        │                              ▼                          │
│        │                       TorrentEngine interface           │
│        │                              │                          │
│        │                              ▼                          │
│        │                       LibtorrentEngine ── libtorrent4j  │
│        │                                                         │
│        └─ SearchCache / SourceRegistry ──► OkHttpHttpFetcher     │
│                                                                  │
├──────────────────────────────────────────────────────────────────┤
│ :core  (pure Kotlin/JVM, no Android imports)                     │
│                                                                  │
│  model/     TorrentResult, SourceId, SearchCategory              │
│  magnet/    buildMagnet, parseMagnet, trackers, base32           │
│  net/       HttpFetcher, RetryingHttpFetcher, percent encoding   │
│  source/    FitGirl, YTS, TPB, EZTV, Nyaa, SubsPlease,           │
│             BitTorrented, SourceRegistry                         │
│  search/    SearchService, SearchCache, dedupe, sort, filter     │
│  format/    bytes, speed, ETA, relative dates, text hygiene      │
└──────────────────────────────────────────────────────────────────┘
```

### Search flow

1. `SearchViewModel` launches one coroutine per source.
2. Each source calls `SearchCache.search`, which adds a 5-minute TTL and a 100-entry cap.
3. Sources parse their own API/RSS format with `HttpFetcher`; `RetryingHttpFetcher` retries transient HTTP failures with jittered backoff and refuses a `Retry-After` longer than the cap.
4. Results are folded by info hash (`dedupeResults`): the healthiest row wins, and the losing rows' announce lists, `numFiles`, and `added` fields are merged in.
5. `defaultOrder` sorts by seeders then newest. The UI applies the selected category, alive-only filter, text filter, and sort cycle.
6. Per-source loading/error/timeout state is surfaced in the status row; one dead source never blocks the others.

Source-specific behavior is intentionally preserved from torlink:

- **YTS** tries `yts.mx`, `yts.am`, then `yts.rs`.
- **TPB** handles apibay's single “no results” sentinel and filters movie/TV categories.
- **EZTV** has no text query, so it builds a cached recent index, matches names, then fetches matched shows by `imdb_id`.
- **Nyaa** and **FitGirl** are RSS/XML parsers; FitGirl goes three pages deep for relevance.
- **SubsPlease** picks 1080p → 720p → 480p.
- **BitTorrented** requires at least 3 characters and limits to video.

### Download flow

1. `DownloadRepository.add` creates a `DownloadRecord` and either starts it or queues it against `maxDownloads`.
2. `LibtorrentEngine.add` opens a libtorrent session (once per process) and adds the magnet with optional sequential download.
3. libtorrent alerts are mapped to `TorrentEvent.Metadata` / `Done` / `Error` / `State`.
4. A 500 ms ticker updates progress, speed, peers, and ETA on active records; state is persisted with a 300 ms debounce.
5. On `Done`, the record moves to history, file paths are captured, and the handle is either kept for seeding or removed according to the setting. Queue updates are atomic, so a finishing download cannot be resurrected by the stats ticker.
6. `DownloadService` runs as a `dataSync` foreground service and mirrors the queue into an ongoing notification. It starts on add/resume/restore and stops when nothing is active or queued.
7. Queue and history are merged during restore, so a magnet delivered by the launch intent before the IO load finishes is not lost.
8. The native libtorrent session is opened lazily: a history-only launch does not load the native library or start the engine.
9. The details screen (`torrent/{id}`) polls `repository.torrentDetails` every second. Tracker edits and file priorities are applied to the live handle and stored on `DownloadRecord`, so they are restored with the queue.

### Streaming flow

1. The preferred-player setting chooses an installed external player for completed history, or the Android chooser, with built-in Media3 as the default/fallback. In-progress torrents always use built-in Media3.
2. `StreamServer.urlFor(id)` starts a **loopback-only** HTTP server on a random port with a random path token and returns `http://127.0.0.1:<port>/s/<token>/<id>/<mediaIndex>/<file>`.
3. `StreamService` keeps the process alive with a foreground “Streaming to player” notification while the external player is consuming the stream.
4. Completed history items are served in full. For an active download, `fileAvailability` queries libtorrent’s piece bitfield (`QUERY_PIECES`) and `isRangeAvailable` checks the exact requested pieces, not just a prefix.
5. No-Range requests receive a normal 200 response immediately; the body stays open and writes each 256 KiB range as pieces arrive. `prioritizeStream` forces sequential mode, moves the requested piece to the front, and gives the media file top priority.
6. GET/HEAD and single `Range` requests are supported. Cleartext is allowed only for `127.0.0.1`/`localhost` by `network_security_config.xml`. The server survives because `StreamService` is foreground; it stops after five idle minutes or from its Stop action.

### Debrid flow

1. Open **Settings → Debrid** and enable **Enable Debrid**. It is off by default, so no provider UI or API calls are exposed until you turn it on.
2. Add a TorBox API key and/or a Real-Debrid private API token, then save.
3. Open a search result and tap **Debrid**. The dialog lists configured providers, marks the preferred one, and can restrict results to cached torrents.
4. Pick **Stream** or **Download**. TorPlayer lists every provider file; choose one for streaming or several for download.
5. Stream opens the direct file; Download creates one resumable direct download per selected file in Downloads/Library with a TorBox/Real-Debrid label.
6. If a debrid download fails after a link expires, **Retry** re-resolves the stored file identity through the provider.
7. No provider call is made for a normal magnet download. Tokens are stored in local `SharedPreferences` and are sent only to the provider selected for the action.

TorBox uses multipart `createtorrent` (`add_only_if_cached`), polls `mylist`, then `requestdl` per file. Real-Debrid uses `addMagnet`, `torrents/info`, `selectFiles` for the chosen set, and `unrestrict/link` per file; cached-only checks `torrents/instantAvailability`.

### Storage

`StateStore` writes `queue.json` and `history.json` under the app's `files/state/` directory using a temp-file rename. Settings live in `SharedPreferences`. Torrent files download to:

```
/storage/emulated/0/Android/data/com.torapp/files/Download
```

This needs no storage permission. A SAF/MediaStore export flow is the next storage milestone.

### Android platform notes

- `minSdk 26`, `compileSdk`/`targetSdk 35`.
- `POST_NOTIFICATIONS` is requested on Android 13+; the foreground service still runs if it is denied, but the notification may be hidden.
- The download service uses the `specialUse` type on Android 14 and later, because `dataSync` services are limited to about six hours per 24. Streaming and sharing still use `dataSync`.
- "Play on another device" serves one item over plain HTTP on the local network, behind a random code. It stops on request, after 30 idle minutes, or after 20 wrong codes.
- The interface is translated into Spanish, French and Hindi (`res/values-*/strings.xml`). Text produced by `:core`, such as relative times and sort names, is still English.
- The bundled `libtorrent4j.so` is libtorrent4j 2.1.0-35. It was built before Android's 16 KB page-size requirement; verify it loads on a 16 KB page-size Android 15+ device, or rebuild the native artifact.
- PiP is enabled for the player (`supportsPictureInPicture`).
- The app is distributed by sideload/F-Droid. Google Play would reject the curated piracy indexes; a Play-safe build would need a different source list.
- The APK has been launched on the Pixel 6 API 35 emulator; the manual smoke test covers the core flows and torrent details. Debrid provider calls are covered by request/parse unit tests, not a live credentialed test.

---

## Module details

### `:core`

Pure Kotlin/JVM. No Android types. This is the piece intended to move to KMP.

- `model/` — enums and data classes shared by every layer
- `magnet/` — magnet construction/parsing, base32 info hashes, tracker merging
- `net/` — `HttpFetcher`, retrying wrapper, percent encoding, `HttpException`
- `source/` — one adapter per index and the registry that orders them
- `search/` — concurrent `SearchService`, TTL cache, dedupe, sort, filter
- `format/` — display formatting and terminal/control-character hygiene

`HttpFetcher` is the only platform seam in `:core`. On Android it is OkHttp; on iOS it becomes Ktor or `URLSession`.

### `:app`

- `data/` — settings, JSON state, OkHttp fetcher, download repository, media-file resolution
- `engine/` — `TorrentEngine` contract and the libtorrent4j implementation
- `service/` — foreground download service and notification
- `ui/` — theme, navigation, ViewModels, five screens, shared components

`TorrentEngine` is deliberately an interface. Android uses libtorrent4j; a future iOS target would implement it with a Swift/C++ libtorrent binding while keeping the queue and UI contracts.

---

## Tests

26 unit tests in `:core`:

- magnet build/parse, base32, tracker merge, bare info hashes
- dedupe winner/merge behavior
- sort cycle and comparators
- alive-only filter respecting sources that do not report health
- text-filter scoring
- parser fixtures for YTS, TPB, EZTV, Nyaa, SubsPlease, BitTorrented, FitGirl
- concurrent search: per-source timeout, HTTP error code, category selection, exit code
- TorBox multipart create/poll/request-link and Real-Debrid add/select/unrestrict parsing

```sh
./gradlew :core:test
```

There are no instrumentation tests yet. The emulator was used for a manual smoke test; live debrid calls require user-provided provider tokens.

---

## iOS path

The `:core` module is written to become Kotlin Multiplatform `commonMain`:

1. Move `core/src/main/kotlin` to `core/src/commonMain/kotlin`; keep `HttpFetcher` as the expect/actual seam.
2. Replace the few JVM conveniences (`System.currentTimeMillis`, `String.format`) with injectable clocks/format helpers.
3. Build a SwiftUI app for the UI.
4. Implement `TorrentEngine` with a libtorrent C++/Swift wrapper (libtorrent4j is JVM-only). `VLCKit` or `AVPlayer` handles playback.
5. Reuse the source adapters, magnet helpers, queue model, dedupe/sort/filter, and JSON state.
6. Port the loopback HTTP stream server and use it with AVPlayer/VLCKit. The built-in player path is portable; Android external players are only used for completed files.

---

## Legal and privacy

- TorPlayer does not host, upload, or index content. It queries public indexes and participates in the BitTorrent swarm directly.
- Downloading or sharing copyrighted material may be illegal where you live. The first-launch dialog and the About card say this explicitly.
- No analytics, accounts, or central server. Sources see the requests the app makes; peers see the swarm traffic.
- The stream server binds `127.0.0.1` only, uses a random port and a per-run path token, and is not exposed to the LAN.
- TorPlayer can hand completed files to any installed external video player. TorPlayer does not bundle or modify those apps; if none can be opened, the built-in Media3 player is used.
- The built-in player is an original MIT Media3 implementation inspired by CloudStream's UX. No CloudStream GPL source is copied into TorPlayer.
- The build is intended for personal sideloading/F-Droid, not Google Play.

This project is a replica inspired by [torlink](https://github.com/baairon/torlink), which is MIT licensed. The Android implementation is original Kotlin/Compose code.
