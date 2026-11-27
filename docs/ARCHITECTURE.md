# Architecture notes

## Decisions

| Decision | Choice | Why |
|---|---|---|
| UI | Kotlin + Jetpack Compose | Native performance, Material 3, Media3 integration, and a clean path to a KMP core. |
| Shared logic | Pure-Kotlin `:core` JVM module | No Android imports, so it can become `commonMain` for iOS later. |
| Torrent engine | libtorrent4j 2.1.0-35 | Native libtorrent, MIT, Android `arm64-v8a`/`x86_64` artifacts, DHT + magnets + sequential download. |
| Player | AndroidX Media3 ExoPlayer 1.5.1 | Compose-friendly, Matroska/MP4 support, subtitles, PiP. |
| Persistence | JSON files + SharedPreferences | Portable to iOS, easy to inspect, atomic writes. Room was unnecessary for an MVP. |
| HTTP | OkHttp behind a `HttpFetcher` seam | Cancellable calls, redirects, connection reuse; keeps `:core` platform-free. |
| Service | `dataSync` foreground service | Downloads must survive the UI and be visible in the notification shade. |
| Distribution | Sideload / F-Droid | The curated source list is incompatible with Google Play policy. |

## Data flow

### Search

`SearchViewModel.search(query)` starts one coroutine per `Source` in `SourceRegistry`. Each coroutine calls `SearchCache.search(source, query)`, which either returns a cached list (5 min TTL, 100 entries) or invokes the source adapter.

Each adapter returns `List<TorrentResult>`. As each source finishes, the ViewModel appends to a collection, then recomputes:

1. `dedupeResults` — fold by info hash, keep the healthiest row, merge announce lists and missing metadata.
2. `defaultOrder` — seeders descending, then newest.

The screen then applies `filterResults` (alive-only, text filter) and `sortResults` (the `s` cycle). Per-source `SourceStatus` drives the status chips; a timeout or HTTP failure only marks that source.

### Download

```
UI action
  └─ DownloadRepository.add(id, name, magnet, source, size)
       ├─ DownloadRecord(status = DOWNLOADING | QUEUED)
       ├─ LibtorrentEngine.add(magnet, dir, sequential)
       └─ DownloadService.start(context)

libtorrent alert
  ├─ MetadataReceivedAlert -> Metadata(id, name, totalBytes, filePaths)
  ├─ TorrentFinishedAlert  -> Done(id, filePaths)
  ├─ TorrentErrorAlert     -> Error(id, message)
  └─ StateChangedAlert     -> State(id, state)

DownloadRepository
  ├─ Metadata: update name/size/file paths
  ├─ Done:     move record to history, capture file paths, keep or remove handle
  ├─ Error:    mark FAILED, free a slot, promote the next queued item
  └─ 500 ms ticker while active: progress, speed, peers, ETA
```

`DownloadService` observes `repository.downloads` and updates one ongoing notification. It stops itself when no record is `DOWNLOADING` or `QUEUED`.

### Restore

On app start, `DownloadRepository.start()` runs on `Dispatchers.IO`:

1. `StateStore.loadHistory()` and `loadDownloads()` read JSON.
2. Stored records are merged with any records added by a launch intent in the meantime.
3. `DOWNLOADING` records are re-added to the engine (libtorrent verifies existing files); overflow becomes `QUEUED`. The native session is opened lazily, so a history-only launch never loads libtorrent.
4. The ticker and debounced persistence start.
5. When the Activity is visible, `onAppForeground()` starts the download/stream service; starting a foreground service from the background is forbidden on Android 12+.

### Streaming

```
UI Play/Stream action
  └─ StreamServer.urlFor(id)
       ├─ ensureStarted(): ServerSocket(127.0.0.1:0) + random token
       ├─ DownloadRepository.streamEntry(id, mediaIndex)
       │    ├─ choose the largest media file (torrent file index)
       │    ├─ completed history: available = file length
       │    └─ active: LibtorrentEngine.fileAvailability (piece bitfield prefix)
       └─ http://127.0.0.1:<port>/s/<token>/<id>/<mediaIndex>/<name>

client (built-in Media3 for active; chosen external player for completed)
  └─ GET (with or without Range)
       ├─ prioritizeStream(): force sequential + media file TOP_PRIORITY
       ├─ fileAvailability/isRangeAvailable: QUERY_PIECES
       ├─ send 200/206 headers immediately
       └─ sendBody(): wait per 256 KiB range, write as pieces arrive

StreamService
  └─ foreground "Streaming to player" notification while active; idle-stops after 5 min
```

Completed files are handed to the external player chosen in Settings. TorApp queries installed `video/*` players and can also open the Android chooser. If the player is missing or the launch fails, the built-in player opens the same loopback URL. External players do not reliably handle the long-lived partial HTTP response, so **in-progress torrents always use built-in Media3**. Cleartext is allowed only for `127.0.0.1`/`localhost` via `network_security_config.xml`.

### Torrent details

`torrent/{id}` → `TorrentDetailsViewModel` → `DownloadRepository.torrentDetails`
→ `LibtorrentEngine.details`. The screen polls every second while composed.

```
TorrentDetail
  ├─ status: progress, done/total, payload rates, ETA, seeds/peers, ratio,
  │          availability, pieces, piece size, state, save path, hash
  ├─ files:  fileProgress() + filePriorities() + TorrentInfo.files()
  ├─ trackers: TorrentHandle.trackers() → URL + verified/fails/updating/message
  └─ peers:  TorrentHandle.peerInfo() → endpoint/client/progress/speeds/seed
```

Actions map directly to libtorrent: `prioritizeFiles(Priority[])` for
Normal/High/Skip, `replaceTrackers(List<AnnounceEntry>)` + `forceReannounce()`
for the multi-line tracker editor, `forceReannounce()` and `forceRecheck()`.
The edited tracker list and priority ordinals are stored on `DownloadRecord`,
then re-applied when the torrent is restored or metadata arrives.

### Debrid

`Settings → Debrid` stores a TorBox API key and/or Real-Debrid private token in
local preferences. Debrid is **disabled by default** (`debridEnabled = false`);
until it is enabled, the search action is hidden and `configuredProviders()`
returns an empty list. A search result then exposes a manual **Debrid** dialog;
no provider call happens for an ordinary magnet download.

```
DebridActionDialog
  └─ DebridRepository.resolve(provider, magnet)
       ├─ TorBoxClient: POST createtorrent (multipart)
       │    → poll mylist → GET requestdl(file_id)
       └─ RealDebridClient: POST torrents/addMagnet
            → poll torrents/info → selectFiles(chosen video)
            → POST unrestrict/link

Stream  → ExternalPlayer.open(directUrl)
        → or direct?url=… route in the built-in Media3 player
Download → DownloadRecord(kind=DEBRID, directUrl)
        → resumable OkHttp download into the normal download folder
        → HistoryRecord(provider = "TorBox" / "Real-Debrid")
```

`HttpFetcher.post` is deliberately not retried: adding a magnet is not
idempotent. Provider errors surface as `DebridException` with the provider,
error code and HTTP status.

## Package map

```
com.torapp.core
  model/Models.kt          TorrentResult, SourceId, SourceGroup, SearchCategory
  net/Http.kt              HttpFetcher (GET/POST), RetryingHttpFetcher, percent encoding
  magnet/Magnet.kt         buildMagnet, parseMagnet, trackersOf, mergeMagnetTrackers
  debrid/Debrid.kt         provider models, file selection, shared helpers
  debrid/TorBoxClient.kt   multipart create, mylist polling, requestdl
  debrid/RealDebridClient.kt addMagnet, selectFiles, info polling, unrestrict
  source/*.kt              8 adapters + registry + RSS/JSON helpers
  search/*.kt              SearchService, SearchCache, dedupe, sort, filter
  format/Format.kt         bytes, speed, ETA, relative dates, cleanText, stripControl

com.torapp
  TorApp.kt            Application + AppContainer
  MainActivity.kt          Compose host, share/VIEW intents, state flush
  AppContainer.kt          manual DI
  data/SettingsStore.kt    SharedPreferences + StateFlow<AppSettings>
  data/StateStore.kt       atomic JSON queue/history; trackers and file priorities
  data/OkHttpHttpFetcher.kt cancellable OkHttp implementation
  data/DownloadRepository.kt queue, promotion, persistence, engine events, detail snapshot, direct HTTP downloads
  data/DebridRepository.kt  provider tokens → client selection and resolution
  data/MediaFiles.kt       media-extension filter and file resolution
  data/StreamEntry.kt      playable-file descriptor + MIME map
  engine/TorrentEngine.kt  detail/file/tracker/peer models + engine interface
  engine/LibtorrentEngine.kt session, alerts, stats, paths, piece availability, details/actions
  stream/StreamServer.kt   loopback Range server with progressive piece waiting
  stream/StreamService.kt  foreground service keeping the stream alive
  stream/ExternalPlayer.kt  installed-player discovery + ACTION_VIEW helper
  service/DownloadService.kt foreground notification + lifecycle
  ui/ViewModels.kt         Search/Downloads/Settings/TorrentDetails ViewModels + factory
  ui/TorAppRoot.kt        theme, nav, bottom bar, snackbar, disclaimer
  ui/screens/*.kt          Search, Downloads, Library, Player, TorrentDetails, Settings
  ui/components/Common.kt  source tags, stat pills, headers, empty states
  ui/components/DebridActionDialog.kt manual provider/action picker + resolve progress
  ui/theme/*.kt            Material 3 color scheme, type, shapes
```

## Failure handling

- **Source down:** per-source timeout (45 s) and error state; the rest of the search continues.
- **Retryable HTTP:** backoff with jitter; Cloudflare/DDoS-Guard 503 and an over-cap `Retry-After` are treated as fatal instead of slept through.
- **Engine failure:** `LibtorrentEngine.start` records the failure; repository marks the affected download `FAILED` with the message instead of crashing the app.
- **Native piece access:** availability indices are clamped to the bitfield, and status/bitfield reads are serialized with the stats ticker. This fixed a `bitfield_get_bit` segfault.
- **Corrupt state:** `StateStore` returns an empty list on parse failure; the app still boots.
- **Process death:** queue/history are flushed on `Activity.onStop` and debounced during transfers; on restart libtorrent verifies on-disk pieces. If anything is still active, the service is restarted when the Activity is visible.
- **Foreground service start:** starts use `startService` from the foreground (no five-second `startForegroundService` deadline) and `onCreate` calls `startForeground` immediately. Background starts are suppressed on Android 12+.
- **Completion race:** the 500 ms ticker and the finish alert both mutate the queue through `MutableStateFlow.update`, so a completion cannot be overwritten by a stale stats snapshot.
- **Main-thread work:** source parsing and result aggregation run on `Dispatchers.Default`, so a large result set cannot ANR the UI.
- **Debrid disabled:** the feature defaults to off; the result action is hidden and the repository refuses to build a client until `debridEnabled` is true.
- **Debrid missing token:** the action dialog sends the user to Settings instead of calling a provider.
- **Debrid provider failure:** non-2xx/API errors become a `DebridException` with provider, error code and HTTP status; POST calls are not retried to avoid duplicate magnets. Polling has a two-minute deadline.
- **Direct download resume:** completed partial files are resumed with a Range request; a server that ignores Range causes a clean restart. Debrid direct links can expire, so restore/retry can fail until the magnet is resolved again.
- **Android 13 notification denial:** `notify` is wrapped, so the foreground service keeps running.

## Next milestones

1. **SAF/MediaStore export** — let the user pick a public folder and copy completed files there, keeping the engine on a real filesystem path.
2. **`.torrent` import** — parse content URIs, store the metadata, feed the engine a local `.torrent` instead of a magnet.
3. **Streaming hardening** — verify progressive playback on physical hardware, add subtitle sidecar discovery, and tune seek-ahead priority/wait timing.
4. **Debrid hardening** — live provider validation, re-resolve expired links, multi-file selection, and an optional cached-only mode.
5. **Seeding manager** — expose the existing libtorrent handles, per-item seed limits, and a stop/delete flow.
5. **KMP extraction** — move `:core` to `commonMain`, add Ktor and an iOS `TorrentEngine`.
6. **Release hardening** — signing config, ABI splits, F-Droid metadata, and a “keep running” story for Android 15's `dataSync` limit.
